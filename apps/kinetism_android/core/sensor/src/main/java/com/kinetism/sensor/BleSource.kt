package com.kinetism.sensor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import com.kinetism.domain.sensor.FrameParser
import com.kinetism.domain.sensor.FrameResult
import com.kinetism.domain.sensor.LinkState
import com.kinetism.domain.sensor.SensorLink
import com.kinetism.domain.sensor.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import no.nordicsemi.android.ble.BleManager
import no.nordicsemi.android.ble.ktx.suspend
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** GATT client for the `Physio_A` master (Nordic BLE library handles the operation queue). */
internal class PhysioBleManager(
    context: Context,
) : BleManager(context) {
    var onData: ((ByteArray) -> Unit)? = null
    private var telemetry: BluetoothGattCharacteristic? = null

    override fun isRequiredServiceSupported(gatt: BluetoothGatt): Boolean {
        val characteristic = gatt.getService(BleSource.SERVICE_UUID)?.getCharacteristic(BleSource.TELEMETRY_UUID) ?: return false
        if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY == 0) return false
        telemetry = characteristic
        return true
    }

    override fun initialize() {
        // The CSV payload is ~55 bytes; the default 23-byte ATT MTU would truncate it.
        // The connection interval is left to the firmware's 30-50 ms preference: a tight
        // interval starves the master's ESP-NOW reception of the forearm sensor.
        requestMtu(247).enqueue()
        setNotificationCallback(telemetry).with { _, data -> data.value?.let { onData?.invoke(it) } }
        enableNotifications(telemetry).enqueue()
    }

    override fun onServicesInvalidated() {
        telemetry = null
    }
}

/**
 * Bluetooth source (desktop `sensor/ble.rs`): scan for `Physio_A`, connect, stream
 * notifications into the [SensorLink], report silence and reconnect a few times.
 */
internal class BleSource(
    private val context: Context,
    private val link: SensorLink,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::nanoTime,
) {
    private var job: Job? = null

    @Volatile private var manager: PhysioBleManager? = null

    @Volatile private var lastDataNanos = 0L

    private sealed interface SessionEnd {
        data class Dropped(
            val reason: String,
        ) : SessionEnd

        data class Failed(
            val message: String,
        ) : SessionEnd
    }

    fun start() {
        stop()
        job = scope.launch { run() }
    }

    fun stop() {
        job?.cancel()
        job = null
        manager?.let { m ->
            m.onData = null
            quietly { m.disconnect().enqueue() }
            quietly { m.close() }
        }
        manager = null
    }

    private fun set(state: LinkState) = link.setState(Source.BLUETOOTH, state)

    private suspend fun run() {
        var attempts = 0
        while (scope.isActive) {
            val started = clock()
            val end =
                try {
                    session()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecurityException) {
                    SessionEnd.Failed("Bluetooth permission is needed to connect the sensor.")
                } catch (e: Exception) {
                    SessionEnd.Failed(e.message ?: "Bluetooth error")
                }
            if (clock() - started > 10_000_000_000L) attempts = 0
            when (end) {
                is SessionEnd.Dropped ->
                    if (attempts < MAX_RECONNECTS) {
                        attempts++
                        set(LinkState.Reconnecting("${end.reason} - retry $attempts/$MAX_RECONNECTS"))
                        releaseManager()
                        delay(1500)
                    } else {
                        set(LinkState.Error(end.reason))
                        releaseManager()
                        return
                    }
                is SessionEnd.Failed -> {
                    set(LinkState.Error(end.message))
                    releaseManager()
                    return
                }
            }
        }
    }

    private fun releaseManager() {
        manager?.let { quietly { it.close() } }
        manager = null
    }

    @SuppressLint("MissingPermission")
    private suspend fun session(): SessionEnd {
        if (!SensorPermissions.hasBluetooth(context)) return SessionEnd.Failed("Allow Kinetism to find nearby devices, then connect again.")
        val bluetooth = context.getSystemService(BluetoothManager::class.java) ?: return SessionEnd.Failed("This phone has no Bluetooth.")
        val adapter = bluetooth.adapter ?: return SessionEnd.Failed("This phone has no Bluetooth.")
        if (!adapter.isEnabled) return SessionEnd.Failed("Bluetooth is off. Turn it on and connect again.")
        set(LinkState.Scanning)
        val device =
            alreadyConnected(bluetooth)
                ?: scan(adapter)
                ?: return SessionEnd.Failed("$DEVICE_NAME not found. Switch the sensor on and close any other app connected to it (a connected sensor stops advertising).")
        val name = device.name?.takeIf { it.isNotBlank() } ?: DEVICE_NAME
        set(LinkState.Connecting(name))
        val m = PhysioBleManager(context)
        manager = m
        lastDataNanos = clock()
        m.onData = { bytes -> onNotification(bytes, name) }
        try {
            m
                .connect(device)
                .useAutoConnect(false)
                .retry(2, 300)
                .timeout(CONNECT_TIMEOUT_MS)
                .suspend()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return SessionEnd.Dropped("Could not connect to $name")
        }
        set(LinkState.Streaming(name))
        var silent = false
        while (scope.isActive) {
            delay(500)
            if (!m.isConnected) return SessionEnd.Dropped("Sensor disconnected")
            val quiet = clock() - lastDataNanos > SILENCE_NANOS
            if (quiet && !silent) {
                silent = true
                set(LinkState.NoData(name))
            } else if (!quiet && silent) {
                silent = false
            }
        }
        return SessionEnd.Dropped("Stopped")
    }

    private fun onNotification(
        bytes: ByteArray,
        name: String,
    ) {
        val resumed = clock() - lastDataNanos > SILENCE_NANOS
        lastDataNanos = clock()
        link.atomically {
            when (val result = FrameParser.parse(bytes)) {
                is FrameResult.Ok -> push(Source.BLUETOOTH, result.frame)
                is FrameResult.Err -> invalid(Source.BLUETOOTH, result.error.message)
            }
            if (resumed || state() !is LinkState.Streaming) setState(Source.BLUETOOTH, LinkState.Streaming(name))
        }
    }

    /** A sensor already connected to this phone (e.g. by a previous session) does not advertise. */
    @SuppressLint("MissingPermission")
    private fun alreadyConnected(bluetooth: BluetoothManager): BluetoothDevice? = runCatching {
        bluetooth.getConnectedDevices(BluetoothProfile.GATT).firstOrNull { it.name?.startsWith(DEVICE_NAME) == true }
    }.getOrNull()

    @SuppressLint("MissingPermission")
    private suspend fun scan(adapter: BluetoothAdapter): BluetoothDevice? = withTimeoutOrNull(SCAN_TIMEOUT_MS) {
        suspendCancellableCoroutine { cont ->
            val scanner = adapter.bluetoothLeScanner
            if (scanner == null) {
                cont.resumeWithException(IllegalStateException("Bluetooth is off. Turn it on and connect again."))
                return@suspendCancellableCoroutine
            }
            val target = ParcelUuid(SERVICE_UUID)
            val callback =
                object : ScanCallback() {
                    override fun onScanResult(
                        callbackType: Int,
                        result: ScanResult,
                    ) {
                        val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull()
                        val matches = name?.startsWith(DEVICE_NAME) == true || result.scanRecord?.serviceUuids?.contains(target) == true
                        if (matches && cont.isActive) {
                            quietly { scanner.stopScan(this) }
                            cont.resume(result.device)
                        }
                    }

                    override fun onScanFailed(errorCode: Int) {
                        if (cont.isActive) cont.resumeWithException(IllegalStateException("Bluetooth scan failed (code $errorCode). Try again."))
                    }
                }
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            scanner.startScan(null, settings, callback)
            cont.invokeOnCancellation { quietly { scanner.stopScan(callback) } }
        }
    }

    companion object {
        const val DEVICE_NAME = "Physio_A"
        val SERVICE_UUID: UUID = UUID.fromString("4fafc201-1fb5-459e-8fcc-c5c9c331914b")
        val TELEMETRY_UUID: UUID = UUID.fromString("beb5483e-36e1-4688-b7f5-ea07361b26a8")
        const val SCAN_TIMEOUT_MS = 12_000L
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val SILENCE_NANOS = 3_000_000_000L
        const val MAX_RECONNECTS = 5
    }
}
