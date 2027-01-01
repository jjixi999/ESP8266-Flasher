package io.github.jjixi999.esp8266flasher.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import io.github.jjixi999.esp8266flasher.core.FlashException
import io.github.jjixi999.esp8266flasher.core.Link
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** CONNECTED means a supported serial adapter with permission; it does not prove an ESP8266 is attached. */
enum class UsbState(val label: String) {
    DISCONNECTED("Disconnected"), SCANNING("Scanning"), PERMISSION_REQUIRED("Permission required"),
    DETECTED("Device detected"), CONNECTED("Adapter connected"), FAILED("Connection failed")
}

data class UsbInfo(
    val state: UsbState = UsbState.DISCONNECTED,
    val name: String? = null,
    val product: String? = null,
    val manufacturer: String? = null,
    val vendorId: Int? = null,
    val productId: Int? = null,
    val deviceId: Int? = null,
    val permission: Boolean = false,
    val driver: String? = null,
    val message: String? = null,
)

class SerialLink(private val port: UsbSerialPort) : Link, AutoCloseable {
    override fun write(data: ByteArray) = port.write(data, 3000)
    override fun read(buffer: ByteArray, timeoutMs: Int): Int = port.read(buffer, timeoutMs.coerceAtLeast(1))
    override fun setDtr(value: Boolean) { port.dtr = value }
    override fun setRts(value: Boolean) { port.rts = value }
    override fun setBaud(baud: Int) = port.setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
    override fun purge() {
        val junk = ByteArray(1024)
        var n = 0
        while (n++ < 20 && port.read(junk, 10) > 0) Unit
    }
    override fun close() { runCatching { port.close() } }
}

class UsbRepo(
    private val context: Context,
    private val onLog: (String) -> Unit,
    private val onLost: () -> Unit,
) {
    private val manager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val action = context.packageName + ".USB_PERMISSION"
    private val _info = MutableStateFlow(UsbInfo())
    val info: StateFlow<UsbInfo> = _info

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> { onLog("USB device attached"); refresh() }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    @Suppress("DEPRECATION")
                    val gone = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                    val active = _info.value.driver != null && gone?.deviceId == _info.value.deviceId
                    onLog("USB device removed")
                    refresh()
                    if (active) onLost()
                }
                action -> {
                    refresh()
                    if (!intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && _info.value.name != null) {
                        _info.value = _info.value.copy(state = UsbState.FAILED, message = "USB permission was denied")
                        onLog("USB permission denied")
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(action)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        refresh()
    }

    private fun candidate(): UsbDevice? {
        val devices = manager.deviceList.values
        return devices.firstOrNull { UsbSerialProber.getDefaultProber().probeDevice(it) != null } ?: devices.firstOrNull()
    }

    fun refresh() {
        _info.value = UsbInfo(UsbState.SCANNING)
        val d = candidate()
        if (d == null) { _info.value = UsbInfo(); return }
        val driver = UsbSerialProber.getDefaultProber().probeDevice(d)
        val granted = manager.hasPermission(d)
        val state = when {
            driver == null -> UsbState.DETECTED
            !granted -> UsbState.PERMISSION_REQUIRED
            else -> UsbState.CONNECTED
        }
        _info.value = UsbInfo(
            state, d.deviceName,
            runCatching { d.productName }.getOrNull(), runCatching { d.manufacturerName }.getOrNull(),
            d.vendorId, d.productId, d.deviceId, granted,
            driver?.javaClass?.simpleName?.removeSuffix("SerialDriver"),
            if (driver == null) "Unsupported device: no USB serial driver (supported: CP210x, CH34x, FTDI, PL2303, CDC)" else null,
        )
    }

    fun requestPermission() {
        val d = candidate() ?: return refresh()
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val pi = PendingIntent.getBroadcast(context, 0, Intent(action).setPackage(context.packageName), flags)
        manager.requestPermission(d, pi)
    }

    fun open(): SerialLink {
        val d = candidate() ?: throw FlashException("No USB device connected")
        val driver = UsbSerialProber.getDefaultProber().probeDevice(d) ?: throw FlashException("Unsupported USB device")
        if (!manager.hasPermission(d)) throw FlashException("USB permission has not been granted")
        val connection = manager.openDevice(d) ?: throw FlashException("Android could not open the USB device")
        val port = driver.ports.first()
        try {
            port.open(connection)
            return SerialLink(port).also { it.setBaud(115200) }
        } catch (e: Exception) {
            runCatching { port.close() }
            connection.close()
            throw FlashException("Could not open serial port: ${e.message}")
        }
    }

    fun close() { runCatching { context.unregisterReceiver(receiver) } }
}
