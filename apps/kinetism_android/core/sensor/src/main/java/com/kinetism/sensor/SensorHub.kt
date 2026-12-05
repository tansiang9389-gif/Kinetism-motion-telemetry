package com.kinetism.sensor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.kinetism.domain.math.Quat
import com.kinetism.domain.sensor.FrameParser
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.LinkStats
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import com.kinetism.domain.sensor.TimedFrame
import com.kinetism.domain.sensor.Udp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface

/** What the UI shows about the sensor link. */
data class SensorSnapshot(
    val source: Source = Source.NONE,
    val state: LinkState = LinkState.Idle,
    val stats: LinkStats = LinkStats(),
)

/**
 * The phone's sensor connection (desktop `SensorHub`): one active source at a time —
 * the `Physio_A` Bluetooth pair, a Wi-Fi `KIN1` board, or the simulator. Frames from
 * every source go through the same [SensorLink] queue and parsers.
 */
class SensorHub(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    val link = SensorLink()
    private val ble = BleSource(context, link, scope)
    private val udp = UdpSource(context, link, scope)
    private val state = MutableStateFlow(SensorSnapshot())
    val snapshot: StateFlow<SensorSnapshot> = state.asStateFlow()
    private var ticker: Job? = null

    private fun stopAll(
        next: Source,
        nextState: LinkState,
    ) {
        ble.stop()
        udp.stop()
        link.reset(next, nextState)
        publish()
    }

    fun connectBluetooth() {
        stopAll(Source.BLUETOOTH, LinkState.Scanning)
        ble.start()
        SensorService.start(context)
        tick()
    }

    fun connectWifi(port: Int = Udp.DEFAULT_PORT) {
        stopAll(Source.WIFI, LinkState.Listening("UDP $port"))
        udp.start(port)
        SensorService.start(context)
        tick()
    }

    fun startSimulator() {
        stopAll(Source.SIMULATOR, LinkState.Simulated)
        SensorService.stop(context)
        tick()
    }

    fun disconnect() {
        stopAll(Source.NONE, LinkState.Idle)
        SensorService.stop(context)
        ticker?.cancel()
        ticker = null
    }

    /** Frames received since the previous call (the tracker's input). */
    fun drain(): List<TimedFrame> = link.drain()

    /** A simulated reading, through the same text parser as Bluetooth data. */
    fun pushSimulated(
        upper: Quat,
        forearm: Quat?,
    ) = link.pushSimulated(FrameParser.encode(upper, forearm))

    fun publish() {
        state.value = SensorSnapshot(link.source(), link.state(), link.stats())
    }

    private fun tick() {
        if (ticker?.isActive == true) return
        ticker =
            scope.launch {
                while (isActive) {
                    publish()
                    delay(250)
                }
            }
    }

    /** This phone's IPv4 addresses: the firmware's `UDP_HOST` must be one of them. */
    fun localIpv4(): List<String> = runCatching {
        NetworkInterface
            .getNetworkInterfaces()
            .toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())
}

object SensorPermissions {
    /** Runtime permissions needed to scan for and connect to the Bluetooth sensor. */
    fun bluetooth(): Array<String> = if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    fun hasBluetooth(context: Context): Boolean = bluetooth().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
}
