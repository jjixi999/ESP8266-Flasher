package io.github.jjixi999.esp8266flasher

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.jjixi999.esp8266flasher.core.*
import io.github.jjixi999.esp8266flasher.data.Settings
import io.github.jjixi999.esp8266flasher.data.SettingsStore
import io.github.jjixi999.esp8266flasher.usb.UsbRepo
import io.github.jjixi999.esp8266flasher.usb.UsbState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Mode(val label: String) { NORMAL("Normal Flash"), ERASE("Erase Only"), VERIFY("Write + Verify") }
enum class Level { INFO, WARN, ERROR, OK }
data class LogLine(val time: Long, val level: Level, val text: String) {
    fun format(stamp: Boolean) = (if (stamp) SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(time)) + " " else "") + text
}
enum class Outcome { NONE, RUNNING, SUCCESS, FAILED, CANCELLED }
enum class Op { FLASH, FLASH_VERIFY, ERASE, BACKUP }
data class Progress(
    val outcome: Outcome = Outcome.NONE, val operation: String = "Idle", val kind: Op? = null,
    val done: Long = 0, val total: Long = 0, val started: Long = 0, val elapsed: Long = 0,
) {
    val fraction get() = if (total > 0) done.toFloat() / total else 0f
}
data class DeviceDetails(val mac: String, val flashSize: Int?)
data class Backup(val bytes: ByteArray, val md5: String, val sha256: String, val time: Long)
data class Sample(val time: Long, val values: Map<String, Double>)

data class UiState(
    val firmware: FirmwarePackage? = null,
    val firmwareError: String? = null,
    val mode: Mode = Mode.NORMAL,
    val progress: Progress = Progress(),
    val busy: Boolean = false,
    /** Short energy build-up between confirmation and the real start. */
    val arming: Boolean = false,
    val loading: Boolean = false,
    val fileSize: Int = 0,
    val detecting: Boolean = false,
    val detectError: String? = null,
    val lost: Boolean = false,
    val device: DeviceDetails? = null,
    val backup: Backup? = null,
    val monitoring: Boolean = false,
    val config: Map<String, String> = emptyMap(),
    val profiles: Map<String, Map<String, String>> = emptyMap(),
) {
    val locked get() = busy || arming || detecting
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)
    private val _ui = MutableStateFlow(UiState(profiles = store.loadProfiles()))
    val ui: StateFlow<UiState> = _ui
    private val _logs = MutableStateFlow(listOf<LogLine>())
    val logs: StateFlow<List<LogLine>> = _logs
    private val _samples = MutableStateFlow(listOf<Sample>())
    val samples: StateFlow<List<Sample>> = _samples
    private val _settings = MutableStateFlow(store.load())
    val settings: StateFlow<Settings> = _settings

    val usb = UsbRepo(app, { log(it) }) { onAdapterLost() }

    @Volatile private var cancel = false
    @Volatile private var lostLink = false
    private var armJob: Job? = null
    private var probedId: Int? = null
    private var job: Job? = null
    private var monitorJob: Job? = null
    private val outgoing = java.util.concurrent.ConcurrentLinkedQueue<String>()

    init {
        log("Ready. Connect an ESP8266 board with a USB OTG cable.")
        viewModelScope.launch {
            usb.info.collect { info ->
                if (info.state == UsbState.DISCONNECTED) probedId = null
                if (info.state == UsbState.CONNECTED && info.deviceId != probedId && _settings.value.autoDetect) detect()
            }
        }
    }

    private fun onAdapterLost() {
        lostLink = true
        cancel = true
        armJob?.cancel()
        probedId = null
        if (_ui.value.monitoring) stopMonitor()
        _ui.update { it.copy(lost = true, arming = false, device = null, detectError = null) }
        log("Connection lost: USB adapter removed", Level.ERROR)
        viewModelScope.launch { delay(5000); _ui.update { it.copy(lost = false) } }
    }

    /** Asks the chip to identify itself. This reboots the board, so it never runs alongside anything else. */
    fun detect() {
        val info = usb.info.value
        if (info.state != UsbState.CONNECTED || _ui.value.locked || _ui.value.monitoring) return
        probedId = info.deviceId
        cancel = false
        lostLink = false
        _ui.update { it.copy(detecting = true, device = null, detectError = null, lost = false) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                usb.open().use { link ->
                    val loader = EspLoader(link, { log(it) }, { cancel })
                    // restart the board afterwards even when detection fails, so it is not left in the bootloader
                    val mac = try {
                        loader.connect(_settings.value.autoReset, attempts = 3)
                        loader.readMac()
                    } finally {
                        runCatching { loader.hardReset() }
                    }
                    _ui.update { it.copy(device = DeviceDetails(mac, null)) }
                    log("ESP8266 detected, MAC $mac", Level.OK)
                }
            } catch (e: Exception) {
                if (!lostLink) {
                    _ui.update { it.copy(detectError = "No ESP8266 answered") }
                    log("Detection failed: ${e.message}", Level.WARN)
                }
            } finally {
                _ui.update { it.copy(detecting = false) }
            }
        }
    }

    fun tick() {
        if (!_settings.value.sound) return
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 50)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 60)
            viewModelScope.launch { delay(200); tone.release() }
        }
    }

    fun arm() {
        val s = _ui.value
        if (blocker(s, usb.info.value.state == UsbState.CONNECTED) != null) return
        tick()
        _ui.update { it.copy(arming = true, progress = Progress()) }
        armJob = viewModelScope.launch {
            delay(if (_settings.value.reducedMotion) 0L else 1000L)
            _ui.update { it.copy(arming = false) }
            start()
        }
    }

    fun log(text: String, level: Level = Level.INFO) =
        _logs.update { (it + LogLine(System.currentTimeMillis(), level, text)).takeLast(_settings.value.maxLogLines) }

    fun clearLogs() { _logs.value = emptyList() }
    fun logText() = _logs.value.joinToString("\n") { "[${it.level}] ${it.format(true)}" }
    fun update(s: Settings) { _settings.value = s; store.save(s) }
    fun setMode(m: Mode) = _ui.update { it.copy(mode = m) }

    fun loadFirmware(uri: Uri) = viewModelScope.launch {
        if (_ui.value.busy || _ui.value.arming) return@launch
        _ui.update { it.copy(loading = true, progress = Progress()) }
        var size = 0
        try {
            val pkg = withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } ?: uri.lastPathSegment ?: "firmware"
                val out = ByteArrayOutputStream()
                resolver.openInputStream(uri)?.use { input ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        require(out.size() <= FirmwareReader.MAX_FILE) { "File is larger than 16 MB" }
                    }
                } ?: throw IllegalArgumentException("Could not open the file")
                size = out.size()
                FirmwareReader.read(name, out.toByteArray())
            }
            _ui.update { it.copy(firmware = pkg, firmwareError = null, fileSize = size, loading = false) }
            log("Loaded ${pkg.name} (${pkg.source}, ${pkg.parts.size} file(s))")
            pkg.warnings.forEach { log(it, Level.WARN) }
        } catch (e: Exception) {
            val msg = e.message ?: "Could not read the package"
            _ui.update { it.copy(firmware = null, firmwareError = msg, loading = false) }
            log(msg, Level.ERROR)
        }
    }

    fun editPart(index: Int, part: Part) = _ui.update { s ->
        val f = s.firmware ?: return@update s
        s.copy(firmware = f.copy(parts = f.parts.mapIndexed { i, p -> if (i == index) part else p }))
    }

    /** Why START is disabled, or null when the operation may begin. */
    fun blocker(s: UiState, connected: Boolean): String? = when {
        s.busy -> "An operation is already running"
        s.detecting -> "Detecting the chip"
        s.monitoring -> "Stop the serial monitor first"
        !connected -> "Connect a supported USB serial adapter and grant permission"
        s.mode == Mode.ERASE -> null
        s.firmware == null -> "Select a firmware file"
        else -> FirmwareReader.validate(s.firmware.selected, 16L * 1024 * 1024)
    }

    private fun progress(f: (Progress) -> Progress) = _ui.update {
        val p = f(it.progress)
        it.copy(progress = p.copy(elapsed = System.currentTimeMillis() - p.started))
    }

    private fun loadStub(): Stub {
        val json = getApplication<Application>().assets.open("stub/esp8266.json").bufferedReader().use { it.readText() }
        return Stub.parse(json) { Base64.decode(it, Base64.DEFAULT) }
    }

    /** Connects, verifies the chip, starts the stub, runs [body], then reboots the board. */
    private fun operation(name: String, kind: Op, body: suspend CoroutineScope.(EspLoader, Int?) -> Unit) {
        if (_ui.value.locked || _ui.value.monitoring) return
        cancel = false
        lostLink = false
        _ui.update { it.copy(busy = true, lost = false, progress = Progress(Outcome.RUNNING, "Connecting", kind, started = System.currentTimeMillis())) }
        job = viewModelScope.launch(Dispatchers.IO) {
            var outcome = Outcome.FAILED
            var writing = false
            try {
                usb.open().use { link ->
                    val loader = EspLoader(link, { log(it) }, { cancel })
                    val cfg = _settings.value
                    loader.connect(cfg.autoReset)
                    val mac = loader.readMac()
                    loader.runStub(loadStub())
                    val size = loader.flashSize()
                    _ui.update { it.copy(device = DeviceDetails(mac, size)) }
                    log("MAC $mac, flash ${size?.let { "${it / 1024} KB" } ?: "size unknown"}")
                    loader.changeBaud(cfg.flashBaud)
                    size?.let { loader.setFlashParams(it) }
                    writing = true
                    body(loader, size)
                    loader.hardReset()
                }
                outcome = Outcome.SUCCESS
                log("$name completed and confirmed by the device", Level.OK)
            } catch (e: CancelledException) {
                if (lostLink) log("$name stopped: connection lost. Flash may be incomplete.", Level.ERROR)
                else {
                    outcome = Outcome.CANCELLED
                    log("$name cancelled" + if (writing) ". Flash may be incomplete: flash again before use." else "", Level.WARN)
                }
            } catch (e: Exception) {
                log("$name failed: ${e.message}", Level.ERROR)
            } finally {
                progress { it.copy(outcome = outcome) }
                _ui.update { it.copy(busy = false) }
                if (_settings.value.sound) beep(outcome == Outcome.SUCCESS)
            }
        }
    }

    fun start() {
        val s = _ui.value
        if (blocker(s, usb.info.value.permission && usb.info.value.driver != null) != null) return
        if (s.mode == Mode.ERASE) {
            operation("Erase", Op.ERASE) { loader, _ ->
                progress { it.copy(operation = "Erasing entire flash") }
                loader.eraseFlash()
                progress { it.copy(done = 1, total = 1) }
            }
            return
        }
        val parts = s.firmware!!.selected.sortedBy { it.offset }
        operation(s.mode.label, if (s.mode == Mode.VERIFY) Op.FLASH_VERIFY else Op.FLASH) { loader, size ->
            FirmwareReader.validate(parts, (size ?: _settings.value.fallbackFlashSize).toLong())?.let { throw FlashException(it) }
            val total = parts.sumOf { it.data.size.toLong() }
            var base = 0L
            for (p in parts) {
                log("Writing ${p.name} at 0x${p.offset.toString(16)} (${p.data.size} bytes)")
                progress { it.copy(operation = "Writing ${p.name}", done = base, total = total) }
                loader.writeFlash(p.offset, p.data) { n -> progress { it.copy(done = base + n) } }
                if (s.mode == Mode.VERIFY) {
                    progress { it.copy(operation = "Verifying ${p.name}") }
                    if (loader.flashMd5(p.offset, p.data.size) != EspLoader.md5(p.data)) throw FlashException("Verification failed for ${p.name}")
                    log("MD5 verified: ${p.name}", Level.OK)
                }
                base += p.data.size
            }
        }
    }

    fun backup() = operation("Backup", Op.BACKUP) { loader, size ->
        val n = size ?: _settings.value.fallbackFlashSize
        progress { it.copy(operation = "Reading flash", total = n.toLong()) }
        val bytes = loader.readFlash(0, n) { read -> progress { it.copy(done = read.toLong()) } }
        _ui.update { it.copy(backup = Backup(bytes, EspLoader.md5(bytes), EspLoader.sha256(bytes), System.currentTimeMillis())) }
    }

    fun cancelOperation() {
        if (_ui.value.arming) {
            armJob?.cancel()
            _ui.update { it.copy(arming = false) }
            log("Cancelled before start", Level.WARN)
        } else { cancel = true; log("Cancel requested", Level.WARN) }
    }

    fun write(uri: Uri, bytes: ByteArray) = viewModelScope.launch(Dispatchers.IO) {
        try {
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
            log("Saved ${bytes.size} bytes", Level.OK)
        } catch (e: Exception) { log("Save failed: ${e.message}", Level.ERROR) }
    }

    // ---- serial monitor, telemetry, configuration ----
    fun startMonitor() {
        if (_ui.value.locked || _ui.value.monitoring) return
        _ui.update { it.copy(monitoring = true, config = emptyMap()) }
        _samples.value = emptyList()
        outgoing.clear()
        monitorJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                usb.open().use { link ->
                    link.setBaud(_settings.value.monitorBaud)
                    link.setDtr(false); link.setRts(false)
                    log("Serial monitor opened at ${_settings.value.monitorBaud} baud")
                    val buf = ByteArray(1024)
                    val line = StringBuilder()
                    while (isActive) {
                        while (true) { val cmd = outgoing.poll() ?: break; link.write(cmd.toByteArray()) }
                        val n = link.read(buf, 100)
                        for (i in 0 until n) {
                            val c = (buf[i].toInt() and 0xFF).toChar()
                            if (c == '\n') { handle(line.toString().trimEnd('\r')); line.clear() }
                            else if (line.length < 512) line.append(c)
                        }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { log("Connection lost: ${e.message}", Level.ERROR) }
            finally { _ui.update { it.copy(monitoring = false) } }
        }
    }

    private fun handle(line: String) {
        if (line.isBlank()) return
        val values = Telemetry.values(line)
        val config = Telemetry.config(line)
        if (values.isNotEmpty()) _samples.update { (it + Sample(System.currentTimeMillis(), values)).takeLast(5000) }
        if (config.isNotEmpty()) _ui.update { it.copy(config = it.config + config) }
        log("RX $line")
    }

    fun stopMonitor() { monitorJob?.cancel(); log("Serial monitor closed") }
    fun sendSerial(text: String) { if (_ui.value.monitoring) { outgoing.add(text); log("TX ${text.trim()}") } }

    fun applySetting(k: String, v: String) {
        val cmd = Telemetry.setCommand(k, v) ?: return log("Invalid setting value", Level.ERROR)
        _ui.update { it.copy(config = it.config - k) }
        sendSerial(cmd); sendSerial("get\n")
        viewModelScope.launch {
            val read = withTimeoutOrNull(3000) { _ui.first { k in it.config }.config[k] }
            if (read == v) log("Verified $k=$v", Level.OK) else log("Could not verify $k (read back: ${read ?: "nothing"})", Level.ERROR)
        }
    }

    fun saveProfile(name: String) {
        if (name.isBlank() || _ui.value.config.isEmpty()) return
        _ui.update { it.copy(profiles = it.profiles + (name.trim() to it.config)) }
        store.saveProfiles(_ui.value.profiles)
    }

    fun restoreProfile(name: String) = viewModelScope.launch {
        for ((k, v) in _ui.value.profiles[name].orEmpty()) { applySetting(k, v); delay(400) }
    }

    fun profilesJson(): String = JSONObject(_ui.value.profiles.mapValues { JSONObject(it.value) }).toString(2)

    private fun beep(ok: Boolean) = runCatching {
        val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
        tone.startTone(if (ok) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_NACK, 200)
        viewModelScope.launch { delay(400); tone.release() }
    }

    override fun onCleared() { cancel = true; usb.close() }
}
