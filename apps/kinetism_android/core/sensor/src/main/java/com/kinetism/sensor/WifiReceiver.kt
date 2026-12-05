package com.kinetism.sensor

import com.kinetism.domain.sensor.Follow
import com.kinetism.domain.sensor.Kin1
import com.kinetism.domain.sensor.Kin1Result
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.SensorFrame
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import com.kinetism.domain.sensor.Udp

/**
 * What the Wi-Fi listener does with each datagram (desktop `sensor/udp.rs` loop body),
 * separated from the socket so it can be tested. The followed board's packets are
 * parsed, throttled to about 25 frames/s and pushed as upper-arm frames.
 */
class WifiReceiver(
    private val link: SensorLink,
    private val port: Int,
) {
    private var follow = Follow()
    private var lastForwardNanos: Long? = null

    val waitingLabel: String get() = "UDP $port"

    fun onDatagram(
        data: ByteArray,
        length: Int,
        fromIp: String,
        nowNanos: Long,
    ) {
        if (follow.expire(nowNanos)) waiting()
        if (follow.ignores(fromIp)) return
        link.atomically {
            when (val result = Kin1.parse(data.copyOf(length))) {
                is Kin1Result.Ok -> {
                    follow.heard(fromIp, nowNanos)
                    followWifi(fromIp)
                    val forward = Udp.due(lastForwardNanos, nowNanos)
                    if (forward) {
                        lastForwardNanos = nowNanos
                        push(Source.WIFI, SensorFrame(upper = result.packet.quaternion, forearm = null))
                    }
                    noteWifi(result.packet, skipped = !forward)
                    val label = "Wi-Fi sensor $fromIp"
                    val current = state()
                    if (!(current is LinkState.Streaming && current.name == label)) setState(Source.WIFI, LinkState.Streaming(label))
                }
                is Kin1Result.Err -> invalid(Source.WIFI, result.error.message)
            }
        }
    }

    /** Nothing arrived for [Udp.SILENCE_NANOS]: let go of the board and wait. */
    fun onSilence() {
        follow = Follow()
        waiting()
    }

    private fun waiting() = link.setState(Source.WIFI, LinkState.Listening(waitingLabel))

    companion object {
        fun bindError(
            port: Int,
            reason: String?,
        ): String = "Cannot listen on UDP port $port (${reason ?: "in use"}). Close any other Kinetism app or dashboard using it."
    }
}
