/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaToolPlanTest {
    @Test
    fun parsesTimes() {
        assertEquals(90_000L, ToolPlan.parseTime("90"))
        assertEquals(90_000L, ToolPlan.parseTime("1:30"))
        assertEquals(3_723_000L, ToolPlan.parseTime("01:02:03"))
        assertEquals(90_500L, ToolPlan.parseTime("1:30.5"))
        assertEquals(90_000L, ToolPlan.parseTime(" ١:٣٠ "))
        assertEquals(250L, ToolPlan.parseTime("0,25"))
        assertNull(ToolPlan.parseTime("1:60"))
        assertNull(ToolPlan.parseTime("1:75:00"))
        assertNull(ToolPlan.parseTime("1::2"))
        assertNull(ToolPlan.parseTime("-5"))
        assertNull(ToolPlan.parseTime("abc"))
        assertNull(ToolPlan.parseTime(""))
        assertNull(ToolPlan.parseTime(null))
    }

    @Test
    fun formatsTimes() {
        assertEquals("1:30.5", ToolPlan.formatTime(90_500))
        assertEquals("1:02:03", ToolPlan.formatTime(3_723_000))
        assertEquals("0:05", ToolPlan.formatTime(5_000))
        assertEquals("0:00.25", ToolPlan.formatTime(250))
        assertEquals("45s", ToolPlan.label(45_000))
        assertEquals("1m30s", ToolPlan.label(90_000))
        assertEquals("1h02m03s", ToolPlan.label(3_723_000))
        assertEquals("0s", ToolPlan.label(0))
    }

    @Test
    fun checksTrims() {
        val minutes10 = 600_000L
        val ok = ToolPlan.Trim(ToolPlan.TrimCheck.OK, ToolRequest(MediaTool.TRIM, 10_000, 90_000))
        assertEquals(ok, ToolPlan.trim("0:10", "1:30", minutes10))
        assertEquals(ToolPlan.TrimCheck.NOTHING_TO_TRIM, ToolPlan.trim("", "", minutes10).check)
        assertEquals(ToolPlan.TrimCheck.BAD_START, ToolPlan.trim("x", "", minutes10).check)
        assertEquals(ToolPlan.TrimCheck.BAD_END, ToolPlan.trim("", "y", minutes10).check)
        assertEquals(ToolPlan.TrimCheck.START_PAST_END, ToolPlan.trim("11:00", "", minutes10).check)
        assertEquals(ToolPlan.TrimCheck.END_BEFORE_START, ToolPlan.trim("1:00", "0:30", minutes10).check)
        assertEquals(ToolPlan.TrimCheck.TOO_SHORT, ToolPlan.trim("1:00", "1:00.5", minutes10).check)
        assertEquals(ToolPlan.TrimCheck.TOO_SHORT, ToolPlan.trim("9:59.5", "", minutes10).check)
        // An end past the file means "to the end".
        assertEquals(ToolRequest(MediaTool.TRIM, 60_000, null), ToolPlan.trim("1:00", "20:00", minutes10).request)
        // Unknown length: only the order is checked.
        assertEquals(ToolRequest(MediaTool.TRIM, 5_000, null), ToolPlan.trim("5", "", 0).request)
        assertNull(ToolPlan.trim("x", "", minutes10).request)
    }

    @Test
    fun picksTheToolsThatFitAFile() {
        val all = listOf(MediaTool.TRIM, MediaTool.AUDIO, MediaTool.COMPRESS_720, MediaTool.COMPRESS_480)
        assertEquals(all, ToolPlan.toolsFor("a.mp4", "video/mp4", 1080))
        assertEquals(all, ToolPlan.toolsFor("stream.ts", null))
        assertEquals(listOf(MediaTool.TRIM, MediaTool.AUDIO, MediaTool.COMPRESS_480), ToolPlan.toolsFor("a.mp4", null, 720))
        assertEquals(listOf(MediaTool.TRIM, MediaTool.AUDIO), ToolPlan.toolsFor("a.mp4", null, 480))
        assertEquals(listOf(MediaTool.TRIM), ToolPlan.toolsFor("song.mp3", null))
        assertEquals(emptyList<MediaTool>(), ToolPlan.toolsFor("old.wmv", null))
        assertEquals(emptyList<MediaTool>(), ToolPlan.toolsFor("doc.pdf", "application/pdf"))
    }

    @Test
    fun namesAndTypesTheOutput() {
        val trim = ToolRequest(MediaTool.TRIM, 10_000, 90_000)
        assertEquals("My Film (10s-1m30s).mp4", ToolPlan.outputName("My Film.ts", "video/mp2t", trim))
        assertEquals("My Film.m4a", ToolPlan.outputName("My Film.mp4", null, ToolRequest(MediaTool.AUDIO)))
        assertEquals("My Film (720p).mp4", ToolPlan.outputName("My Film.mp4", null, ToolRequest(MediaTool.COMPRESS_720)))
        assertEquals("song (5s-end).m4a", ToolPlan.outputName("song.mp3", null, ToolRequest(MediaTool.TRIM, 5_000)))
        assertEquals("audio/mp4", ToolPlan.mimeType(MediaTool.AUDIO, "a.mp4", null))
        assertEquals("video/mp4", ToolPlan.mimeType(MediaTool.TRIM, "a.mp4", null))
        assertEquals("audio/mp4", ToolPlan.mimeType(MediaTool.TRIM, "a.mp3", null))
        assertEquals("trim", ToolPlan.tag(MediaTool.TRIM))
    }

    @Test
    fun encoderTargets() {
        assertEquals(720, ToolPlan.targetHeight(MediaTool.COMPRESS_720))
        assertEquals(480, ToolPlan.targetHeight(MediaTool.COMPRESS_480))
        assertEquals(0, ToolPlan.targetHeight(MediaTool.TRIM))
        assertEquals(2_500_000, ToolPlan.bitrate(MediaTool.COMPRESS_720))
        assertEquals(1_200_000, ToolPlan.bitrate(MediaTool.COMPRESS_480))
        assertEquals(0, ToolPlan.bitrate(MediaTool.AUDIO))
    }
}
