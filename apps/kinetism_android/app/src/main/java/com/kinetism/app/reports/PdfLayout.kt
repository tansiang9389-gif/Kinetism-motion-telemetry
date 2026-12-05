package com.kinetism.app.reports

import com.kinetism.app.ui.progress.dateTime
import kotlin.math.ceil
import kotlin.math.max

/*
 * Pure page layout of the report: blocks become positioned drawing operations on A4
 * pages, each with the same header and a "Page i of n" footer. Text is measured through
 * [TextMeasurer], so pagination is tested on the JVM and drawn by Android's PdfDocument.
 */

/** Width of [text] in points (Android Paint in the app, a fixed-width stand-in in tests). */
fun interface TextMeasurer {
    fun width(
        text: String,
        size: Float,
        bold: Boolean,
    ): Float
}

enum class Align { START, CENTER, END }

sealed interface DrawOp {
    data class Text(
        val x: Float,
        val baseline: Float,
        val text: String,
        val size: Float,
        val bold: Boolean,
        val color: Int,
        val align: Align = Align.START,
    ) : DrawOp

    data class Box(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val color: Int,
        val radius: Float = 0f,
    ) : DrawOp

    data class Line(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val color: Int,
        val width: Float,
    ) : DrawOp

    data class Dot(
        val x: Float,
        val y: Float,
        val radius: Float,
        val color: Int,
    ) : DrawOp
}

data class PdfPage(
    val number: Int,
    val ops: List<DrawOp>,
)

/** Text repeated on every page. */
data class PageFrame(
    val title: String,
    val subject: String,
    val detail: String,
    val flag: String?,
    val footer: String,
)

/** A4 portrait in PostScript points (1/72 inch). */
object PageSpec {
    const val WIDTH: Int = 595
    const val HEIGHT: Int = 842
    const val MARGIN: Float = 40f
    const val BODY_TOP: Float = MARGIN + 42f
    const val BODY_BOTTOM: Float = HEIGHT - MARGIN - 24f
}

private const val LINE = 1.4f
private const val BASE = 1.05f
private const val BODY = 10f
private const val SMALL = 8.5f
private const val SWATCH = 8f
private const val HEADING = 26f
private const val KEEP_WITH_NEXT = 56f
private const val KEEP_LINES = 4
private const val CHART_HEIGHT = 170f
private const val BAR_HEIGHT = 130f

fun pageFrame(report: ProgressReport): PageFrame = PageFrame(
    title = "KINETISM · PROGRESS REPORT",
    subject = "${report.patientName} · ${report.patientCode}",
    detail = report.period.label,
    flag = if (report.demo) "DEMO · synthetic data" else null,
    footer = "Generated ${dateTime(report.generatedAt, report.zone)} · Development software, not a validated medical device",
)

fun layoutReport(
    report: ProgressReport,
    measure: TextMeasurer,
): List<PdfPage> = layoutPages(reportBlocks(report), pageFrame(report), measure)

fun layoutPages(
    blocks: List<DocBlock>,
    frame: PageFrame,
    measure: TextMeasurer,
): List<PdfPage> {
    val flow = PageFlow(measure)
    blocks.forEach(flow::add)
    return flow.finish(frame)
}

/** Greedy word wrap; a word wider than the line is broken. Blank input gives one empty line. */
internal fun wrapText(
    text: String,
    size: Float,
    bold: Boolean,
    maxWidth: Float,
    measure: TextMeasurer,
): List<String> {
    val lines = mutableListOf<String>()
    for (paragraph in text.split('\n')) {
        var line = ""
        for (word in paragraph.split(' ')) {
            if (word.isEmpty()) continue
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (measure.width(candidate, size, bold) <= maxWidth) {
                line = candidate
                continue
            }
            if (line.isNotEmpty()) lines += line
            line = word
            while (line.length > 1 && measure.width(line, size, bold) > maxWidth) {
                var cut = line.length - 1
                while (cut > 1 && measure.width(line.substring(0, cut), size, bold) > maxWidth) cut--
                lines += line.substring(0, cut)
                line = line.substring(cut)
            }
        }
        lines += line
    }
    return lines
}

/** [text] shortened with an ellipsis to fit [maxWidth]. */
internal fun fitText(
    text: String,
    size: Float,
    bold: Boolean,
    maxWidth: Float,
    measure: TextMeasurer,
): String {
    if (measure.width(text, size, bold) <= maxWidth) return text
    var end = text.length
    while (end > 0 && measure.width(text.substring(0, end) + "…", size, bold) > maxWidth) end--
    return text.substring(0, end).trimEnd() + "…"
}

internal class PageFlow(
    private val measure: TextMeasurer,
) {
    private val bodies = mutableListOf<MutableList<DrawOp>>()
    private var ops = mutableListOf<DrawOp>()
    private var y = PageSpec.BODY_TOP
    private val left = PageSpec.MARGIN
    private val right = PageSpec.WIDTH - PageSpec.MARGIN
    private val width = right - left

    init {
        newPage()
    }

    private fun newPage() {
        ops = mutableListOf()
        bodies += ops
        y = PageSpec.BODY_TOP
    }

    private val atTop: Boolean get() = y <= PageSpec.BODY_TOP

    /** A new page unless [height] still fits; something taller than a page starts its own page. */
    private fun ensure(height: Float) {
        if (y + height > PageSpec.BODY_BOTTOM && !atTop) newPage()
    }

    fun add(block: DocBlock) {
        when (block) {
            is DocBlock.Title -> title(block)
            is DocBlock.Heading -> heading(block.text)
            is DocBlock.Paragraph -> paragraph(block.text, if (block.small) SMALL else BODY, if (block.small) PrintColors.MUTED else PrintColors.INK)
            is DocBlock.Notice -> notice(block.text)
            is DocBlock.Facts -> facts(block.rows)
            is DocBlock.Table -> table(block)
            is DocBlock.LineChart -> lineChart(block)
            is DocBlock.BarChart -> barChart(block)
        }
    }

    fun finish(frame: PageFrame): List<PdfPage> = bodies.mapIndexed { i, body -> PdfPage(i + 1, frameOps(frame, i + 1, bodies.size) + body) }

    private fun text(
        x: Float,
        baseline: Float,
        text: String,
        size: Float,
        bold: Boolean,
        color: Int,
        align: Align = Align.START,
    ) {
        ops += DrawOp.Text(x, baseline, text, size, bold, color, align)
    }

    private fun title(block: DocBlock.Title) {
        ensure(56f)
        text(left, y + 20f, fitText(block.text, 20f, true, width, measure), 20f, true, PrintColors.INK)
        y += 30f
        block.subtitle?.let {
            text(left, y + 11f, fitText(it, 11f, true, width, measure), 11f, true, PrintColors.WARN_INK)
            y += 18f
        }
        y += 6f
    }

    private fun heading(title: String) {
        if (!atTop) y += 12f
        ensure(HEADING + KEEP_WITH_NEXT)
        text(left, y + 13f, fitText(title, 13f, true, width, measure), 13f, true, PrintColors.ACCENT)
        ops += DrawOp.Line(left, y + 19f, right, y + 19f, PrintColors.RULE, 0.8f)
        y += HEADING
    }

    private fun paragraph(
        body: String,
        size: Float,
        color: Int,
    ) {
        val lh = size * LINE
        val lines = wrapText(body, size, false, width, measure)
        // Short paragraphs stay on one page; long ones flow line by line.
        if (lines.size <= KEEP_LINES) ensure(lines.size * lh)
        for (line in lines) {
            ensure(lh)
            text(left, y + size * BASE, line, size, false, color)
            y += lh
        }
        y += 4f
    }

    private fun notice(body: String) {
        val size = 9.5f
        val pad = 8f
        val lh = size * LINE
        val lines = wrapText(body, size, false, width - 2 * pad, measure)
        val height = lines.size * lh + 2 * pad
        ensure(height)
        ops += DrawOp.Box(left, y, right, y + height, PrintColors.WARN_BG, 4f)
        lines.forEachIndexed { i, line -> text(left + pad, y + pad + i * lh + size * BASE, line, size, false, PrintColors.WARN_INK) }
        y += height + 8f
    }

    private fun facts(rows: List<Pair<String, String>>) {
        val keyWidth = width * 0.3f
        val keySize = 9f
        val lh = BODY * LINE
        for ((key, value) in rows) {
            val keys = wrapText(key, keySize, true, keyWidth - 10f, measure)
            val values = wrapText(value, BODY, false, width - keyWidth, measure)
            val height = max(keys.size, values.size) * lh
            ensure(height)
            keys.forEachIndexed { i, line -> text(left, y + i * lh + BODY * BASE, line, keySize, true, PrintColors.MUTED) }
            values.forEachIndexed { i, line -> text(left + keyWidth, y + i * lh + BODY * BASE, line, BODY, false, PrintColors.INK) }
            y += height
        }
        y += 6f
    }

    private fun table(block: DocBlock.Table) {
        val total = block.columns.sumOf { it.weight.toDouble() }.toFloat()
        val widths = block.columns.map { width * it.weight / total }
        val xs = widths.runningFold(left) { x, w -> x + w }
        val pad = 4f
        val headSize = 8.5f
        val cellSize = 9f
        val lh = cellSize * LINE
        val heads = block.columns.mapIndexed { i, c -> wrapText(c.title, headSize, true, widths[i] - 2 * pad, measure) }
        val headHeight = heads.maxOf { it.size } * headSize * LINE + 2 * pad
        val cells =
            block.rows.map { row ->
                row.mapIndexed { i, cell ->
                    val swatch = if (cell.swatch != null) SWATCH + 4f else 0f
                    wrapText(cell.text, cellSize, false, (widths.getOrElse(i) { 0f }) - 2 * pad - swatch, measure)
                }
            }

        fun header() {
            ops += DrawOp.Box(left, y, right, y + headHeight, PrintColors.PANEL)
            heads.forEachIndexed { i, lines ->
                lines.forEachIndexed { j, line ->
                    val baseline = y + pad + j * headSize * LINE + headSize * BASE
                    if (block.columns[i].alignEnd) {
                        text(xs[i + 1] - pad, baseline, line, headSize, true, PrintColors.MUTED, Align.END)
                    } else {
                        text(xs[i] + pad, baseline, line, headSize, true, PrintColors.MUTED)
                    }
                }
            }
            y += headHeight
        }

        val firstHeight = cells.firstOrNull()?.let { r -> (r.maxOfOrNull { it.size } ?: 1) * lh + 2 * pad } ?: 0f
        ensure(headHeight + firstHeight)
        header()
        block.rows.forEachIndexed { r, row ->
            val lines = cells[r]
            val height = (lines.maxOfOrNull { it.size } ?: 1) * lh + 2 * pad
            if (y + height > PageSpec.BODY_BOTTOM) {
                newPage()
                header()
            }
            row.forEachIndexed { i, cell ->
                if (i < block.columns.size) {
                    var x = xs[i] + pad
                    cell.swatch?.let { color ->
                        ops += DrawOp.Box(x, y + pad + 1.5f, x + SWATCH, y + pad + 1.5f + SWATCH, color, 1.5f)
                        x += SWATCH + 4f
                    }
                    lines[i].forEachIndexed { j, line ->
                        val baseline = y + pad + j * lh + cellSize * BASE
                        if (block.columns[i].alignEnd) {
                            text(xs[i + 1] - pad, baseline, line, cellSize, false, PrintColors.INK, Align.END)
                        } else {
                            text(x, baseline, line, cellSize, false, PrintColors.INK)
                        }
                    }
                }
            }
            ops += DrawOp.Line(left, y + height, right, y + height, PrintColors.RULE, 0.5f)
            y += height
        }
        y += 10f
    }

    private fun lineChart(block: DocBlock.LineChart) {
        ensure(CHART_HEIGHT + 20f)
        val top = y
        val bottom = y + CHART_HEIGHT
        ops += DrawOp.Box(left, top, right, bottom, PrintColors.PANEL, 4f)
        val pl = left + 36f
        val pr = right - 14f
        val pt = top + 12f
        val pb = bottom - 22f
        val span = (block.xTo - block.xFrom).takeIf { it > 0.0 } ?: 1.0
        val yMax = block.yMax.takeIf { it > 0.0 } ?: 1.0

        fun px(x: Double): Float = (pl + (x - block.xFrom).coerceIn(0.0, span) / span * (pr - pl)).toFloat()

        fun py(v: Double): Float = (pb - v.coerceIn(0.0, yMax) / yMax * (pb - pt)).toFloat()

        for (t in block.yTicks) {
            val ty = py(t)
            ops += DrawOp.Line(pl, ty, pr, ty, PrintColors.RULE, 0.6f)
            text(pl - 5f, ty + 3f, "${t.toInt()}${block.yUnit}", 8f, false, PrintColors.MUTED, Align.END)
        }
        for ((x, label) in block.xLabels) {
            val w = measure.width(label, 8f, false)
            text(px(x).coerceIn(pl + w / 2, pr - w / 2), pb + 13f, label, 8f, false, PrintColors.MUTED, Align.CENTER)
        }
        for (s in block.series) {
            val pts = s.points.sortedBy { it.first }.map { (x, v) -> px(x) to py(v) }
            for (i in 1 until pts.size) ops += DrawOp.Line(pts[i - 1].first, pts[i - 1].second, pts[i].first, pts[i].second, s.color, 1.6f)
            for ((x, v) in pts) ops += DrawOp.Dot(x, v, 2.4f, s.color)
        }
        y = bottom + 6f
        legend(block.series.map { it.color to it.label })
        y += 6f
    }

    private fun legend(items: List<Pair<Int, String>>) {
        val lh = SMALL * LINE
        var x = left
        ensure(lh)
        for ((color, label) in items) {
            val w = SWATCH + 4f + measure.width(label, SMALL, false) + 14f
            if (x + w > right && x > left) {
                x = left
                y += lh
                ensure(lh)
            }
            ops += DrawOp.Box(x, y + 1.5f, x + SWATCH, y + 1.5f + SWATCH, color, 1.5f)
            text(x + SWATCH + 4f, y + SMALL * BASE, label, SMALL, false, PrintColors.INK)
            x += w
        }
        y += lh
    }

    private fun barChart(block: DocBlock.BarChart) {
        ensure(BAR_HEIGHT)
        val top = y
        val bottom = y + BAR_HEIGHT
        ops += DrawOp.Box(left, top, right, bottom, PrintColors.PANEL, 4f)
        val pl = left + 28f
        val pr = right - 10f
        val pt = top + 14f
        val pb = bottom - 20f
        val maxValue = max(1, block.bars.maxOfOrNull { it.value } ?: 0)

        fun py(v: Int): Float = pb - v.toFloat() / maxValue * (pb - pt)

        for (t in listOf(0, maxValue / 2, maxValue).distinct()) {
            ops += DrawOp.Line(pl, py(t), pr, py(t), PrintColors.RULE, 0.6f)
            text(pl - 5f, py(t) + 3f, t.toString(), 8f, false, PrintColors.MUTED, Align.END)
        }
        val n = block.bars.size.coerceAtLeast(1)
        val slot = (pr - pl) / n
        val barWidth = slot * 0.7f
        val labelWidth = block.bars.maxOfOrNull { measure.width(it.label, 7.5f, false) } ?: 0f
        val every = max(1, ceil((labelWidth + 4f) / slot).toInt())
        block.bars.forEachIndexed { i, bar ->
            val x = pl + i * slot + (slot - barWidth) / 2
            val center = x + barWidth / 2
            if (bar.value > 0) {
                ops += DrawOp.Box(x, py(bar.value), x + barWidth, pb, PrintColors.ACCENT, 1f)
                if (measure.width(bar.value.toString(), 7f, true) <= slot) text(center, py(bar.value) - 2.5f, bar.value.toString(), 7f, true, PrintColors.INK, Align.CENTER)
            }
            if ((block.bars.size - 1 - i) % every == 0) text(center, pb + 12f, bar.label, 7.5f, false, PrintColors.MUTED, Align.CENTER)
        }
        y = bottom + 8f
    }

    private fun frameOps(
        frame: PageFrame,
        number: Int,
        total: Int,
    ): List<DrawOp> {
        val top = PageSpec.MARGIN
        val half = width / 2 - 6f
        val foot = PageSpec.HEIGHT - PageSpec.MARGIN
        val page = "Page $number of $total"
        val pageWidth = measure.width(page, 7.5f, false)
        return listOfNotNull(
            DrawOp.Text(left, top + 9f, fitText(frame.title, 8.5f, true, half, measure), 8.5f, true, PrintColors.ACCENT),
            DrawOp.Text(right, top + 9f, fitText(frame.subject, 8.5f, true, half, measure), 8.5f, true, PrintColors.INK, Align.END),
            DrawOp.Text(left, top + 21f, fitText(frame.detail, 8f, false, half, measure), 8f, false, PrintColors.MUTED),
            frame.flag?.let { DrawOp.Text(right, top + 21f, fitText(it, 8f, true, half, measure), 8f, true, PrintColors.WARN_INK, Align.END) },
            DrawOp.Line(left, top + 28f, right, top + 28f, PrintColors.RULE, 0.8f),
            DrawOp.Line(left, foot - 12f, right, foot - 12f, PrintColors.RULE, 0.5f),
            DrawOp.Text(left, foot, fitText(frame.footer, 7.5f, false, width - pageWidth - 12f, measure), 7.5f, false, PrintColors.MUTED),
            DrawOp.Text(right, foot, page, 7.5f, false, PrintColors.MUTED, Align.END),
        )
    }
}
