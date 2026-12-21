/*
 * Copyright (C) 2026 Mawja contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package app.mawja.android.ai

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Draws [StudyNotesPdf]'s pages with the platform's [PdfDocument] (no library) into the app cache
 * (cache/notes, listed in shared_file_paths.xml so it can be shared). Only the newest file is kept.
 */
object StudyNotesPdfWriter {
    private const val DIR = "notes"
    private const val ACCENT = 0xFF1565C0.toInt()
    private const val INK = 0xFF1B1B1F.toInt()
    private const val MUTED = 0xFF6B6B74.toInt()

    private fun paintFor(style: StudyNotesPdf.Style): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = style.size
            typeface =
                when (style) {
                    StudyNotesPdf.Style.TITLE, StudyNotesPdf.Style.SECTION, StudyNotesPdf.Style.STAMP -> Typeface.DEFAULT_BOLD
                    else -> Typeface.DEFAULT
                }
            color =
                when (style) {
                    StudyNotesPdf.Style.SECTION, StudyNotesPdf.Style.STAMP -> ACCENT
                    StudyNotesPdf.Style.SUBTITLE, StudyNotesPdf.Style.FOOTER -> MUTED
                    else -> INK
                }
        }

    /** The PDF file, or null when there is nothing to write or the phone could not write it. */
    suspend fun write(
        context: Context,
        heading: String,
        subtitle: String?,
        sections: List<StudyNotes.Section>,
        footer: (page: Int, pages: Int) -> String,
    ): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val paints = StudyNotesPdf.Style.entries.associateWith { paintFor(it) }
                val pages =
                    StudyNotesPdf.layout(heading, subtitle, sections, footer) { text, style ->
                        paints.getValue(style).measureText(text)
                    }
                if (pages.isEmpty()) return@runCatching null
                val bar = Paint().apply { color = ACCENT }
                val document = PdfDocument()
                try {
                    for (p in pages) {
                        val info = PdfDocument.PageInfo.Builder(StudyNotesPdf.PAGE_WIDTH, StudyNotesPdf.PAGE_HEIGHT, p.number).create()
                        val page = document.startPage(info)
                        val canvas = page.canvas
                        canvas.drawColor(Color.WHITE)
                        canvas.drawRect(0f, 0f, StudyNotesPdf.PAGE_WIDTH.toFloat(), 6f, bar)
                        for (run in p.runs) {
                            val paint = paints.getValue(run.style)
                            paint.textAlign =
                                when (run.anchor) {
                                    StudyNotesPdf.Anchor.LEFT -> Paint.Align.LEFT
                                    StudyNotesPdf.Anchor.RIGHT -> Paint.Align.RIGHT
                                    StudyNotesPdf.Anchor.CENTER -> Paint.Align.CENTER
                                }
                            canvas.drawText(run.text, run.x, run.baseline, paint)
                        }
                        document.finishPage(page)
                    }
                    val dir = File(context.applicationContext.cacheDir, DIR)
                    dir.mkdirs()
                    dir.listFiles()?.forEach { it.delete() }
                    val file = File(dir, StudyNotesPdf.fileName(subtitle))
                    file.outputStream().use { document.writeTo(it) }
                    file
                } finally {
                    document.close()
                }
            }.getOrNull()
        }
}
