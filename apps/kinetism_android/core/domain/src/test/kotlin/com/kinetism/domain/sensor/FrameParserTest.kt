package com.kinetism.domain.sensor

import com.kinetism.domain.math.Quat
import com.kinetism.domain.math.Vec3
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Port of the `sensor/frame.rs` unit tests. */
class FrameParserTest {
    private fun ok(text: String): SensorFrame = (FrameParser.parse(text) as FrameResult.Ok).frame

    private fun err(bytes: ByteArray): FrameError = (FrameParser.parse(bytes) as FrameResult.Err).error

    private fun err(text: String): FrameError = err(text.toByteArray())

    @Test
    fun parsesUpperThenForearmInXyzwOrder() {
        val frame = ok("0.000,0.000,0.707,0.707,1.0,0,0,0")
        val upper = frame.upper!!
        val half = 1.0 / sqrt(2.0)
        assertTrue(abs(upper.w - half) < 1e-3 && abs(upper.z - half) < 1e-3)
        val fore = frame.forearm!!
        assertTrue(abs(fore.x - 1.0) < 1e-9 && abs(fore.w) < 1e-9)
    }

    @Test
    fun missingForearmIsNotAnError() {
        val frame = ok("0,0,0,1,0.000,0.000,0.000,0.000\u0000")
        assertNotNull(frame.upper)
        assertNull(frame.forearm)
    }

    @Test
    fun rejectsMalformedPackets() {
        assertEquals(FrameError.WrongFieldCount(3), err("1,2,3"))
        assertEquals(FrameError.NotANumber(7), err("0,0,0,1,0,0,0,x"))
        assertEquals(FrameError.NoOrientation, err("0,0,0,0,0,0,0,0"))
        assertEquals(FrameError.NotANumber(3), err("0,0,0,inf,0,0,0,1"))
        assertEquals(FrameError.NotUtf8, err(byteArrayOf(0xff.toByte(), 0xfe.toByte())))
    }

    @Test
    fun javaOnlyNumberFormsAreRejectedLikeRust() {
        assertEquals(FrameError.NotANumber(0), err("1d,0,0,1,0,0,0,1"))
        assertEquals(FrameError.NotANumber(0), err("0x1,0,0,1,0,0,0,1"))
        assertEquals(FrameError.NotANumber(0), err(",0,0,1,0,0,0,1"))
    }

    @Test
    fun invalidPacketReasonsReadAsPlainSentences() {
        assertEquals("packet is not UTF-8 text", err(byteArrayOf(0xff.toByte(), 0xfe.toByte())).message)
        assertEquals("expected 8 values, got 3", err("1,2,3").message)
        assertEquals("value 8 is not a finite number", err("0,0,0,1,0,0,0,x").message)
        assertEquals("value 1 is not a finite number", err("nan,0,0,1,0,0,0,1").message)
        assertEquals("neither sensor reported an orientation", err("0,0,0,0,0,0,0,0").message)
    }

    @Test
    fun roundTripsSimulatorEncoding() {
        val q = Quat.fromAxisAngle(Vec3(0.2, 0.5, 0.8), 1.1)
        val u = ok(FrameParser.encode(q, null)).upper!!
        assertTrue(abs(u.w - q.w) < 2e-3 && abs(u.y - q.y) < 2e-3)
    }
}
