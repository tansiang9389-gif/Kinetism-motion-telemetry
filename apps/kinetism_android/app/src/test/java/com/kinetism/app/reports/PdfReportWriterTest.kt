package com.kinetism.app.reports

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.kinetism.data.demo.DemoIds
import com.kinetism.data.demo.DemoSeed
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertTrue

/**
 * Robolectric has no PdfDocument backend (it reports "document is closed" in both graphics
 * modes), so the pages are drawn with the same code onto a bitmap with real fonts instead.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfReportWriterTest {
    @Test
    fun `report pages measure and draw with the PDF fonts`() {
        val now = Instant.parse("2026-12-05T20:00:00Z")
        val world = DemoSeed.build(now)
        val patient = world.patients.first { it.id == DemoIds.PATIENT_A }
        val report = assembleReport(patient, world.assessments, world.measurements, world.games, world.plans, ReportRange.LAST_90_DAYS, now, ZoneOffset.UTC, demo = true)

        val measure = PdfReportWriter.measurer()
        assertTrue(measure.width("Kinetism", 10f, false) > 10f)
        assertTrue(measure.width("Kinetism", 20f, false) > measure.width("Kinetism", 10f, false))

        val pages = layoutReport(report, measure)
        assertTrue(pages.size >= 2, "${pages.size} pages")
        for (page in pages) {
            val bitmap = Bitmap.createBitmap(PageSpec.WIDTH, PageSpec.HEIGHT, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            PdfReportWriter.drawPage(canvas, page)
            val header = inked(bitmap, top = PageSpec.MARGIN.toInt(), bottom = PageSpec.BODY_TOP.toInt())
            val body = inked(bitmap, top = PageSpec.BODY_TOP.toInt(), bottom = PageSpec.BODY_BOTTOM.toInt())
            assertTrue(header > 200, "page ${page.number} header has ink ($header px)")
            assertTrue(body > 2_000, "page ${page.number} body has ink ($body px)")
            if (page.number == 1) {
                assertTrue(contains(bitmap, PrintColors.grade(3)), "the 3- grade swatch is drawn in the grade-3 colour")
            }
            bitmap.recycle()
        }
    }

    private fun inked(
        bitmap: Bitmap,
        top: Int,
        bottom: Int,
    ): Int {
        var count = 0
        for (y in top until bottom) {
            for (x in 0 until bitmap.width) {
                if (bitmap.getPixel(x, y) != Color.WHITE) count++
            }
        }
        return count
    }

    private fun contains(
        bitmap: Bitmap,
        color: Int,
    ): Boolean {
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                if (bitmap.getPixel(x, y) == color) return true
            }
        }
        return false
    }
}
