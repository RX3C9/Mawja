/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ai

import app.mawja.android.ai.StudyNotesPdf.Anchor
import app.mawja.android.ai.StudyNotesPdf.Style
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StudyNotesPdfTest {
    /** Every letter is half as wide as the font is tall. */
    private val measure: (String, Style) -> Float = { text, style -> text.length * style.size * 0.5f }
    private val footer: (Int, Int) -> String = { page, pages -> "page $page of $pages" }

    private fun section(
        startMs: Long,
        title: String?,
        vararg points: String,
    ) = StudyNotes.Section(startMs, title, points.mapIndexed { i, t -> VideoInsights.Moment(startMs + i * 1000L, t) })

    @Test
    fun `lines never run past the width`() {
        val lines = StudyNotesPdf.wrap("one two three four five six seven", 60f, Style.BODY, measure)
        assertThat(lines.joinToString(" ")).isEqualTo("one two three four five six seven")
        lines.forEach { assertThat(measure(it, Style.BODY)).isAtMost(60f) }
    }

    @Test
    fun `a word longer than a line is cut by letters`() {
        val lines = StudyNotesPdf.wrap("abcdefghijklmnopqrstuvwxyz", 55f, Style.BODY, measure)
        assertThat(lines.joinToString("")).isEqualTo("abcdefghijklmnopqrstuvwxyz")
        assertThat(lines.size).isGreaterThan(1)
        lines.forEach { assertThat(measure(it, Style.BODY)).isAtMost(55f) }
    }

    @Test
    fun `arabic is anchored on the right, latin on the left`() {
        assertThat(StudyNotesPdf.isRtl("12:00 النيل")).isTrue()
        assertThat(StudyNotesPdf.isRtl("The Nile")).isFalse()
        val pages = StudyNotesPdf.layout("Notes", null, listOf(section(0, null, "النيل أطول نهر", "Rivers move")), footer, measure)
        val body = pages.single().runs.filter { it.style == Style.BODY }
        assertThat(body.first { it.text.contains("النيل") }.anchor).isEqualTo(Anchor.RIGHT)
        assertThat(body.first { it.text.contains("Rivers") }.anchor).isEqualTo(Anchor.LEFT)
    }

    @Test
    fun `long notes run onto more pages, each with its footer, all inside the margins`() {
        val many = (0 until 40).map { section(it * 60_000L, "Part $it", "point a of part $it", "point b of part $it") }
        val pages = StudyNotesPdf.layout("Notes", "A video", many, footer, measure)
        assertThat(pages.size).isGreaterThan(1)
        pages.forEachIndexed { i, p ->
            assertThat(p.number).isEqualTo(i + 1)
            assertThat(p.runs.last().text).isEqualTo("page ${i + 1} of ${pages.size}")
            p.runs.filter { it.style != Style.FOOTER }.forEach {
                assertThat(it.baseline).isAtMost(StudyNotesPdf.PAGE_HEIGHT - StudyNotesPdf.MARGIN)
                assertThat(it.baseline).isGreaterThan(StudyNotesPdf.MARGIN)
            }
        }
        // Every point made it in, with its time.
        val stamps = pages.flatMap { it.runs }.count { it.style == Style.STAMP }
        assertThat(stamps).isEqualTo(80)
    }

    @Test
    fun `nothing to note makes no pages`() {
        assertThat(StudyNotesPdf.layout("Notes", null, emptyList(), footer, measure)).isEmpty()
    }

    @Test
    fun `file names are plain ascii`() {
        assertThat(StudyNotesPdf.fileName("How Rivers Move!")).isEqualTo("mawja-notes-how-rivers-move.pdf")
        assertThat(StudyNotesPdf.fileName("النيل")).isEqualTo("mawja-notes.pdf")
        assertThat(StudyNotesPdf.fileName(null)).isEqualTo("mawja-notes.pdf")
    }
}
