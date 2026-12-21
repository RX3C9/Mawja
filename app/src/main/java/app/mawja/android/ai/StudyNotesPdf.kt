/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ai

/**
 * Study notes as a printable A4 page set, the pure part: every line is wrapped and placed here, with
 * a [measure] function standing in for the font, so the layout is tested on the JVM. Arabic lines
 * are anchored on the right, Latin lines on the left; the time of each point sits on the leading side.
 * [StudyNotesPdfWriter] only draws what this returns.
 */
object StudyNotesPdf {
    const val PAGE_WIDTH = 595
    const val PAGE_HEIGHT = 842
    const val MARGIN = 48f
    const val STAMP_WIDTH = 58f
    private const val LINE_SPACING = 1.45f
    private const val FOOTER_ROOM = 28f

    enum class Style(
        val size: Float,
    ) {
        TITLE(22f),
        SUBTITLE(13f),
        SECTION(14f),
        STAMP(10.5f),
        BODY(11f),
        FOOTER(8f),
    }

    enum class Anchor { LEFT, RIGHT, CENTER }

    data class Run(
        val text: String,
        val x: Float,
        val baseline: Float,
        val style: Style,
        val anchor: Anchor,
    )

    data class Page(
        val number: Int,
        val runs: List<Run>,
    )

    /** True when the first letter with a direction is Arabic, Hebrew or another right-to-left script. */
    fun isRtl(text: String): Boolean {
        for (c in text) {
            when (Character.getDirectionality(c)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
                -> return true

                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false

                else -> {}
            }
        }
        return false
    }

    /** [text] cut into lines no wider than [maxWidth]; a word longer than a line is cut by letters. */
    fun wrap(
        text: String,
        maxWidth: Float,
        style: Style,
        measure: (String, Style) -> Float,
    ): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val lines = ArrayList<String>()
        var line = ""
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (measure(candidate, style) <= maxWidth) {
                line = candidate
                continue
            }
            if (line.isNotEmpty()) lines += line
            line = ""
            var rest = word
            while (measure(rest, style) > maxWidth && rest.length > 1) {
                var cut = rest.length - 1
                while (cut > 1 && measure(rest.substring(0, cut), style) > maxWidth) cut--
                lines += rest.substring(0, cut)
                rest = rest.substring(cut)
            }
            line = rest
        }
        if (line.isNotEmpty()) lines += line
        return lines
    }

    fun lineHeight(style: Style): Float = style.size * LINE_SPACING

    /**
     * The pages: [heading] and [subtitle] on top of the first, then each section's title and points.
     * [footer] gets the page number and the page count. Empty when there is nothing to write.
     */
    fun layout(
        heading: String,
        subtitle: String?,
        sections: List<StudyNotes.Section>,
        footer: (page: Int, pages: Int) -> String,
        measure: (String, Style) -> Float,
    ): List<Page> {
        if (sections.none { it.points.isNotEmpty() }) return emptyList()
        val left = MARGIN
        val right = PAGE_WIDTH - MARGIN
        val full = right - left
        val bottom = PAGE_HEIGHT - MARGIN - FOOTER_ROOM
        val pages = ArrayList<MutableList<Run>>()
        var runs = ArrayList<Run>().also { pages += it }
        var y = MARGIN

        fun newPage() {
            runs = ArrayList<Run>().also { pages += it }
            y = MARGIN
        }

        fun ensure(room: Float) {
            if (y + room > bottom && runs.isNotEmpty()) newPage()
        }

        fun block(
            text: String,
            style: Style,
            width: Float = full,
        ) {
            val rtl = isRtl(text)
            for (l in wrap(text, width, style, measure)) {
                ensure(lineHeight(style))
                y += lineHeight(style)
                runs += Run(l, if (rtl) right else left, y, style, if (rtl) Anchor.RIGHT else Anchor.LEFT)
            }
        }

        block(heading, Style.TITLE)
        if (!subtitle.isNullOrBlank()) block(subtitle, Style.SUBTITLE)
        y += lineHeight(Style.BODY) / 2

        for (section in sections) {
            if (section.points.isEmpty()) continue
            // A section title never sits alone at the foot of a page.
            ensure(lineHeight(Style.SECTION) + 2 * lineHeight(Style.BODY))
            y += lineHeight(Style.BODY) / 2
            val head = StudyNotes.stamp(section.startMs) + (section.title?.let { "  ·  $it" } ?: "")
            block(head, Style.SECTION)
            for (point in section.points) {
                val rtl = isRtl(point.text)
                val lines = wrap(point.text, full - STAMP_WIDTH, Style.BODY, measure)
                if (lines.isEmpty()) continue
                ensure(lineHeight(Style.BODY) * minOf(lines.size, 2))
                y += lineHeight(Style.BODY) * 0.35f
                lines.forEachIndexed { i, l ->
                    ensure(lineHeight(Style.BODY))
                    y += lineHeight(Style.BODY)
                    val anchor = if (rtl) Anchor.RIGHT else Anchor.LEFT
                    if (i == 0) runs += Run(StudyNotes.stamp(point.startMs), if (rtl) right else left, y, Style.STAMP, anchor)
                    val x = if (rtl) right - STAMP_WIDTH else left + STAMP_WIDTH
                    runs += Run(l, x, y, Style.BODY, anchor)
                }
            }
        }
        val total = pages.size
        return pages.mapIndexed { i, r ->
            val footerRun = Run(footer(i + 1, total), PAGE_WIDTH / 2f, PAGE_HEIGHT - MARGIN / 2f, Style.FOOTER, Anchor.CENTER)
            Page(i + 1, r + footerRun)
        }
    }

    /** "mawja-notes-how-rivers-move.pdf": ASCII letters and digits of [title] only, else the date-free default. */
    fun fileName(title: String?): String {
        val slug =
            title
                .orEmpty()
                .lowercase()
                .map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }
                .joinToString("")
                .replace(Regex("-+"), "-")
                .trim('-')
                .take(40)
                .trim('-')
        return if (slug.isEmpty()) "mawja-notes.pdf" else "mawja-notes-$slug.pdf"
    }
}
