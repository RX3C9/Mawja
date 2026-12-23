/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkResolversTest {
    @Test
    fun classifiesLinks() {
        assertEquals(LinkKind.HTTP, LinkResolvers.kind("https://x.com/file.zip"))
        assertEquals(LinkKind.HLS, LinkResolvers.kind("https://cdn.x.com/v/master.m3u8?token=1"))
        assertEquals(LinkKind.HLS, LinkResolvers.kind("HTTPS://CDN.X.COM/V/INDEX.M3U8"))
        assertEquals(LinkKind.DASH, LinkResolvers.kind("https://x.com/a.mpd"))
        assertEquals(LinkKind.FTP, LinkResolvers.kind("ftp://ftp.example.org/pub/a.iso"))
        assertEquals(LinkKind.FTPS, LinkResolvers.kind("ftps://ftp.example.org/a"))
        assertEquals(LinkKind.SFTP, LinkResolvers.kind("sftp://host/a"))
        assertEquals(LinkKind.MAGNET, LinkResolvers.kind("magnet:?xt=urn:btih:abc"))
        assertEquals(LinkKind.TORRENT_FILE, LinkResolvers.kind("https://x.com/linux.torrent"))
        assertEquals(LinkKind.YOUTUBE, LinkResolvers.kind("https://youtu.be/abc"))
        assertEquals(LinkKind.UNKNOWN, LinkResolvers.kind("mailto:a@b.c"))
    }

    @Test
    fun supportsWhatThisBuildFetches() {
        assertTrue(LinkResolvers.supported(LinkKind.HTTP))
        assertTrue(LinkResolvers.supported(LinkKind.HLS))
        assertTrue(LinkResolvers.supported(LinkKind.FTP))
        assertTrue(LinkResolvers.supported(LinkKind.TORRENT_FILE))
        assertFalse(LinkResolvers.supported(LinkKind.MAGNET))
        assertFalse(LinkResolvers.supported(LinkKind.FTPS))
        assertFalse(LinkResolvers.supported(LinkKind.SFTP))
        assertFalse(LinkResolvers.supported(LinkKind.DASH))
        assertFalse(LinkResolvers.supported(LinkKind.YOUTUBE))
    }

    @Test
    fun extractsSharedLinks() {
        assertEquals(
            listOf("https://x.com/a.zip", "ftp://h/b.iso"),
            ShareLinks.extract("Get it: https://x.com/a.zip. Or ftp://h/b.iso!"),
        )
        assertEquals(
            listOf("https://en.wikipedia.org/wiki/Nile_(river)"),
            ShareLinks.extract("(see https://en.wikipedia.org/wiki/Nile_(river))"),
        )
        assertEquals(listOf("https://x.com/a"), ShareLinks.extract("https://x.com/a https://x.com/a"))
        assertTrue(ShareLinks.extract(null).isEmpty())
        assertTrue(ShareLinks.extract("no links here").isEmpty())
        assertEquals("https://x.com/a", LinkResolvers.firstLink("«https://x.com/a»"))
    }

    @Test
    fun unwrapsRedirectors() {
        assertEquals(
            "https://x.com/a b.pdf",
            ShareLinks.unwrap("https://www.google.com/url?sa=t&q=https%3A%2F%2Fx.com%2Fa%20b.pdf&usg=1"),
        )
        assertEquals("https://x.com/v.mp4", ShareLinks.unwrap("https://l.facebook.com/l.php?u=https%3A%2F%2Fx.com%2Fv.mp4&h=AT0"))
        assertEquals("https://x.com/v.mp4", ShareLinks.extract("look https://l.instagram.com/?u=https%3A%2F%2Fx.com%2Fv.mp4&e=1").single())
        assertTrue(ShareLinks.isWrapped("https://www.google.com/url?q=https://x.com"))
        assertFalse(ShareLinks.isWrapped("https://x.com/url?q=1"))
        // A wrapper without a real link inside stays as it is.
        assertEquals("https://www.google.com/url?q=hello", ShareLinks.unwrap("https://www.google.com/url?q=hello"))
        assertEquals("hello", ShareLinks.queryParam("https://a/?x=1&q=hello#f", "q"))
        assertNull(ShareLinks.queryParam("https://a/?x=1", "q"))
    }

    @Test
    fun readsContentDisposition() {
        assertEquals("r.pdf", ContentDisposition.fileName("attachment; filename=\"r.pdf\""))
        assertEquals("plain.txt", ContentDisposition.fileName("attachment; filename=plain.txt"))
        val both = "attachment; filename=\"fallback.mp3\"; filename*=UTF-8''%D9%85%D9%84%D9%81.mp3"
        assertEquals("ملف.mp3", ContentDisposition.fileName(both))
        assertEquals("a;b \"c\".zip", ContentDisposition.fileName("attachment; filename=\"a;b \\\"c\\\".zip\""))
        assertEquals("€ rates.csv", ContentDisposition.fileName("attachment; filename*=utf-8'en'%E2%82%AC%20rates.csv"))
        assertEquals("c+d.txt", ContentDisposition.fileName("attachment; filename*=UTF-8''c+d.txt"))
        assertEquals("passwd", ContentDisposition.fileName("attachment; filename=\"../../etc/passwd\""))
        assertEquals("x.exe", ContentDisposition.fileName("attachment; filename=\"C:\\\\temp\\\\x.exe\""))
        assertNull(ContentDisposition.fileName("inline"))
        assertNull(ContentDisposition.fileName(null))
        assertNull(ContentDisposition.decodeExtended("no-quotes"))
        assertEquals(mapOf("filename" to "a", "size" to "3"), ContentDisposition.parameters("attachment; FileName=a; size=3"))
    }

    @Test
    fun fileNamesStillComeFromHeaderOrPath() {
        assertEquals("r.pdf", LinkRules.fileName("https://x.com/dl", "attachment; filename=\"r.pdf\""))
        assertEquals("a b.zip", LinkRules.fileName("https://x.com/a%20b.zip?x=1", null))
        assertEquals("a.iso", LinkRules.fileName("ftp://user:pw@ftp.x.org/pub/a.iso", null))
        assertEquals("download", LinkRules.fileName("https://x.com/", "inline"))
    }

    @Test
    fun resolvesRelativeUrls() {
        assertEquals("https://cdn.x.com/v/720/seg1.ts", resolveUrl("https://cdn.x.com/v/master.m3u8", "720/seg1.ts"))
        assertEquals("https://cdn.x.com/keys/k.bin", resolveUrl("https://cdn.x.com/v/a/index.m3u8?t=1", "../../keys/k.bin"))
        assertEquals("https://cdn.x.com/root.ts", resolveUrl("https://cdn.x.com/v/index.m3u8", "/root.ts"))
        assertEquals("https://other.com/s.ts", resolveUrl("https://cdn.x.com/v/index.m3u8", "https://other.com/s.ts"))
        assertEquals("https://cdn.x.com/v/a%20b.ts", resolveUrl("https://cdn.x.com/v/index.m3u8", "a b.ts"))
    }

    @Test
    fun registryPicksTheFirstResolverThatTakesALink() {
        val fake =
            object : LinkResolver {
                override val id = "test-fake"

                override fun canHandle(url: String) = url.startsWith("https://fake.test/")

                override fun resolve(url: String) = listOf(ResolvedFile(url, "f.bin"))
            }
        LinkResolvers.register(fake)
        assertEquals("test-fake", LinkResolvers.forUrl("https://fake.test/x")?.id)
        assertEquals("f.bin", LinkResolvers.resolve("https://fake.test/x").single().fileName)
        assertTrue(runCatching { LinkResolvers.resolve("magnet:?xt=urn:btih:abc") }.exceptionOrNull() is UnsupportedLinkException)
        assertTrue("test-fake" in LinkResolvers.ids())
    }
}
