package io.github.jjixi999.esp8266flasher.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jjixi999.esp8266flasher.*
import io.github.jjixi999.esp8266flasher.data.Settings
import io.github.jjixi999.esp8266flasher.usb.UsbState

const val REPO_URL = "https://github.com/jjixi999/ESP8266-Flasher"

fun Modifier.semanticsLabel(text: String) = semantics { contentDescription = text }
fun Modifier.selectableMode(selected: Boolean, enabled: Boolean, onClick: () -> Unit) =
    selectable(selected, enabled, Role.RadioButton, onClick)

@Composable
private fun Page(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) TextButton(onBack) { Text("‹ Back") }
            Text(title, fontSize = 24.sp, color = Accent)
        }
        content()
    }
}

@Composable
fun UsbScreen(vm: MainViewModel, onBack: () -> Unit) {
    val u by vm.usb.info.collectAsState()
    fun hex(v: Int?) = v?.let { "0x%04X".format(it) }
    Page("USB Connection", onBack) {
        NeonPanel {
            InfoRow("Status", u.state.label)
            InfoRow("Device name", u.product)
            InfoRow("Manufacturer", u.manufacturer)
            InfoRow("Vendor ID", hex(u.vendorId))
            InfoRow("Product ID", hex(u.productId))
            InfoRow("Device ID", u.deviceId?.toString())
            InfoRow("System path", u.name)
            InfoRow("Permission", if (u.name == null) null else if (u.permission) "Granted" else "Not granted")
            InfoRow("Serial driver", u.driver)
            u.message?.let { Text(it, color = Red) }
        }
        if (u.state == UsbState.PERMISSION_REQUIRED || u.state == UsbState.FAILED)
            NeonButton("Grant USB permission", vm.usb::requestPermission, Modifier.fillMaxWidth())
        NeonButton("Rescan", vm.usb::refresh, Modifier.fillMaxWidth())
        NeonPanel("Compatible adapters") {
            Text("CP210x, CH340/CH341, FTDI, PL2303 and USB CDC. The phone must support USB host (OTG) and the cable must carry data.", fontSize = 13.sp)
        }
    }
}

@Composable
fun FirmwareScreen(vm: MainViewModel) {
    val ui by vm.ui.collectAsState()
    val usb by vm.usb.info.collectAsState()
    val ready = usb.state == UsbState.CONNECTED && !ui.locked && !ui.monitoring
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        val b = vm.ui.value.backup
        if (it != null && b != null) vm.write(it, b.bytes)
    }
    val saveProfiles = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let { uri -> vm.write(uri, vm.profilesJson().toByteArray()) }
    }
    Page("Firmware", null) {
        NeonPanel("Device information") {
            InfoRow("Chip", ui.device?.let { "ESP8266" })
            InfoRow("MAC address", ui.device?.mac)
            InfoRow("Flash size", ui.device?.flashSize?.let { "${it / 1024} KB" })
            InfoRow("Adapter", usb.driver)
            Text("Values are read from the chip during a flash or backup and describe the last device read.", fontSize = 12.sp, color = Color.Gray)
        }
        NeonPanel("Backup") {
            Text("Reads the whole flash and checks it against the chip's MD5. A backup is compiled binary, not source code. Only back up devices you are authorised to access.", fontSize = 13.sp)
            if (ui.busy) {
                ProgressPanel(vm)
                NeonButton("Cancel", vm::cancelOperation, Modifier.fillMaxWidth(), color = Red)
            } else NeonButton("Create backup", vm::backup, Modifier.fillMaxWidth(), ready)
            ui.backup?.let { b ->
                InfoRow("Size", "${b.bytes.size} bytes")
                InfoRow("MD5 (verified)", b.md5)
                InfoRow("SHA-256", b.sha256)
                NeonButton("Export backup", { saveBackup.launch("esp8266-backup-${b.time}.bin") }, Modifier.fillMaxWidth())
                Text("To restore, select the exported .bin on Home and flash it at offset 0x0.", fontSize = 12.sp)
            }
        }
        NeonPanel("Serial monitor") {
            var command by remember { mutableStateOf("") }
            Text(if (ui.monitoring) "● Listening" else "● Not connected: measurements unavailable", color = if (ui.monitoring) Green else Red)
            if (ui.monitoring) NeonButton("Disconnect", vm::stopMonitor, Modifier.fillMaxWidth(), color = Red)
            else NeonButton("Connect monitor", vm::startMonitor, Modifier.fillMaxWidth(), ready)
            OutlinedTextField(command, { command = it }, Modifier.fillMaxWidth(), enabled = ui.monitoring, singleLine = true, label = { Text("Send line") })
            NeonButton("Send", { vm.sendSerial(command + "\n"); command = "" }, Modifier.fillMaxWidth(), ui.monitoring && command.isNotEmpty())
            Terminal(vm)
        }
        ConfigPanel(vm) { saveProfiles.launch("esp8266-profiles.json") }
        TelemetryPanel(vm)
    }
}

@Composable
private fun ConfigPanel(vm: MainViewModel, export: () -> Unit) {
    val ui by vm.ui.collectAsState()
    NeonPanel("Live configuration") {
        Text("Only for firmware that implements the @CFG protocol (examples/TelemetryDemo).", fontSize = 12.sp, color = Color.Gray)
        NeonButton("Read settings", { vm.sendSerial("get\n") }, Modifier.fillMaxWidth(), ui.monitoring)
        if (ui.config.isEmpty()) Text("No settings reported by the device.", fontSize = 13.sp)
        ui.config.forEach { (k, v) ->
            var edit by remember(k, v) { mutableStateOf(v) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(edit, { edit = it }, Modifier.weight(1f), singleLine = true, label = { Text(k) })
                TextButton({ vm.applySetting(k, edit) }, enabled = ui.monitoring && edit != v) { Text("Apply") }
            }
        }
        var name by remember { mutableStateOf("") }
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Profile name") })
        NeonButton("Save profile", { vm.saveProfile(name); name = "" }, Modifier.fillMaxWidth(), name.isNotBlank() && ui.config.isNotEmpty())
        ui.profiles.keys.forEach { n -> NeonButton("Restore “$n”", { vm.restoreProfile(n) }, Modifier.fillMaxWidth(), ui.monitoring) }
        if (ui.profiles.isNotEmpty()) TextButton(export) { Text("Export profiles") }
    }
}

@Composable
private fun TelemetryPanel(vm: MainViewModel) {
    val live by vm.samples.collectAsState()
    var frozen by remember { mutableStateOf<List<io.github.jjixi999.esp8266flasher.Sample>?>(null) }
    var shown by remember { mutableStateOf(live) }
    var refresh by remember { mutableIntStateOf(500) }
    var window by remember { mutableIntStateOf(60) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var metric by remember { mutableStateOf("rssi") }
    LaunchedEffect(refresh) { while (true) { shown = vm.samples.value; kotlinx.coroutines.delay(refresh.toLong()) } }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val keys = live.flatMap { it.values.keys }.distinct()
            val text = buildString {
                appendLine("time_ms," + keys.joinToString(","))
                live.forEach { s -> appendLine("${s.time}," + keys.joinToString(",") { s.values[it]?.toString() ?: "" }) }
            }
            vm.write(uri, text.toByteArray())
        }
    }
    val data = frozen ?: shown
    val keys = data.flatMap { it.values.keys }.distinct()
    val selected = if (metric in keys) metric else keys.firstOrNull()
    val end = data.lastOrNull()?.time ?: 0
    val span = (window * 1000 / zoom).toLong().coerceAtLeast(1000)
    val points = data.filter { it.time >= end - span && selected in it.values }.map { it.time to it.values.getValue(selected!!) }
    val color = if (selected == "rssi" && (points.lastOrNull()?.second ?: 0.0) < -75) Red else if (selected == "heap") Blue else Accent

    NeonPanel("Telemetry") {
        if (selected == null) Text("No measurements received.", color = Red)
        else InfoRow(selected, "${points.lastOrNull()?.second ?: "Unavailable"}")
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            keys.forEach { FilterChip(it == selected, { metric = it }, { Text(it) }, Modifier.padding(end = 6.dp)) }
        }
        Canvas(Modifier.fillMaxWidth().height(180.dp).background(Color.Black).semanticsLabel("Telemetry graph")) {
            for (i in 1..5) {
                drawLine(Color(0xFF241A40), Offset(0f, size.height * i / 6), Offset(size.width, size.height * i / 6))
                drawLine(Color(0xFF241A40), Offset(size.width * i / 6, 0f), Offset(size.width * i / 6, size.height))
            }
            if (points.size > 1) {
                val lo = points.minOf { it.second }
                val range = (points.maxOf { it.second } - lo).takeIf { it > 0 } ?: 1.0
                val path = Path()
                points.forEachIndexed { i, (t, v) ->
                    val x = size.width * (1f - (end - t).toFloat() / span)
                    val y = size.height * (0.9f - 0.8f * ((v - lo) / range).toFloat())
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(2.dp.toPx()))
            }
        }
        NeonButton(if (frozen == null) "Pause" else "Resume", { frozen = if (frozen == null) shown else null }, Modifier.fillMaxWidth())
        Choice("Refresh", listOf(250, 500, 2000), refresh, { "${it}ms" }) { refresh = it }
        Choice("Range", listOf(30, 60, 300), window, { "${it}s" }) { window = it }
        Text("Zoom ${"%.1f".format(zoom)}×", fontSize = 13.sp)
        Slider(zoom, { zoom = it }, valueRange = 1f..8f)
        NeonButton("Export CSV", { csv.launch("esp8266-telemetry.csv") }, Modifier.fillMaxWidth(), live.isNotEmpty())
    }
}

@Composable
private fun <T> Choice(label: String, options: List<T>, value: T, name: (T) -> String, set: (T) -> Unit) {
    Column {
        Text(label, fontSize = 13.sp)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            options.forEach { FilterChip(it == value, { set(it) }, { Text(name(it)) }, Modifier.padding(end = 6.dp)) }
        }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, set: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, set, Modifier.semanticsLabel(label))
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onAbout: () -> Unit) {
    val s by vm.settings.collectAsState()
    val context = LocalContext.current
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) {
            context.contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            vm.update(s.copy(folder = it.toString()))
        }
    }
    Page("Settings", onBack) {
        NeonPanel("Motion and feedback") {
            Text("Animation intensity")
            Slider(s.animation, { vm.update(s.copy(animation = it)) }, valueRange = 0f..2f)
            Toggle("Reduced motion", s.reducedMotion) { vm.update(s.copy(reducedMotion = it)) }
            Toggle("Haptic feedback", s.haptics) { vm.update(s.copy(haptics = it)) }
            Toggle("Sound effects", s.sound) { vm.update(s.copy(sound = it)) }
            Toggle("Startup sequence", s.intro) { vm.update(s.copy(intro = it)) }
        }
        NeonPanel("Theme") { Choice("Accent", listOf(0, 1, 2), s.accent, { listOf("Purple", "Blue", "Red")[it] }) { vm.update(s.copy(accent = it)) } }
        NeonPanel("Logs") {
            Toggle("Timestamps", s.timestamps) { vm.update(s.copy(timestamps = it)) }
            Choice("Lines kept", listOf(200, 500, 2000), s.maxLogLines, { "$it" }) { vm.update(s.copy(maxLogLines = it)) }
        }
        NeonPanel("Connection") {
            Toggle("Detect ESP8266 on connect (restarts the board)", s.autoDetect) { vm.update(s.copy(autoDetect = it)) }
            Toggle("Automatic reset (DTR/RTS)", s.autoReset) { vm.update(s.copy(autoReset = it)) }
            Choice("Flashing baud", listOf(115200, 230400, 460800), s.flashBaud, { "$it" }) { vm.update(s.copy(flashBaud = it)) }
            Choice("Monitor baud", listOf(9600, 74880, 115200), s.monitorBaud, { "$it" }) { vm.update(s.copy(monitorBaud = it)) }
            Choice("Flash size if detection fails", listOf(1, 2, 4, 16), s.fallbackFlashSize / 1048576, { "$it MB" }) { vm.update(s.copy(fallbackFlashSize = it * 1048576)) }
        }
        NeonPanel("Default firmware folder") {
            Text(if (s.folder.isEmpty()) "System default" else android.net.Uri.parse(s.folder).lastPathSegment ?: s.folder, fontSize = 13.sp)
            NeonButton("Choose folder", { folder.launch(null) }, Modifier.fillMaxWidth())
            if (s.folder.isNotEmpty()) TextButton({ vm.update(s.copy(folder = "")) }) { Text("Reset") }
        }
        NeonButton("Application information", onAbout, Modifier.fillMaxWidth())
    }
}

@Composable
fun AboutScreen() {
    val uri = LocalUriHandler.current
    Page("About", null) {
        Logo(Modifier.size(100.dp).align(Alignment.CenterHorizontally))
        NeonPanel("ESP8266 FLASHER") {
            InfoRow("Version", BuildConfig.VERSION_NAME)
            InfoRow("Developer", "jjixi999")
            NeonButton("GitHub repository", { uri.openUri(REPO_URL) }, Modifier.fillMaxWidth())
        }
        NeonPanel("Hardware compatibility") {
            Text("ESP8266 / ESP8285 boards (NodeMCU, Wemos D1 mini, ESP-01 with a serial adapter). Adapters: CP210x, CH34x, FTDI, PL2303, CDC. Boards without auto-reset need the FLASH button. 3.3 V logic only.", fontSize = 13.sp)
        }
        NeonPanel("Open-source licences") {
            Text(
                "This app: MIT.\nusb-serial-for-android: MIT, © Google Inc., Mike Wakerly and contributors.\n" +
                    "Espressif flasher stub: Apache-2.0 or MIT, © Espressif Systems.\nAndroidX, Jetpack Compose, Kotlin: Apache-2.0.\n" +
                    "Robot and logo artwork: supplied by the project owner.\nThe Android robot is reproduced from work created and shared by Google and used according to terms in the Creative Commons 3.0 Attribution Licence.", fontSize = 13.sp)
        }
    }
}
