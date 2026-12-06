package com.kinetism.domain.sensor

import com.kinetism.domain.math.Quat
import java.nio.ByteBuffer
import java.nio.ByteOrder

/*
 * `KIN1` Wi-Fi telemetry packets from `firmware/kin1-wifi` (desktop `sensor/kin1.rs`;
 * layout in `firmware/kin1-wifi/include/telemetry_protocol.h`, 64 bytes, little-endian).
 */

data class Kin1Packet(
    val flags: Int,
    /** `u32` on the wire. */
    val sequence: Long,
    /** `u32` on the wire. */
    val timestampMs: Long,
    /** Game rotation vector (gravity-referenced tilt, arbitrary heading), normalised. */
    val quaternion: Quat,
    val batteryPercent: Int,
    val accuracy: Int,
    val sampleRateHz: Float,
)

/** Why a packet was rejected; [message] matches the desktop `Display` text. */
sealed class Kin1Error(
    val message: String,
) {
    data class WrongSize(
        val size: Int,
    ) : Kin1Error("expected ${Kin1.SIZE} bytes, got $size")

    /** [magic] is the `u32` read from the packet. */
    data class BadMagic(
        val magic: Long,
    ) : Kin1Error("invalid magic 0x${magic.toString(16).padStart(8, '0')}")

    data class BadVersion(
        val version: Int,
    ) : Kin1Error("unsupported protocol version $version")

    data class BadDeclaredSize(
        val size: Int,
    ) : Kin1Error("declared packet size $size is invalid")

    data object ReservedNotZero : Kin1Error("reserved field must be zero")

    data object NonFinite : Kin1Error("packet contains a non-finite value")

    data class BadBattery(
        val percent: Int,
    ) : Kin1Error("invalid battery percentage $percent")

    data object SensorNotOk : Kin1Error("sensor reports its IMU is not ready")

    data object BadQuaternion : Kin1Error("quaternion is not unit length")

    override fun toString(): String = message
}

sealed class Kin1Result {
    data class Ok(
        val packet: Kin1Packet,
    ) : Kin1Result()

    data class Err(
        val error: Kin1Error,
    ) : Kin1Result()
}

object Kin1 {
    const val MAGIC: Long = 0x314E_494BL
    const val VERSION: Int = 1
    const val SIZE: Int = 64
    const val FLAG_SENSOR_OK: Int = 1

    /** The desktop's validation (`sensor/kin1.rs`), with the firmware's sensor-OK flag. */
    fun parse(bytes: ByteArray): Kin1Result {
        if (bytes.size != SIZE) return Kin1Result.Err(Kin1Error.WrongSize(bytes.size))
        val d = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = d.getInt(0).toLong() and 0xFFFF_FFFFL
        if (magic != MAGIC) return Kin1Result.Err(Kin1Error.BadMagic(magic))
        val version = bytes[4].toInt() and 0xFF
        if (version != VERSION) return Kin1Result.Err(Kin1Error.BadVersion(version))
        val declared = d.getShort(6).toInt() and 0xFFFF
        if (declared != SIZE) return Kin1Result.Err(Kin1Error.BadDeclaredSize(declared))
        if (d.getShort(58).toInt() != 0) return Kin1Result.Err(Kin1Error.ReservedNotZero)
        val values = FloatArray(10) { d.getFloat(16 + 4 * it) }
        val sampleRateHz = d.getFloat(60)
        if (!values.all { it.isFinite() } || !sampleRateHz.isFinite()) return Kin1Result.Err(Kin1Error.NonFinite)
        val batteryPercent = bytes[56].toInt() and 0xFF
        if (batteryPercent > 100) return Kin1Result.Err(Kin1Error.BadBattery(batteryPercent))
        val flags = bytes[5].toInt() and 0xFF
        if ((flags and FLAG_SENSOR_OK) == 0) return Kin1Result.Err(Kin1Error.SensorNotOk)
        val raw = Quat(values[0].toDouble(), values[1].toDouble(), values[2].toDouble(), values[3].toDouble())
        if (raw.norm() !in 0.8..1.2) return Kin1Result.Err(Kin1Error.BadQuaternion)
        val quaternion = raw.normalized() ?: return Kin1Result.Err(Kin1Error.BadQuaternion)
        return Kin1Result.Ok(
            Kin1Packet(
                flags = flags,
                sequence = d.getInt(8).toLong() and 0xFFFF_FFFFL,
                timestampMs = d.getInt(12).toLong() and 0xFFFF_FFFFL,
                quaternion = quaternion,
                batteryPercent = batteryPercent,
                accuracy = bytes[57].toInt() and 0xFF,
                sampleRateHz = sampleRateHz,
            ),
        )
    }
}
