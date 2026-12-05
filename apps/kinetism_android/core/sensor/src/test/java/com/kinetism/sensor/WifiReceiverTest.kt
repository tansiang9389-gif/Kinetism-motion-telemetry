package com.kinetism.sensor

import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WifiReceiverTest {
    /** Captured from the live Wi-Fi sensor (same packet as the desktop's KIN1 test). */
    private val livePacket = "4b494e3101074000c2160000d3ea00000000083d0000f03a00987fbf00803cbd0000e03c0000e0bc000080bc000000000000000000000000640300000000c842"

    private fun bytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private var now = 1_000_000_000L
    private val link = SensorLink { now }
    private val receiver = WifiReceiver(link, 4210)

    private fun send(
        from: String,
        data: ByteArray = bytes(livePacket),
    ) = receiver.onDatagram(data, data.size, from, now)

    @Test
    fun theFirstBoardIsFollowedAndThrottledToAbout25FramesPerSecond() {
        link.reset(Source.WIFI, LinkState.Listening("UDP 4210"))
        repeat(100) {
            send("192.168.1.20")
            now += 10_000_000L
        }
        assertEquals(25, link.drain().size, "100 Hz in, 25 frames/s out")
        assertEquals(100, link.stats().packets, "forwarded and throttled packets are each counted once")
        assertEquals(LinkState.Streaming("Wi-Fi sensor 192.168.1.20"), link.state())
        assertEquals("192.168.1.20", link.stats().wifiSender)
        assertEquals(100, link.stats().batteryPercent)
    }

    @Test
    fun anotherBoardIsIgnoredUntilTheFollowedOneFallsSilent() {
        link.reset(Source.WIFI, LinkState.Listening("UDP 4210"))
        send("192.168.1.20")
        link.drain()
        now += 1_000_000_000L
        send("192.168.1.21")
        assertTrue(link.drain().isEmpty(), "the second board is ignored")
        now += 1_100_000_000L
        send("192.168.1.21")
        assertEquals(1, link.drain().size, "after 2 s of silence the second board takes over")
        assertEquals(LinkState.Streaming("Wi-Fi sensor 192.168.1.21"), link.state())
    }

    @Test
    fun badPacketsAreCountedAndSilenceGoesBackToListening() {
        link.reset(Source.WIFI, LinkState.Listening("UDP 4210"))
        send("192.168.1.20", bytes(livePacket).copyOf(63))
        assertEquals(1, link.stats().invalidPackets)
        assertEquals("expected 64 bytes, got 63", link.stats().lastInvalid)
        send("192.168.1.20")
        receiver.onSilence()
        assertEquals(LinkState.Listening("UDP 4210"), link.state())
    }
}
