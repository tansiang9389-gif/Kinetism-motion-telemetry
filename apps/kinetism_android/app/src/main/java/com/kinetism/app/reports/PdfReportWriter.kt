package com.kinetism.app.reports

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant

/** A written report file and its page count. */
data class WrittenReport(
    val file: File,
    val pages: Int,
)

/**
 * Draws a [ProgressReport] into an A4 PDF with Android's [PdfDocument] and saves it as
 * `cacheDir/reports/kinetism-report-<patientCode>-<yyyyMMdd>.pdf`, the folder the
 * `${applicationId}.reports` FileProvider shares. Call it off the main thread.
 */
object PdfReportWriter {
    const val FOLDER: String = "reports"

    /** Reports hold health data: older copies are removed when a new one is written. */
    private val KEEP: Duration = Duration.ofDays(1)

    fun write(
        context: Context,
        report: ProgressReport,
        now: Instant = Instant.now(),
    ): WrittenReport {
        val dir = File(context.cacheDir, FOLDER)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("The report folder could not be created.")
        removeOld(dir, now)
        val pages = layoutReport(report, measurer())
        val file = File(dir, report.fileName)
        val document = PdfDocument()
        try {
            for (page in pages) {
                val info = PdfDocument.PageInfo.Builder(PageSpec.WIDTH, PageSpec.HEIGHT, page.number).create()
                val pdfPage = document.startPage(info)
                drawPage(pdfPage.canvas, page)
                document.finishPage(pdfPage)
            }
            file.outputStream().use { document.writeTo(it) }
        } catch (e: IOException) {
            file.delete()
            throw e
        } finally {
            document.close()
        }
        return WrittenReport(file, pages.size)
    }

    /** Text measured with the fonts the PDF is drawn with. */
    internal fun measurer(): TextMeasurer = PaintMeasurer()

    private fun removeOld(
        dir: File,
        now: Instant,
    ) {
        val cutoff = now.minus(KEEP).toEpochMilli()
        dir.listFiles { f -> f.isFile && f.name.endsWith(".pdf") && f.lastModified() < cutoff }?.forEach { it.delete() }
    }

    private val regular: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    private val bold: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    private class PaintMeasurer : TextMeasurer {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun width(
            text: String,
            size: Float,
            bold: Boolean,
        ): Float {
            paint.typeface = if (bold) PdfReportWriter.bold else regular
            paint.textSize = size
            return paint.measureText(text)
        }
    }

    /** Draws one laid-out page onto [canvas] (a PDF page, or a bitmap in tests). */
    internal fun drawPage(
        canvas: Canvas,
        page: PdfPage,
    ) {
        val text = Paint(Paint.ANTI_ALIAS_FLAG)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
            }
        for (op in page.ops) {
            when (op) {
                is DrawOp.Text -> {
                    text.color = op.color
                    text.textSize = op.size
                    text.typeface = if (op.bold) bold else regular
                    text.textAlign =
                        when (op.align) {
                            Align.START -> Paint.Align.LEFT
                            Align.CENTER -> Paint.Align.CENTER
                            Align.END -> Paint.Align.RIGHT
                        }
                    canvas.drawText(op.text, op.x, op.baseline, text)
                }

                is DrawOp.Box -> {
                    fill.color = op.color
                    if (op.radius > 0f) {
                        canvas.drawRoundRect(op.left, op.top, op.right, op.bottom, op.radius, op.radius, fill)
                    } else {
                        canvas.drawRect(op.left, op.top, op.right, op.bottom, fill)
                    }
                }

                is DrawOp.Line -> {
                    stroke.color = op.color
                    stroke.strokeWidth = op.width
                    canvas.drawLine(op.x1, op.y1, op.x2, op.y2, stroke)
                }

                is DrawOp.Dot -> {
                    fill.color = op.color
                    canvas.drawCircle(op.x, op.y, op.radius, fill)
                }
            }
        }
    }
}
