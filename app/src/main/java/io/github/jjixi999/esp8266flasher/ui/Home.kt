package io.github.jjixi999.esp8266flasher.ui

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jjixi999.esp8266flasher.*
import io.github.jjixi999.esp8266flasher.core.Part
import io.github.jjixi999.esp8266flasher.usb.UsbState

/** Storage Access Framework picker that opens in the user's preferred folder. */
class OpenFirmware(private val folder: String) : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: android.content.Context, input: Array<String>): Intent =
        super.createIntent(context, input).apply {
            if (folder.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= 26) {
                val tree = Uri.parse(folder)
                putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                    DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)))
            }
        }
}

@Composable
fun Header(onSettings: () -> Unit, onInfo: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(150.dp)) {
        Mascot(Modifier.align(Alignment.BottomEnd).size(140.dp))
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            Logo(Modifier.size(70.dp))
            Column(Modifier.padding(start = 8.dp)) {
                Text("ESP8266", color = Silver, fontSize = 30.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                Text("FLASHER", color = Accent, fontSize = 32.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                Text("Flash • Program • Unlock", color = Silver, fontSize = 12.sp, fontStyle = FontStyle.Italic)
            }
        }
        Row(Modifier.align(Alignment.TopEnd)) {
            IconButton(onSettings) { GlyphIcon(Glyph.GEAR, Accent, Modifier.size(26.dp).semanticsLabel("Settings")) }
            IconButton(onInfo) { GlyphIcon(Glyph.INFO, Accent, Modifier.size(26.dp).semanticsLabel("Information")) }
        }
    }
}

@Composable
private fun UsbPanel(vm: MainViewModel, onOpen: () -> Unit) {
    val usb by vm.usb.info.collectAsState()
    val ui by vm.ui.collectAsState()
    val t by loop(2400)
    val color = when (usb.state) {
        UsbState.CONNECTED -> Green
        UsbState.DISCONNECTED, UsbState.FAILED -> Red
        else -> Accent
    }
    Row(Modifier.fillMaxWidth().neon().clickable(onClickLabel = "Open USB dashboard") { onOpen() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().rotate(t * 360)) {
                for (i in 0 until 3) drawArc(if (i == 1) Blue else color, i * 120f, 70f, false,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
            }
            Canvas(Modifier.size(64.dp)) { drawCircle(color.copy(alpha = 0.12f + 0.18f * kotlin.math.abs(1 - 2 * t))) }
            GlyphIcon(Glyph.USB, Accent, Modifier.size(40.dp))
        }
        Column(Modifier.padding(start = 16.dp)) {
            Text("USB OTG", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("● ${usb.state.label}", color = color, fontWeight = FontWeight.Bold)
            Text(
                if (ui.device != null && usb.state == UsbState.CONNECTED) "ESP8266 confirmed on last operation"
                else usb.product ?: "Tap for connection details",
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun FirmwarePanel(vm: MainViewModel) {
    val ui by vm.ui.collectAsState()
    val folder = LocalSettings.current.folder
    val picker = rememberLauncherForActivityResult(remember(folder) { OpenFirmware(folder) }) { it?.let(vm::loadFirmware) }
    NeonPanel("Firmware File") {
        val f = ui.firmware
        if (f == null) Text(ui.firmwareError ?: "Select Firmware File (.bin or .zip)", color = if (ui.firmwareError != null) Red else Silver)
        else {
            Text("${f.name}\n${f.source}${f.version?.let { " • v$it" } ?: ""} • ${f.totalBytes} bytes selected", fontSize = 13.sp)
            f.parts.forEachIndexed { i, p -> PartRow(p, f.manual, !ui.busy) { vm.editPart(i, it) } }
            f.warnings.forEach { Text("⚠ $it", color = Color(0xFFFFC14B), fontSize = 13.sp) }
        }
        NeonButton("Browse File", { picker.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth(), !ui.busy)
    }
}

@Composable
private fun PartRow(p: Part, editable: Boolean, enabled: Boolean, onChange: (Part) -> Unit) {
    var text by remember(p.name) { mutableStateOf("0x" + p.offset.toString(16)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(p.selected, { onChange(p.copy(selected = it)) }, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(p.name, fontSize = 13.sp)
            Text("${p.data.size} bytes • header " + p.data.take(4).joinToString(" ") { "%02X".format(it) },
                fontSize = 11.sp, color = Color.Gray, fontFamily = FontFamily.Monospace)
        }
        if (editable) OutlinedTextField(text, {
            text = it
            // An unparsable entry becomes an invalid offset so START stays disabled.
            onChange(p.copy(offset = it.removePrefix("0x").toLongOrNull(16)?.takeIf { v -> v >= 0 } ?: 1L))
        }, Modifier.width(120.dp), enabled = enabled, singleLine = true, label = { Text("Offset") })
        else Text("0x${p.offset.toString(16)}", fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun ModePanel(vm: MainViewModel) {
    val ui by vm.ui.collectAsState()
    NeonPanel("⚡ Flash Mode") {
        BoxWithConstraints {
            val narrow = maxWidth < 340.dp
            val chip: @Composable (Mode, Modifier) -> Unit = { m, mod ->
                Box(mod.neon(ui.mode == m, cut = 8).selectableMode(ui.mode == m, !ui.busy) { vm.setMode(m) }
                    .heightIn(min = 52.dp).padding(6.dp), contentAlignment = Alignment.Center) {
                    Text((if (ui.mode == m) "◉ " else "○ ") + m.label, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            if (narrow) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Mode.entries.forEach { chip(it, Modifier.fillMaxWidth()) } }
            else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Mode.entries.forEach { chip(it, Modifier.weight(1f)) } }
        }
    }
}

@Composable
private fun StartSection(vm: MainViewModel) {
    val ui by vm.ui.collectAsState()
    val usb by vm.usb.info.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    val blocker = vm.blocker(ui, usb.state == UsbState.CONNECTED)
    if (ui.busy) NeonButton("CANCEL OPERATION", vm::cancelOperation, Modifier.fillMaxWidth(), color = Red, big = true)
    else NeonButton("⚡ START FLASH", { confirm = true }, Modifier.fillMaxWidth(), blocker == null, big = true)
    if (blocker != null && !ui.busy) Text(blocker, color = Color(0xFFA79FC4), fontSize = 12.sp)
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Confirm ${ui.mode.label}") },
        text = {
            Text(if (ui.mode == Mode.ERASE) "This permanently erases the ENTIRE flash: firmware, Wi-Fi settings, calibration data and files. Back up first if you need them."
            else "This overwrites flash at: " + ui.firmware?.selected.orEmpty().joinToString { "0x${it.offset.toString(16)}" } +
                ". Existing data there will be lost. Keep the cable connected until it finishes.")
        },
        confirmButton = { TextButton({ confirm = false; vm.start() }) { Text("Proceed") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
    )
}

@Composable
fun ProgressPanel(vm: MainViewModel) {
    val ui by vm.ui.collectAsState()
    val p = ui.progress
    val shown by androidx.compose.animation.core.animateFloatAsState(p.fraction, label = "progress")
    val speed = if (p.elapsed > 500 && p.done > 1) p.done * 1000 / p.elapsed else null
    NeonPanel("Progress  ${(p.fraction * 100).toInt()}%") {
        LinearProgressIndicator({ shown }, Modifier.fillMaxWidth().height(10.dp))
        Text("${p.operation} • ${if (p.outcome == Outcome.NONE) "Ready" else p.outcome.name}",
            color = when (p.outcome) { Outcome.SUCCESS -> Green; Outcome.FAILED -> Red; else -> Silver }, fontSize = 13.sp)
        if (p.outcome != Outcome.NONE) Text(
            "Elapsed ${p.elapsed / 1000}s" + (speed?.let { " • ${it / 1024} KB/s" } ?: "") +
                (if (speed != null && speed > 0 && ui.busy && p.total > p.done) " • about ${(p.total - p.done) / speed}s left" else ""),
            fontSize = 12.sp)
        Terminal(vm)
    }
}

@Composable
fun Terminal(vm: MainViewModel) {
    val logs by vm.logs.collectAsState()
    val stamp = LocalSettings.current.timestamps
    val list = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
        it?.let { uri -> vm.write(uri, vm.logText().toByteArray()) }
    }
    LaunchedEffect(logs.lastOrNull()) { if (logs.isNotEmpty()) list.scrollToItem(logs.size - 1) }
    LazyColumn(Modifier.fillMaxWidth().height(160.dp).background(Color.Black).padding(6.dp), list) {
        items(logs) { l ->
            Row {
                Text("> ", color = Magenta, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                Text(l.format(stamp), fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = when (l.level) {
                    Level.ERROR -> Red; Level.WARN -> Color(0xFFFFC14B); Level.OK -> Green; Level.INFO -> Silver
                })
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(vm::clearLogs) { Text("Clear") }
        TextButton({ clipboard.setText(AnnotatedString(vm.logText())) }) { Text("Copy") }
        TextButton({ export.launch("esp8266-flasher-log.txt") }) { Text("Export") }
    }
}

@Composable
fun HomeScreen(vm: MainViewModel, wide: Boolean, onSettings: () -> Unit, onInfo: () -> Unit, onUsb: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header(onSettings, onInfo)
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { UsbPanel(vm, onUsb); FirmwarePanel(vm); ModePanel(vm) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { StartSection(vm); ProgressPanel(vm) }
        } else {
            UsbPanel(vm, onUsb); FirmwarePanel(vm); ModePanel(vm); StartSection(vm); ProgressPanel(vm)
        }
    }
}
