/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.downloader

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsPlaylistTest {
    private val masterText =
        """
        #EXTM3U
        #EXT-X-VERSION:4
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2"
        360/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,AVERAGE-BANDWIDTH=4500000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2"
        1080/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2"
        https://cdn2.example.com/720/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=64000,CODECS="mp4a.40.2"
        audio/index.m3u8
        #EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=100000,URI="iframes.m3u8"
        """.trimIndent()

    @Test
    fun readsMasterPlaylists() {
        val master = HlsPlaylist.parse(masterText, "https://cdn.example.com/show/ep1/master.m3u8") as HlsPlaylist.Master
        assertEquals(4, master.variants.size)
        assertEquals("https://cdn.example.com/show/ep1/360/index.m3u8", master.variants[0].url)
        assertEquals(1080, master.variants[1].height)
        assertEquals(4_500_000, master.variants[1].averageBandwidth)
        assertEquals("avc1.640028,mp4a.40.2", master.variants[1].codecs)
        assertTrue(master.variants[3].audioOnly)
        assertFalse(master.variants[0].audioOnly)
    }

    @Test
    fun picksTheBestSelfContainedVariant() {
        val master = HlsPlaylist.parse(masterText, "https://cdn.example.com/m.m3u8") as HlsPlaylist.Master
        assertEquals(1080, HlsPlaylist.pickVariant(master)?.height)
        assertEquals("https://cdn2.example.com/720/index.m3u8", HlsPlaylist.pickVariant(master, maxHeight = 720)?.url)
        assertNull(HlsPlaylist.pickVariant(HlsPlaylist.Master(emptyList(), emptyList())))
    }

    @Test
    fun prefersVariantsWithTheirOwnSound() {
        val text =
            """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="audio/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=6000000,RESOLUTION=1920x1080,AUDIO="aud"
            v1080.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=854x480
            v480.m3u8
            """.trimIndent()
        val master = HlsPlaylist.parse(text, "https://h/x/m.m3u8") as HlsPlaylist.Master
        assertEquals(1, master.renditions.size)
        assertEquals("https://h/x/audio/en.m3u8", master.renditions[0].url)
        assertTrue(master.renditions[0].isDefault)
        val pick = HlsPlaylist.pickVariant(master)!!
        assertEquals(480, pick.height)
        assertFalse(HlsPlaylist.needsSeparateAudio(master, pick))
        assertTrue(HlsPlaylist.needsSeparateAudio(master, master.variants[0]))
    }

    @Test
    fun readsMediaPlaylistsWithKeysRangesAndMaps() {
        val text =
            """
            #EXTM3U
            #EXT-X-VERSION:7
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:100
            #EXT-X-PLAYLIST-TYPE:VOD
            #EXT-X-MAP:URI="init.mp4",BYTERANGE="720@0"
            #EXTINF:6.0,
            #EXT-X-BYTERANGE:1000@720
            main.mp4
            #EXT-X-KEY:METHOD=AES-128,URI="../keys/k1.bin",IV=0x000102030405060708090a0b0c0d0e0f
            #EXTINF:5.5,
            #EXT-X-BYTERANGE:2000
            main.mp4
            #EXT-X-KEY:METHOD=AES-128,URI="k2.bin"
            #EXTINF:4,title
            seg3.m4s
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:2.0,
            seg4.m4s
            #EXT-X-ENDLIST
            """.trimIndent()
        val media = HlsPlaylist.parse(text, "https://h/v/a/index.m3u8") as HlsPlaylist.Media
        assertEquals(4, media.segments.size)
        assertEquals(6, media.targetDuration)
        assertEquals(100, media.mediaSequence)
        assertTrue(media.endList)
        assertTrue(media.fmp4)
        assertFalse(media.unsupportedEncryption)
        assertEquals(17.5, media.durationSec, 0.0001)
        val s = media.segments
        assertEquals(HlsPlaylist.ByteRange(1000, 720), s[0].range)
        assertEquals(HlsPlaylist.ByteRange(2000, 1720), s[1].range)
        assertEquals("bytes=1720-3719", s[1].range!!.header())
        assertNull(s[0].key)
        assertEquals(HlsPlaylist.KeyMethod.AES_128, s[1].key!!.method)
        assertEquals("https://h/v/keys/k1.bin", s[1].key!!.url)
        assertEquals(15, s[1].key!!.iv!![15].toInt())
        assertNull(s[2].key!!.iv)
        assertEquals("https://h/v/a/k2.bin", s[2].key!!.url)
        assertEquals(102, s[2].sequence)
        assertNull(s[3].key)
        assertEquals("https://h/v/a/init.mp4", s[0].map!!.url)
        assertEquals(HlsPlaylist.ByteRange(720, 0), s[0].map!!.range)

        val pieces = HlsPlaylist.pieces(media)
        assertEquals(5, pieces.size)
        assertTrue(pieces[0].isInit)
        assertFalse(pieces[1].isInit)
        assertEquals("https://h/v/a/seg4.m4s", pieces.last().url)
    }

    @Test
    fun liveAndDrmStreamsAreFlagged() {
        val live = HlsPlaylist.parse("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\na.ts\n", "https://h/i.m3u8") as HlsPlaylist.Media
        assertFalse(live.endList)
        assertFalse(live.fmp4)
        val drm =
            HlsPlaylist.parse(
                "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://k\"\n#EXTINF:4,\na.ts\n#EXT-X-ENDLIST\n",
                "https://h/i.m3u8",
            ) as HlsPlaylist.Media
        assertTrue(drm.unsupportedEncryption)
        assertTrue(runCatching { HlsPlaylist.parse("<html></html>", "https://h/") }.isFailure)
        assertTrue(HlsPlaylist.looksLikePlaylist("\uFEFF#EXTM3U\n"))
        assertTrue(HlsPlaylist.isPlaylistType("application/vnd.apple.mpegurl; charset=utf-8"))
        assertTrue(HlsPlaylist.isPlaylistType("audio/mpegurl"))
        assertFalse(HlsPlaylist.isPlaylistType("video/mp2t"))
    }

    @Test
    fun parsesAttributesAndIvs() {
        val a = HlsPlaylist.attributes("""BANDWIDTH=1,CODECS="avc1,mp4a",NAME="A, B",DEFAULT=YES""")
        assertEquals("avc1,mp4a", a["CODECS"])
        assertEquals("A, B", a["NAME"])
        assertEquals("YES", a["DEFAULT"])
        assertEquals("1", a["BANDWIDTH"])
        assertArrayEquals(ByteArray(15) + byteArrayOf(0x1f), HlsPlaylist.parseIv("0x1F"))
        assertNull(HlsPlaylist.parseIv("0xZZ"))
        assertNull(HlsPlaylist.parseIv("0x" + "1".repeat(33)))
        val iv = HlsPlaylist.sequenceIv(0x0102L)
        assertEquals(1, iv[14].toInt())
        assertEquals(2, iv[15].toInt())
        assertEquals(0, iv[0].toInt())
        assertEquals(HlsPlaylist.ByteRange(10, 5), HlsPlaylist.parseRange("10", 5))
        assertEquals(HlsPlaylist.ByteRange(10, 0), HlsPlaylist.parseRange("10@0", 5))
        assertNull(HlsPlaylist.parseRange("x", 0))
    }

    @Test
    fun decryptsAes128Segments() {
        val key = ByteArray(16) { it.toByte() }
        val iv = HlsPlaylist.sequenceIv(7)
        val plain = ByteArray(1000) { (it * 31).toByte() }
        val encrypted = HlsCrypto.encrypt(plain, key, iv)
        assertEquals(1008, encrypted.size)
        assertArrayEquals(plain, HlsCrypto.decrypt(encrypted, key, iv))
        val k = HlsPlaylist.Key(HlsPlaylist.KeyMethod.AES_128, "https://k", null)
        assertArrayEquals(iv, HlsCrypto.ivFor(k, 7))
        val explicit = HlsPlaylist.Key(HlsPlaylist.KeyMethod.AES_128, "https://k", ByteArray(16) { 9 })
        assertArrayEquals(ByteArray(16) { 9 }, HlsCrypto.ivFor(explicit, 7))
        assertTrue(runCatching { HlsCrypto.decrypt(encrypted, ByteArray(8), iv) }.isFailure)
    }

    @Test
    fun namesTheOutput() {
        assertEquals("My Film.ts", HlsPlaylist.outputName("https://cdn.x.com/movies/My%20Film/720p/index.m3u8", "index.m3u8", fmp4 = false))
        assertEquals("Lecture 3.mp4", HlsPlaylist.outputName("https://h/x/master.m3u8", "Lecture 3.m3u8", fmp4 = true))
        assertEquals("cdn.x.com.ts", HlsPlaylist.outputName("https://cdn.x.com/master.m3u8", "master.m3u8", fmp4 = false))
        assertEquals(-1, HlsPlaylist.estimateTotal(0, 0, 10))
        assertEquals(1000, HlsPlaylist.estimateTotal(200, 2, 10))
    }
}
