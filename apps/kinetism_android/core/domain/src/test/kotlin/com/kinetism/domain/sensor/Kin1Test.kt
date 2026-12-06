package com.kinetism.domain.sensor

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Captured from the live Wi-Fi sensor (firmware in `firmware/kin1-wifi/src/main.cpp`). */
private const val LIVE_PACKET =
    "4b494e3101074000c2160000d3ea00000000083d0000f03a00987fbf00803cbd0000e03c0000e0bc000080bc000000000000000000000000640300000000c842"

/** Port of the `sensor/kin1.rs` unit tests. */
class Kin1Test {
    private fun live(): ByteArray = LIVE_PACKET.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun ok(bytes: ByteArray): Kin1Packet = assertIs<Kin1Result.Ok>(Kin1.parse(bytes)).packet

    private fun err(bytes: ByteArray): Kin1Error = assertIs<Kin1Result.Err>(Kin1.parse(bytes)).error

    /** A copy of the packet with [bytes] written at [offset]. */
    private fun ByteArray.with(
        offset: Int,
        bytes: ByteArray,
    ): ByteArray = copyOf().also { bytes.copyInto(it, offset) }

    private fun f32le(v: Float): ByteArray = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(v).array()

    private fun ascii(s: String): ByteArray = s.toByteArray(Charsets.US_ASCII)

    @Test
    fun decodesARealFirmwarePacket() {
        val p = ok(live())
        assertEquals(7, p.flags)
        assertEquals(5826L, p.sequence)
        assertEquals(60115L, p.timestampMs)
        assertEquals(100, p.batteryPercent)
        assertEquals(3, p.accuracy)
        assertEquals(100.0f, p.sampleRateHz)
        assertTrue(abs(p.quaternion.w - 0.0332) < 1e-3)
        assertTrue(abs(p.quaternion.y + 0.9984) < 1e-3)
        assertTrue(abs(p.quaternion.norm() - 1.0) < 1e-9)
    }

    @Test
    fun rejectsInvalidPackets() {
        val good = live()
        assertEquals(Kin1Error.WrongSize(63), err(good.copyOf(63)))
        assertIs<Kin1Error.BadMagic>(err(good.with(0, ascii("KIN2"))))
        assertEquals(Kin1Error.BadVersion(2), err(good.with(4, byteArrayOf(2))))
        assertEquals(Kin1Error.BadDeclaredSize(60), err(good.with(6, byteArrayOf(60, 0))))
        assertEquals(Kin1Error.ReservedNotZero, err(good.with(58, byteArrayOf(1, 0))))
        assertEquals(Kin1Error.NonFinite, err(good.with(16, f32le(Float.NaN))))
        assertEquals(Kin1Error.BadBattery(101), err(good.with(56, byteArrayOf(101))))
        assertEquals(Kin1Error.SensorNotOk, err(good.with(5, byteArrayOf(6))))
        assertEquals(Kin1Error.BadQuaternion, err(good.with(16, f32le(2.0f))))
    }

    @Test
    fun rejectedPacketReasonsNameTheBadFieldAndValue() {
        // Each reason is kept as `LinkStats.lastInvalid` for diagnosing a bad link.
        val good = live()

        fun reason(
            offset: Int,
            bytes: ByteArray,
        ): String = err(good.with(offset, bytes)).message

        assertEquals("expected 64 bytes, got 63", err(good.copyOf(63)).message)
        assertEquals("invalid magic 0x324e494b", reason(0, ascii("KIN2")))
        assertEquals(
            "invalid magic 0x000000ab",
            reason(0, byteArrayOf(0xab.toByte(), 0, 0, 0)),
            "the magic is shown as zero-padded hex",
        )
        assertEquals("unsupported protocol version 2", reason(4, byteArrayOf(2)))
        assertEquals("declared packet size 60 is invalid", reason(6, byteArrayOf(60, 0)))
        assertEquals("reserved field must be zero", reason(58, byteArrayOf(1, 0)))
        assertEquals(
            "packet contains a non-finite value",
            reason(60, f32le(Float.POSITIVE_INFINITY)),
            "a broken sample rate is rejected like a broken quaternion",
        )
        assertEquals("invalid battery percentage 101", reason(56, byteArrayOf(101)))
        assertEquals("sensor reports its IMU is not ready", reason(5, byteArrayOf(6)))
        assertEquals("quaternion is not unit length", reason(16, f32le(2.0f)))
    }

    @Test
    fun unsignedFieldsAreNotSignExtended() {
        val good = live()
        val ff = byteArrayOf(-1, -1, -1, -1)
        assertEquals(4_294_967_295L, ok(good.with(8, ff)).sequence)
        assertEquals(4_294_967_295L, ok(good.with(12, ff)).timestampMs)
        assertEquals(Kin1Error.BadBattery(255), err(good.with(56, byteArrayOf(-1))))
        assertEquals("invalid magic 0xffffffff", err(good.with(0, ff)).message)
        assertEquals(Kin1Error.BadDeclaredSize(65_535), err(good.with(6, byteArrayOf(-1, -1))))
    }
}
