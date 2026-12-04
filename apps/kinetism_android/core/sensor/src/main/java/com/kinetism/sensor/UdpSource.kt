package com.kinetism.sensor

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import com.kinetism.domain.sensor.Udp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException

/** Wi-Fi source: `KIN1` UDP packets from the root PlatformIO firmware (one IMU, upper arm). */
internal class UdpSource(
    private val context: Context,
    private val link: SensorLink,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null

    @Volatile private var socket: DatagramSocket? = null

    fun start(port: Int) {
        stop()
        job = scope.launch(Dispatchers.IO) { listen(port) }
    }

    fun stop() {
        socket?.close()
        socket = null
        job?.cancel()
        job = null
    }

    private suspend fun listen(port: Int) {
        val receiver = WifiReceiver(link, port)
        val s =
            try {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    soTimeout = (Udp.SILENCE_NANOS / 1_000_000).toInt()
                    bind(InetSocketAddress(port))
                }
            } catch (e: SocketException) {
                link.setState(Source.WIFI, LinkState.Error(WifiReceiver.bindError(port, e.message)))
                return
            }
        socket = s
        val wifiLock = acquireWifiLock()
        try {
            link.setState(Source.WIFI, LinkState.Listening(receiver.waitingLabel))
            val buffer = ByteArray(Udp.RECV_BUFFER_BYTES)
            val packet = DatagramPacket(buffer, buffer.size)
            var errors = 0
            while (scope.isActive && !s.isClosed) {
                try {
                    packet.setData(buffer, 0, buffer.size)
                    s.receive(packet)
                    errors = 0
                    receiver.onDatagram(buffer, packet.length, packet.address?.hostAddress ?: "unknown", System.nanoTime())
                } catch (_: SocketTimeoutException) {
                    receiver.onSilence()
                } catch (e: IOException) {
                    if (s.isClosed) break
                    // One bad datagram costs one datagram; only a socket that keeps failing slows down.
                    errors++
                    if (errors < 64) yield() else delay(50)
                }
            }
        } finally {
            s.close()
            quietly { wifiLock?.release() }
        }
    }

    /** Keeps the Wi-Fi radio responsive (no power-save batching of 100 Hz packets). */
    @Suppress("DEPRECATION")
    private fun acquireWifiLock(): WifiManager.WifiLock? = runCatching {
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifi.createWifiLock(mode, "kinetism:kin1").apply {
            setReferenceCounted(false)
            acquire()
        }
    }.getOrNull()
}
