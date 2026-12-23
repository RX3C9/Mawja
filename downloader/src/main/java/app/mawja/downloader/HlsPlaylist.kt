/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.downloader

import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure HLS (RFC 8216) playlist reading for «مدّ»: master playlists (variants + audio renditions)
 * and media playlists (segments with AES-128 keys, byte ranges and fMP4 init maps). JVM-tested.
 */
object HlsPlaylist {
    sealed interface Playlist

    data class Variant(
        val url: String,
        val bandwidth: Long,
        val averageBandwidth: Long = -1,
        val width: Int = 0,
        val height: Int = 0,
        val codecs: String? = null,
        val audioGroup: String? = null,
    ) {
        /** Only audio codecs listed (an "audio only" variant). */
        val audioOnly: Boolean
            get() =
                codecs != null &&
                    codecs.split(',').map { it.trim().lowercase(Locale.ROOT) }.all { c -> AUDIO_CODECS.any { c.startsWith(it) } }
    }

    private val AUDIO_CODECS = listOf("mp4a", "ac-3", "ec-3", "opus", "flac")

    data class Rendition(
        val type: String,
        val groupId: String,
        val name: String?,
        val url: String?,
        val isDefault: Boolean,
        val language: String?,
    )

    data class Master(
        val variants: List<Variant>,
        val renditions: List<Rendition>,
    ) : Playlist

    enum class KeyMethod { NONE, AES_128, SAMPLE_AES, OTHER }

    data class Key(
        val method: KeyMethod,
        val url: String?,
        /** 16 bytes from the IV attribute, or null (then the media sequence number is the IV). */
        val iv: ByteArray?,
    ) {
        override fun equals(other: Any?): Boolean =
            other is Key && other.method == method && other.url == url && (other.iv?.contentEquals(iv) ?: (iv == null))

        override fun hashCode(): Int = (method.hashCode() * 31 + (url?.hashCode() ?: 0)) * 31 + (iv?.contentHashCode() ?: 0)
    }

    data class ByteRange(
        val length: Long,
        val offset: Long,
    ) {
        /** The HTTP Range header value for this part. */
        fun header(): String = "bytes=$offset-${offset + length - 1}"
    }

    data class InitMap(
        val url: String,
        val range: ByteRange?,
        val key: Key?,
    )

    data class Segment(
        val url: String,
        val durationSec: Double,
        val sequence: Long,
        val key: Key?,
        val range: ByteRange?,
        val map: InitMap?,
    )

    data class Media(
        val segments: List<Segment>,
        val targetDuration: Int,
        val mediaSequence: Long,
        val endList: Boolean,
        val type: String?,
    ) : Playlist {
        val durationSec: Double get() = segments.sumOf { it.durationSec }

        /** fMP4 segments (an init map) rather than MPEG-TS. */
        val fmp4: Boolean get() = segments.any { it.map != null }

        /** True when at least one segment needs a key this build cannot use. */
        val unsupportedEncryption: Boolean
            get() = segments.any { s -> s.key != null && s.key.method != KeyMethod.NONE && s.key.method != KeyMethod.AES_128 }
    }

    /** One piece of the output file, in order: an init map where it changes, then each segment. */
    data class Piece(
        val url: String,
        val range: ByteRange?,
        val key: Key?,
        /** IV to use when [key] has none: the segment's media sequence number. */
        val sequence: Long,
        val isInit: Boolean,
    )

    fun isPlaylistType(contentType: String?): Boolean {
        val t = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) ?: return false
        return t == "application/vnd.apple.mpegurl" || t == "application/x-mpegurl" || t == "audio/mpegurl" || t == "audio/x-mpegurl"
    }

    /** True when [text] looks like a playlist (starts with #EXTM3U after a BOM / blanks). */
    fun looksLikePlaylist(text: String): Boolean = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("#EXTM3U")

    fun parse(
        text: String,
        baseUrl: String,
    ): Playlist {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        require(lines.isNotEmpty() && lines.first().trimStart('\uFEFF').startsWith("#EXTM3U")) { "Not an HLS playlist" }
        val isMaster = lines.any { it.startsWith("#EXT-X-STREAM-INF") }
        return if (isMaster) parseMaster(lines, baseUrl) else parseMedia(lines, baseUrl)
    }

    private fun parseMaster(
        lines: List<String>,
        base: String,
    ): Master {
        val variants = mutableListOf<Variant>()
        val renditions = mutableListOf<Rendition>()
        var pending: Map<String, String>? = null
        for (line in lines) {
            when {
                line.startsWith("#EXT-X-STREAM-INF:") -> pending = attributes(line.substringAfter(':'))
                line.startsWith("#EXT-X-MEDIA:") -> {
                    val a = attributes(line.substringAfter(':'))
                    renditions +=
                        Rendition(
                            type = a["TYPE"].orEmpty().uppercase(Locale.ROOT),
                            groupId = a["GROUP-ID"].orEmpty(),
                            name = a["NAME"],
                            url = a["URI"]?.let { resolveUrl(base, it) },
                            isDefault = a["DEFAULT"].equals("YES", ignoreCase = true),
                            language = a["LANGUAGE"],
                        )
                }
                line.startsWith("#") -> Unit
                pending != null -> {
                    val a = pending
                    val (w, h) = resolution(a["RESOLUTION"])
                    variants +=
                        Variant(
                            url = resolveUrl(base, line),
                            bandwidth = a["BANDWIDTH"]?.toLongOrNull() ?: 0,
                            averageBandwidth = a["AVERAGE-BANDWIDTH"]?.toLongOrNull() ?: -1,
                            width = w,
                            height = h,
                            codecs = a["CODECS"],
                            audioGroup = a["AUDIO"],
                        )
                    pending = null
                }
            }
        }
        return Master(variants, renditions)
    }

    private fun parseMedia(
        lines: List<String>,
        base: String,
    ): Media {
        val segments = mutableListOf<Segment>()
        var target = 0
        var mediaSequence = 0L
        var endList = false
        var type: String? = null
        var key: Key? = null
        var map: InitMap? = null
        var duration = 0.0
        var range: ByteRange? = null
        var pendingRangeLength: Long? = null
        var pendingRangeOffset: Long? = null
        // Where the next sub-range of each resource starts when EXT-X-BYTERANGE gives no offset.
        val nextOffset = HashMap<String, Long>()
        for (line in lines) {
            when {
                line.startsWith("#EXT-X-TARGETDURATION:") -> target = line.substringAfter(':').trim().toIntOrNull() ?: 0
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0
                line.startsWith("#EXT-X-ENDLIST") -> endList = true
                line.startsWith("#EXT-X-PLAYLIST-TYPE:") -> type = line.substringAfter(':').trim().uppercase(Locale.ROOT)
                line.startsWith("#EXT-X-KEY:") -> key = parseKey(attributes(line.substringAfter(':')), base)
                line.startsWith("#EXT-X-MAP:") -> {
                    val a = attributes(line.substringAfter(':'))
                    val uri = a["URI"]?.let { resolveUrl(base, it) }
                    val mapRange = a["BYTERANGE"]?.let { br -> parseRange(br, 0) }
                    map = uri?.let { InitMap(it, mapRange, key?.takeIf { k -> k.method != KeyMethod.NONE }) }
                }
                line.startsWith("#EXTINF:") -> duration = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val v = line.substringAfter(':').trim()
                    pendingRangeLength = v.substringBefore('@').trim().toLongOrNull()
                    pendingRangeOffset = if (v.contains('@')) v.substringAfter('@').trim().toLongOrNull() else null
                }
                line.startsWith("#") -> Unit
                else -> {
                    val url = resolveUrl(base, line)
                    val length = pendingRangeLength
                    range =
                        if (length != null && length > 0) {
                            val offset = pendingRangeOffset ?: nextOffset[url] ?: 0L
                            nextOffset[url] = offset + length
                            ByteRange(length, offset)
                        } else {
                            null
                        }
                    segments +=
                        Segment(
                            url = url,
                            durationSec = duration,
                            sequence = mediaSequence + segments.size,
                            key = key?.takeIf { it.method != KeyMethod.NONE },
                            range = range,
                            map = map,
                        )
                    duration = 0.0
                    pendingRangeLength = null
                    pendingRangeOffset = null
                }
            }
        }
        if (type == "VOD") endList = true
        return Media(segments, target, mediaSequence, endList, type)
    }

    private fun parseKey(
        a: Map<String, String>,
        base: String,
    ): Key {
        val method =
            when (a["METHOD"]?.uppercase(Locale.ROOT)) {
                null, "NONE" -> KeyMethod.NONE
                "AES-128" -> KeyMethod.AES_128
                "SAMPLE-AES", "SAMPLE-AES-CTR" -> KeyMethod.SAMPLE_AES
                else -> KeyMethod.OTHER
            }
        return Key(method, a["URI"]?.let { resolveUrl(base, it) }, a["IV"]?.let(::parseIv))
    }

    /** "0x1A2B…" (up to 32 hex digits) → 16 bytes, left-padded with zeros. */
    fun parseIv(text: String): ByteArray? {
        val hex = text.trim().removePrefix("0x").removePrefix("0X")
        if (hex.isEmpty() || hex.length > 32 || !hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        val padded = hex.padStart(32, '0')
        return ByteArray(16) { i -> padded.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    /** The IV for a segment without an IV attribute: its media sequence number, big-endian, 16 bytes. */
    fun sequenceIv(sequence: Long): ByteArray {
        val iv = ByteArray(16)
        var v = sequence
        for (i in 15 downTo 8) {
            iv[i] = (v and 0xFF).toByte()
            v = v ushr 8
        }
        return iv
    }

    /** `n[@o]` → range; [previousEnd] is used when there is no `@o`. */
    fun parseRange(
        text: String,
        previousEnd: Long,
    ): ByteRange? {
        val length = text.substringBefore('@').trim().toLongOrNull() ?: return null
        if (length <= 0) return null
        val offset = if (text.contains('@')) text.substringAfter('@').trim().toLongOrNull() ?: return null else previousEnd
        return ByteRange(length, offset)
    }

    /** `A=1,B="x,y",C=0x1F` → map; keys upper-cased, quotes removed. */
    fun attributes(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var i = 0
        val n = text.length
        while (i < n) {
            while (i < n && (text[i] == ',' || text[i] == ' ')) i++
            val start = i
            while (i < n && text[i] != '=' && text[i] != ',') i++
            val name = text.substring(start, i).trim().uppercase(Locale.ROOT)
            if (i >= n || text[i] == ',') continue
            i++ // '='
            val value: String
            if (i < n && text[i] == '"') {
                val close = text.indexOf('"', i + 1).let { if (it < 0) n else it }
                value = text.substring(i + 1, close)
                i = close + 1
                while (i < n && text[i] != ',') i++
            } else {
                val vs = i
                while (i < n && text[i] != ',') i++
                value = text.substring(vs, i).trim()
            }
            if (name.isNotEmpty()) out[name] = value
        }
        return out
    }

    private fun resolution(text: String?): Pair<Int, Int> {
        val parts = text?.lowercase(Locale.ROOT)?.split('x') ?: return 0 to 0
        if (parts.size != 2) return 0 to 0
        return (parts[0].trim().toIntOrNull() ?: 0) to (parts[1].trim().toIntOrNull() ?: 0)
    }

    /**
     * The variant to download: video variants that carry their own audio (no AUDIO group with a
     * separate playlist) first, then the tallest picture within [maxHeight], then the highest
     * bandwidth. Audio-only variants are a last resort. Null when the master lists none.
     */
    fun pickVariant(
        master: Master,
        maxHeight: Int = Int.MAX_VALUE,
    ): Variant? {
        if (master.variants.isEmpty()) return null
        val separateAudio = master.renditions.filter { it.type == "AUDIO" && it.url != null }.map { it.groupId }.toSet()
        fun selfContained(v: Variant) = v.audioGroup == null || v.audioGroup !in separateAudio
        val fits = master.variants.filter { it.height <= maxHeight || it.height == 0 }.ifEmpty { master.variants }
        return fits.sortedWith(
            compareByDescending<Variant> { selfContained(it) }
                .thenByDescending { !it.audioOnly }
                .thenByDescending { it.height }
                .thenByDescending { if (it.averageBandwidth > 0) it.averageBandwidth else it.bandwidth },
        ).first()
    }

    /** True when the picked variant needs a separate audio playlist this build would not merge. */
    fun needsSeparateAudio(
        master: Master,
        variant: Variant,
    ): Boolean {
        val group = variant.audioGroup ?: return false
        return master.renditions.any { it.type == "AUDIO" && it.groupId == group && it.url != null }
    }

    /** The media's pieces in output order: each init map once where it changes, then the segments. */
    fun pieces(media: Media): List<Piece> {
        val out = mutableListOf<Piece>()
        var lastMap: InitMap? = null
        media.segments.forEach { s ->
            val map = s.map
            if (map != null && map != lastMap) {
                out += Piece(map.url, map.range, map.key, s.sequence, isInit = true)
                lastMap = map
            }
            out += Piece(s.url, s.range, s.key, s.sequence, isInit = false)
        }
        return out
    }

    /** A clean output name: the stream's folder (or host) instead of "index.m3u8" / "master.m3u8". */
    fun outputName(
        url: String,
        current: String,
        fmp4: Boolean,
    ): String {
        val ext = if (fmp4) "mp4" else "ts"
        val generic =
            setOf("index", "master", "playlist", "prog_index", "main", "chunklist", "media", "stream", "video", "manifest", "download")
        val base = current.substringBeforeLast('.').trim()
        val lowerBase = base.lowercase(Locale.ROOT)
        val keep = base.isNotBlank() && lowerBase !in generic && !lowerBase.startsWith("chunklist")
        val stem =
            if (keep) {
                base
            } else {
                val path = url.substringBefore('?').substringBefore('#').substringAfter("://", "")
                val parts = path.split('/').filter { it.isNotBlank() }
                val quality = Regex("""\d{3,4}p|v\d+|hls""", RegexOption.IGNORE_CASE)
                val folder = parts.drop(1).dropLast(1).lastOrNull { it.lowercase(Locale.ROOT) !in generic && !quality.matches(it) }
                folder ?: parts.firstOrNull()?.substringBefore(':')?.removePrefix("www.") ?: "stream"
            }
        val decoded = runCatching { java.net.URLDecoder.decode(stem, "UTF-8") }.getOrDefault(stem)
        return SmartNaming.clean("$decoded.$ext", fallback = "stream.$ext")
    }

    /** Estimated output size from what is done so far: average piece size × piece count. */
    fun estimateTotal(
        doneBytes: Long,
        donePieces: Int,
        allPieces: Int,
    ): Long = if (donePieces <= 0 || allPieces <= 0) -1 else doneBytes / donePieces * allPieces
}

/** AES-128 (CBC, PKCS#7) decryption of HLS segments. */
object HlsCrypto {
    /** The IV for a piece: its key's IV attribute, else its media sequence number. */
    fun ivFor(
        key: HlsPlaylist.Key,
        sequence: Long,
    ): ByteArray = key.iv ?: HlsPlaylist.sequenceIv(sequence)

    fun decrypt(
        data: ByteArray,
        key: ByteArray,
        iv: ByteArray,
    ): ByteArray {
        require(key.size == 16) { "AES-128 key must be 16 bytes" }
        require(iv.size == 16) { "IV must be 16 bytes" }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    /** Test helper and symmetric counterpart of [decrypt]. */
    fun encrypt(
        data: ByteArray,
        key: ByteArray,
        iv: ByteArray,
    ): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }
}
