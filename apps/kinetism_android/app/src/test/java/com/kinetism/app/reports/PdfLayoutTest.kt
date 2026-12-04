package com.kinetism.app.reports

import com.kinetism.data.demo.DemoIds
import com.kinetism.data.demo.DemoSeed
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PdfLayoutTest {
    private val frame = PageFrame("KINETISM · PROGRESS REPORT", "Pat Report · PT-7", "Last 30 days", null, "Generated today")

    private fun texts(page: PdfPage): List<String> = page.ops.filterIsInstance<DrawOp.Text>().map { it.text }

    @Test
    fun `a long table runs over pages with the header and page numbers on each`() {
        val rows = (1..120).map { i -> listOf(TableCell("Row $i"), TableCell("${i * 2}°")) }
        val table = DocBlock.Table(listOf(TableColumn("Date", 2f), TableColumn("Peak angle", 1f, alignEnd = true)), rows)
        val pages = layoutPages(listOf(DocBlock.Title("Progress report", null), table), frame, FixedWidth)
        assertTrue(pages.size >= 3, "${pages.size} pages")
        pages.forEachIndexed { i, page ->
            val t = texts(page)
            assertEquals(i + 1, page.number)
            assertTrue("KINETISM · PROGRESS REPORT" in t, "header on page ${i + 1}")
            assertTrue("Pat Report · PT-7" in t)
            assertTrue("Page ${i + 1} of ${pages.size}" in t, "page number on page ${i + 1}")
            assertTrue("Date" in t && "Peak angle" in t, "table header repeated on page ${i + 1}")
        }
        val printedRows = pages.flatMap(::texts).filter { it.startsWith("Row ") }
        assertEquals((1..120).map { "Row $it" }, printedRows, "every row once, in order")
    }

    @Test
    fun `text wraps by words within the width and breaks words that are too long`() {
        assertEquals(listOf("one two", "three four", "five"), wrapText("one two three four five", 10f, false, 50f, FixedWidth))
        assertEquals(listOf("abcdefghij", "klm"), wrapText("abcdefghijklm", 10f, false, 50f, FixedWidth))
        assertEquals(listOf("a", "", "b"), wrapText("a\n\nb", 10f, false, 50f, FixedWidth))
        assertEquals(listOf(""), wrapText("", 10f, false, 50f, FixedWidth))
        assertEquals("short", fitText("short", 10f, false, 100f, FixedWidth))
        assertEquals("a very long…", fitText("a very long patient name indeed", 10f, false, 60f, FixedWidth))
    }

    @Test
    fun `the demo report stays inside the page and keeps headings with their content`() {
        val now = Instant.parse("2026-12-05T20:00:00Z")
        val world = DemoSeed.build(now)
        val patient = world.patients.first { it.id == DemoIds.PATIENT_A }
        for (range in ReportRange.entries) {
            val report = assembleReport(patient, world.assessments, world.measurements, world.games, world.plans, range, now, ZoneOffset.UTC, demo = true)
            val pages = layoutReport(report, FixedWidth)
            assertTrue(pages.isNotEmpty())
            for (page in pages) {
                assertTrue("DEMO · synthetic data" in texts(page), "every page of a demo report says so")
                for (op in page.ops) assertOnPage(op)
            }
            val headings = pages.flatMap { p -> p.ops.filterIsInstance<DrawOp.Text>().filter { it.size == 13f } }
            assertEquals(7, headings.size, range.name)
            assertTrue(headings.all { it.baseline <= PageSpec.BODY_BOTTOM - 60f }, "no heading is left at the bottom of a page")
            val chart = pages.flatMap { it.ops }.filterIsInstance<DrawOp.Dot>()
            assertEquals(6, chart.size, "one dot per measurement of the affected arm")
        }
    }

    private fun assertOnPage(op: DrawOp) {
        val left = PageSpec.MARGIN - 0.5f
        val right = PageSpec.WIDTH - PageSpec.MARGIN + 0.5f
        when (op) {
            is DrawOp.Text -> {
                val w = FixedWidth.width(op.text, op.size, op.bold)
                val start =
                    when (op.align) {
                        Align.START -> op.x
                        Align.CENTER -> op.x - w / 2
                        Align.END -> op.x - w
                    }
                assertTrue(start >= left && start + w <= right, "'${op.text}' spans $start..${start + w}")
                assertTrue(op.baseline >= PageSpec.MARGIN && op.baseline <= PageSpec.HEIGHT - PageSpec.MARGIN, "'${op.text}' at y ${op.baseline}")
            }

            is DrawOp.Box -> {
                assertTrue(op.left >= left && op.right <= right && op.top >= PageSpec.MARGIN && op.bottom <= PageSpec.BODY_BOTTOM, "$op")
            }

            is DrawOp.Line -> {
                assertTrue(minOf(op.x1, op.x2) >= left && maxOf(op.x1, op.x2) <= right, "$op")
                assertTrue(minOf(op.y1, op.y2) >= PageSpec.MARGIN && maxOf(op.y1, op.y2) <= PageSpec.HEIGHT - PageSpec.MARGIN, "$op")
            }

            is DrawOp.Dot -> {
                assertTrue(op.x in left..right && op.y in PageSpec.MARGIN..PageSpec.BODY_BOTTOM, "$op")
            }
        }
    }
}
