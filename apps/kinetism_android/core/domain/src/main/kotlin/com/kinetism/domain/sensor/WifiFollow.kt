package com.kinetism.domain.sensor

/*
 * Pure rules of the desktop Wi-Fi listener (`sensor/udp.rs`): `KIN1` UDP packets from a
 * single IMU, used as the upper-arm sensor. Sockets live in the platform layer.
 */

object Udp {
    const val DEFAULT_PORT: Int = 4210

    /** A followed board silent this long is let go (also the receive timeout). */
    const val SILENCE_NANOS: Long = 2_000_000_000L

    /**
     * The firmware sends 100 Hz; forwarding ~25 Hz keeps calibration timing and hand
     * smoothing the same as the 20 Hz Bluetooth stream.
     */
    const val FORWARD_INTERVAL_NANOS: Long = 40_000_000L

    /**
     * `KIN1` packets are 64 bytes. A datagram larger than the buffer fails the receive on
     * Windows, so leave room for anything else sent to the port.
     */
    const val RECV_BUFFER_BYTES: Int = 2048

    /** True when a frame should be forwarded at [nowNanos] (the last one was at [lastNanos]). */
    fun due(
        lastNanos: Long?,
        nowNanos: Long,
    ): Boolean = lastNanos == null || nowNanos - lastNanos >= FORWARD_INTERVAL_NANOS
}

/**
 * The board the listener follows: the first that sends a valid packet, until it has been
 * silent for [Udp.SILENCE_NANOS]. Packets from other boards neither reach the tracker nor
 * keep a silent board followed. Boards are identified by their IP address text.
 */
class Follow {
    private var sensor: String? = null
    private var lastNanos: Long = 0L

    /** True while another board is followed. */
    fun ignores(from: String): Boolean = sensor.let { it != null && it != from }

    /** A valid packet arrived from [from] (not ignored): follow it. */
    fun heard(
        from: String,
        nowNanos: Long,
    ) {
        sensor = from
        lastNanos = nowNanos
    }

    /** Lets go of a board that has been silent too long; true if it did. */
    fun expire(nowNanos: Long): Boolean {
        val silent = sensor != null && nowNanos - lastNanos >= Udp.SILENCE_NANOS
        if (silent) sensor = null
        return silent
    }
}
