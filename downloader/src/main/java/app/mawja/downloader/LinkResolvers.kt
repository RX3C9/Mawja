/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.downloader

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Turns a link into something the engine can fetch (plan §6 «مدّ»). Built-in resolvers:
 *
 * - [DirectHttpResolver]: plain HTTP(S) files. HEAD (or a one-byte Range GET when HEAD is refused)
 *   gives the final URL, size, type, range support and the server's own file name (Content-Disposition).
 * - [HlsResolver]: `.m3u8` streams. A master playlist picks its best self-contained variant; the
 *   engine then fetches the media segments in parallel (one [SegmentBoard] part per segment),
 *   decrypts AES-128 and joins them (TS, or fMP4 after its init segment).
 * - [FtpResolver]: `ftp://` through the platform's own `java.net.URL` FTP handler (no extra library:
 *   Apache commons-net would add a protocol client the platform already ships).
 * - [ShareLinkResolver]: links shared from other apps that wrap the real one (Google, Facebook,
 *   Instagram, Messenger, Slack redirectors); it unwraps them and hands over to the real resolver.
 *
 * Not here on purpose: torrents / magnet links (a BitTorrent client needs a native libtorrent of
 * several MB per ABI) and the yt-dlp site engine (a Python runtime of ~25 MB plus its own update
 * channel and licence review). Both stay [UnsupportedLinkException] until they can ship as an
 * optional add-on. YouTube links are handed to Mawja, which chooses quality and format.
 *
 * Contract of a resolver:
 * - [canHandle] says whether a link is yours (from its text alone, no network);
 * - [resolve] turns it into one or more direct files with headers and mirrors (it may touch the
 *   network; call it off the main thread), or throws [UnsupportedLinkException];
 * - [refresh] is called when a direct link expired (403/410) mid-download: hand back a fresh URL
 *   for the same bytes and the engine continues from the same byte.
 */
interface LinkResolver {
    val id: String

    fun canHandle(url: String): Boolean

    fun resolve(url: String): List<ResolvedFile>

    fun refresh(item: DownloadItem): String? = null
}

/** One direct file a resolver found. */
data class ResolvedFile(
    val url: String,
    val fileName: String,
    val mimeType: String = "application/octet-stream",
    val headers: Map<String, String> = emptyMap(),
    val mirrors: List<String> = emptyList(),
    val sizeBytes: Long = -1,
    val checksum: String? = null,
    /** True when the server answers byte ranges (parallel parts and resume). */
    val ranges: Boolean = false,
    /** How the engine fetches it. */
    val kind: LinkKind = LinkKind.HTTP,
)

class UnsupportedLinkException(
    val kind: LinkKind,
) : IllegalArgumentException("Unsupported link: ${kind.name.lowercase(Locale.ROOT)}")

/** What kind of link the user gave, decided from its text alone. */
enum class LinkKind { HTTP, YOUTUBE, MAGNET, TORRENT_FILE, FTP, FTPS, SFTP, HLS, DASH, UNKNOWN }

object LinkResolvers {
    private val resolvers = mutableListOf<LinkResolver>()

    @Volatile
    private var defaultsInstalled = false

    @Synchronized
    fun register(resolver: LinkResolver) {
        resolvers.removeAll { it.id == resolver.id }
        resolvers += resolver
    }

    /** Registers the built-in resolvers once (share unwrapping first, then HLS, FTP, plain HTTP). */
    @Synchronized
    fun installDefaults(client: OkHttpClient) {
        if (defaultsInstalled) return
        defaultsInstalled = true
        register(ShareLinkResolver)
        register(HlsResolver(client))
        register(FtpResolver())
        register(DirectHttpResolver(client))
    }

    @Synchronized
    fun ids(): List<String> = resolvers.map { it.id }

    @Synchronized
    fun forUrl(url: String): LinkResolver? = resolvers.firstOrNull { runCatching { it.canHandle(url) }.getOrDefault(false) }

    /** Resolves [url] with the first resolver that takes it; off the main thread. */
    fun resolve(url: String): List<ResolvedFile> {
        val kind = kind(url)
        if (!supported(kind)) throw UnsupportedLinkException(kind)
        val resolver = forUrl(url) ?: throw UnsupportedLinkException(kind)
        return resolver.resolve(url)
    }

    /** A fresh URL for an expired download, from the resolver that handles its link; null when none can. */
    fun refresh(item: DownloadItem): String? = forUrl(item.url)?.let { r -> runCatching { r.refresh(item) }.getOrNull() }

    fun kind(url: String): LinkKind {
        val u = url.trim()
        val lower = u.lowercase(Locale.ROOT)
        val path = lower.substringBefore('?').substringBefore('#')
        return when {
            lower.startsWith("magnet:") -> LinkKind.MAGNET
            lower.startsWith("ftp://") -> LinkKind.FTP
            lower.startsWith("ftps://") -> LinkKind.FTPS
            lower.startsWith("sftp://") -> LinkKind.SFTP
            !(lower.startsWith("http://") || lower.startsWith("https://")) -> LinkKind.UNKNOWN
            LinkRules.isYouTube(u) -> LinkKind.YOUTUBE
            path.endsWith(".torrent") -> LinkKind.TORRENT_FILE
            path.endsWith(".m3u8") || path.endsWith(".m3u") -> LinkKind.HLS
            path.endsWith(".mpd") -> LinkKind.DASH
            else -> LinkKind.HTTP
        }
    }

    /**
     * True when this build can fetch [kind] itself: plain files (a `.torrent` is saved as a file),
     * HLS streams and plain FTP. YouTube is handed to Mawja; the rest are not built in (see above).
     */
    fun supported(kind: LinkKind): Boolean =
        kind == LinkKind.HTTP || kind == LinkKind.TORRENT_FILE || kind == LinkKind.HLS || kind == LinkKind.FTP

    /** The first link in shared or pasted text that this app can do something with (unwrapped). */
    fun firstLink(text: String?): String? = ShareLinks.extract(text).firstOrNull()
}

/** Pure parsing of shared text: every link in it, wrappers removed, duplicates dropped. */
object ShareLinks {
    private val LINK = Regex("""(?:https?|ftps?|sftp)://[^\s<>"'`]+|magnet:\?[^\s<>"'`]+""", RegexOption.IGNORE_CASE)
    private val SCHEME = Regex("""^(?:(?:https?|ftps?|sftp)://[^\s/?#]|magnet:\?)""", RegexOption.IGNORE_CASE)
    private const val TRAILING = ".,;:)]}!?»”’\"'"

    /** Redirect wrappers and the query parameter that carries the real link. */
    private val WRAPPERS =
        listOf(
            Wrapper(Regex("""^https?://(www\.)?google\.[a-z.]+/url\?""", RegexOption.IGNORE_CASE), listOf("q", "url")),
            Wrapper(Regex("""^https?://(l|lm|m|www)\.facebook\.com/l\.php\?""", RegexOption.IGNORE_CASE), listOf("u")),
            Wrapper(Regex("""^https?://l\.instagram\.com/\?""", RegexOption.IGNORE_CASE), listOf("u")),
            Wrapper(Regex("""^https?://l\.messenger\.com/l\.php\?""", RegexOption.IGNORE_CASE), listOf("u")),
            Wrapper(Regex("""^https?://slack-redir\.net/link\?""", RegexOption.IGNORE_CASE), listOf("url")),
            Wrapper(Regex("""^https?://(www\.)?youtube\.com/redirect\?""", RegexOption.IGNORE_CASE), listOf("q")),
        )

    private data class Wrapper(
        val pattern: Regex,
        val params: List<String>,
    )

    fun extract(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return LINK
            .findAll(text)
            .map { trimTrailing(it.value) }
            .map(::unwrap)
            .filter { it.length > 8 }
            .distinct()
            .toList()
    }

    /** Strips sentence punctuation stuck to a link, keeping a closing bracket that has its opener. */
    fun trimTrailing(link: String): String {
        var end = link.length
        while (end > 0 && link[end - 1] in TRAILING) {
            val c = link[end - 1]
            if (c == ')' && link.substring(0, end - 1).count { it == '(' } > link.substring(0, end - 1).count { it == ')' }) break
            end--
        }
        return link.substring(0, end)
    }

    /** True when [link] is a known redirect wrapper. */
    fun isWrapped(link: String): Boolean = WRAPPERS.any { it.pattern.containsMatchIn(link) }

    /** The real link inside a redirect wrapper (up to three levels); the link itself otherwise. */
    fun unwrap(link: String): String {
        var current = link
        repeat(3) {
            val wrapper = WRAPPERS.firstOrNull { it.pattern.containsMatchIn(current) } ?: return current
            val inner = wrapper.params.firstNotNullOfOrNull { queryParam(current, it) } ?: return current
            // The inner link may hold a space once decoded ("a b.pdf"): only its scheme is checked.
            if (!SCHEME.containsMatchIn(inner)) return current
            current = inner
        }
        return current
    }

    fun queryParam(
        url: String,
        name: String,
    ): String? =
        url
            .substringBefore('#')
            .substringAfter('?', "")
            .split('&')
            .firstOrNull { it.substringBefore('=') == name }
            ?.substringAfter('=', "")
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
}

/** RFC 6266 / 5987 `Content-Disposition` file names. */
object ContentDisposition {
    /** The file name a server suggests (filename* preferred), path parts removed; null when none. */
    fun fileName(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val params = parameters(header)
        val extended =
            params["filename*"]?.let { decodeExtended(it) }?.let(::baseName)?.takeIf { it.isNotBlank() }
        if (extended != null) return extended
        return params["filename"]?.let(::baseName)?.takeIf { it.isNotBlank() }
    }

    /** `attachment; a=b; c="d; e"` → {a=b, c=d; e}; names lower-cased, quotes and escapes removed. */
    fun parameters(header: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var i = header.indexOf(';').takeIf { it >= 0 } ?: return out
        val n = header.length
        while (i < n) {
            // skip ';' and spaces
            while (i < n && (header[i] == ';' || header[i].isWhitespace())) i++
            val nameStart = i
            while (i < n && header[i] != '=' && header[i] != ';') i++
            val name = header.substring(nameStart, i).trim().lowercase(Locale.ROOT)
            if (i >= n || header[i] == ';') {
                continue
            }
            i++ // '='
            while (i < n && header[i].isWhitespace()) i++
            val value: String
            if (i < n && header[i] == '"') {
                i++
                val sb = StringBuilder()
                while (i < n && header[i] != '"') {
                    if (header[i] == '\\' && i + 1 < n) i++
                    sb.append(header[i])
                    i++
                }
                i++ // closing quote
                while (i < n && header[i] != ';') i++
                value = sb.toString()
            } else {
                val start = i
                while (i < n && header[i] != ';') i++
                value = header.substring(start, i).trim()
            }
            if (name.isNotEmpty() && name !in out) out[name] = value
        }
        return out
    }

    /** `UTF-8'ar'%D9%85…` → text; null when the charset is unknown or the encoding is broken. */
    fun decodeExtended(value: String): String? {
        val first = value.indexOf('\'')
        val second = if (first >= 0) value.indexOf('\'', first + 1) else -1
        if (first < 0 || second < 0) return null
        val charset = value.substring(0, first).ifBlank { "UTF-8" }
        val encoded = value.substring(second + 1)
        return runCatching {
            URLDecoder.decode(encoded.replace("+", "%2B"), charset)
        }.getOrNull()
    }

    /** Drops any directory part a server put in the name ("../../x" or "C:\\x"). */
    fun baseName(name: String): String = name.substringAfterLast('/').substringAfterLast('\\').trim()
}

/** Plain HTTP(S): HEAD, or a 1-byte Range GET when the server refuses HEAD. */
class DirectHttpResolver(
    private val client: OkHttpClient,
) : LinkResolver {
    override val id: String = "http"

    override fun canHandle(url: String): Boolean = LinkResolvers.kind(url).let { it == LinkKind.HTTP || it == LinkKind.TORRENT_FILE }

    override fun resolve(url: String): List<ResolvedFile> {
        val head =
            runCatching {
                client.newCall(Request.Builder().url(url).head().build()).execute().use { r ->
                    if (!r.isSuccessful) {
                        null
                    } else {
                        Answer(
                            finalUrl = r.request.url.toString(),
                            length = r.header("Content-Length")?.toLongOrNull() ?: -1,
                            acceptRanges = r.header("Accept-Ranges"),
                            contentType = r.header("Content-Type"),
                            disposition = r.header("Content-Disposition"),
                            contentRange = null,
                        )
                    }
                }
            }.getOrNull()
        val answer =
            head ?: client.newCall(Request.Builder().url(url).header("Range", "bytes=0-0").build()).execute().use { r ->
                if (!r.isSuccessful) throw HttpFailure(r.code, RetryPolicy.parseRetryAfter(r.header("Retry-After")))
                Answer(
                    finalUrl = r.request.url.toString(),
                    length = if (r.code == 206) -1 else r.body.contentLength(),
                    acceptRanges = null,
                    contentType = r.header("Content-Type"),
                    disposition = r.header("Content-Disposition"),
                    contentRange = if (r.code == 206) r.header("Content-Range") else null,
                )
            }
        val range = RangeMath.parseContentRange(answer.contentRange)
        val total = range?.total?.takeIf { it > 0 } ?: answer.length
        val type = answer.contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        val kind = if (type != null && HlsPlaylist.isPlaylistType(type)) LinkKind.HLS else LinkKind.HTTP
        val name = LinkRules.fileName(answer.finalUrl, answer.disposition)
        return listOf(
            ResolvedFile(
                url = answer.finalUrl,
                fileName = SmartNaming.clean(SmartNaming.withExtension(name, type)),
                mimeType = type?.takeIf { it.contains('/') } ?: SmartNaming.mimeFor(name),
                sizeBytes = total,
                ranges = range != null || answer.acceptRanges.equals("bytes", ignoreCase = true),
                kind = kind,
            ),
        )
    }

    private data class Answer(
        val finalUrl: String,
        val length: Long,
        val acceptRanges: String?,
        val contentType: String?,
        val disposition: String?,
        val contentRange: String?,
    )
}

/** HLS: a master playlist resolves to its best variant's media playlist. */
class HlsResolver(
    private val client: OkHttpClient,
) : LinkResolver {
    override val id: String = "hls"

    override fun canHandle(url: String): Boolean = LinkResolvers.kind(url) == LinkKind.HLS

    override fun resolve(url: String): List<ResolvedFile> {
        val (finalUrl, text) = fetchText(client, url, emptyMap())
        val media =
            when (val p = HlsPlaylist.parse(text, finalUrl)) {
                is HlsPlaylist.Master -> {
                    val best = HlsPlaylist.pickVariant(p) ?: throw IOException("No playable variant in the playlist")
                    best.url
                }
                is HlsPlaylist.Media -> finalUrl
            }
        val name = HlsPlaylist.outputName(url, LinkRules.fileName(url, null), fmp4 = false)
        return listOf(ResolvedFile(url = media, fileName = name, mimeType = "video/mp2t", kind = LinkKind.HLS))
    }

    companion object {
        /** GETs a playlist (≤ 8 MB) and returns the URL after redirects with its text. */
        fun fetchText(
            client: OkHttpClient,
            url: String,
            headers: Map<String, String>,
        ): Pair<String, String> {
            val request = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
            client.newCall(request).execute().use { r ->
                if (!r.isSuccessful) throw HttpFailure(r.code, RetryPolicy.parseRetryAfter(r.header("Retry-After")))
                val length = r.body.contentLength()
                if (length > MAX_PLAYLIST_BYTES) throw IOException("Playlist too large")
                val bytes = r.body.byteStream().use { it.readNBytesCompat(MAX_PLAYLIST_BYTES + 1) }
                if (bytes.size > MAX_PLAYLIST_BYTES) throw IOException("Playlist too large")
                return r.request.url.toString() to bytes.toString(Charsets.UTF_8)
            }
        }

        const val MAX_PLAYLIST_BYTES = 8 shl 20
    }
}

/** Plain FTP through the platform handler; anonymous unless the link carries user:password@. */
class FtpResolver : LinkResolver {
    override val id: String = "ftp"

    override fun canHandle(url: String): Boolean = LinkResolvers.kind(url) == LinkKind.FTP

    override fun resolve(url: String): List<ResolvedFile> {
        val connection = java.net.URL(url).openConnection()
        connection.connectTimeout = 20_000
        connection.readTimeout = 45_000
        val size = runCatching { connection.contentLengthLong }.getOrDefault(-1L)
        runCatching { connection.getInputStream().close() }
        val name = LinkRules.fileName(url, null)
        return listOf(ResolvedFile(url = url, fileName = name, mimeType = SmartNaming.mimeFor(name), sizeBytes = size, kind = LinkKind.FTP))
    }
}

/** Shared links that wrap the real one: unwrap, then let the real link's resolver answer. */
object ShareLinkResolver : LinkResolver {
    override val id: String = "share"

    override fun canHandle(url: String): Boolean = ShareLinks.isWrapped(url) && ShareLinks.unwrap(url) != url

    override fun resolve(url: String): List<ResolvedFile> {
        val inner = ShareLinks.unwrap(url)
        if (inner == url) throw UnsupportedLinkException(LinkResolvers.kind(url))
        return LinkResolvers.resolve(inner)
    }

    override fun refresh(item: DownloadItem): String? = null
}

/** `InputStream.readNBytes` is API 33+; this reads at most [limit] bytes on every API level. */
internal fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var left = limit
    while (left > 0) {
        val read = read(buffer, 0, minOf(buffer.size, left))
        if (read < 0) break
        out.write(buffer, 0, read)
        left -= read
    }
    return out.toByteArray()
}

/** Resolves [ref] against [base] like a browser does (relative paths, "../", absolute links). */
internal fun resolveUrl(
    base: String,
    ref: String,
): String {
    val r = ref.trim()
    if (r.contains("://")) return r
    return runCatching { URI(base).resolve(URI(r.replace(" ", "%20"))).toString() }.getOrElse {
        val dir = base.substringBefore('?').substringBeforeLast('/')
        "$dir/$r"
    }
}
