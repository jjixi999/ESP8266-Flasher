package io.github.jjixi999.esp8266flasher.ui

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jjixi999.esp8266flasher.*
import io.github.jjixi999.esp8266flasher.core.FirmwareReader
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
fun Header(vm: MainViewModel, onSettings: () -> Unit, onInfo: () -> Unit) {
    val screenHeight = LocalConfiguration.current.screenHeightDp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // never wider than the layout allows, never taller than about a third of the screen
        val art = minOf(maxWidth * 0.70f, 420.dp, (screenHeight * 0.36f).dp * (594f / 359f))
        Box(Modifier.fillMaxWidth().height(art * (359f / 594f) + 8.dp)) {
            Mascot(vm, Modifier.align(Alignment.BottomEnd).width(art).aspectRatio(594f / 359f))
            Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                Logo(Modifier.size(66.dp))
                Column(Modifier.padding(start = 4.dp)) {
                    Title("ESP8266", listOf(Color.White, Color(0xFF8F8AAE), Color.White), 27)
                    Title("FLASHER", listOf(Magenta, Color(0xFF8A1BE8), Magenta), 29)
                    Text("Flash • Program • Unlock", color = Silver, fontSize = 12.sp, fontStyle = FontStyle.Italic)
                }
            }
            Row(Modifier.align(Alignment.TopEnd)) {
                IconButton(onSettings, Modifier.background(Panel, androidx.compose.foundation.shape.CircleShape)) {
                    GlyphIcon(Glyph.GEAR, Accent, Modifier.size(26.dp).semanticsLabel("Settings"))
                }
                Spacer(Modifier.width(6.dp))
                IconButton(onInfo, Modifier.background(Panel, androidx.compose.foundation.shape.CircleShape)) {
                    GlyphIcon(Glyph.INFO, Accent, Modifier.size(26.dp).semanticsLabel("Information"))
                }
            }
        }
    }
}

@Composable
private fun UsbPanel(vm: MainViewModel, onOpen: () -> Unit) {
    val usb by vm.usb.info.collectAsState()
    val ui by vm.ui.collectAsState()
    val t = loop(2400)
    val connected = usb.state == UsbState.CONNECTED
    val status = when {
        ui.lost -> "CONNECTION LOST"
        ui.detecting -> "DETECTING ESP8266"
        usb.state == UsbState.DISCONNECTED -> "WAITING FOR DEVICE"
        connected -> "DEVICE CONNECTED"
        else -> usb.state.label.uppercase()
    }
    val color = when {
        ui.lost || usb.state == UsbState.FAILED -> Red
        ui.detecting -> Blue
        connected -> Green
        else -> Accent
    }
    val ring = if (ui.lost) Red else if (connected) Blue else Accent
    Row(
        Modifier.fillMaxWidth().neon(ui.lost || ui.detecting, color = if (ui.lost) Red else Accent)
            .drawBehind {
                if (ui.lost) drawRect(Red.copy(alpha = 0.25f * kotlin.math.abs(1 - 2 * ((t.value * 4) % 1f))))
                if (ui.detecting) {
                    val step = 18.dp.toPx()
                    var x = step
                    while (x < size.width) { drawLine(Blue.copy(alpha = .22f), Offset(x, 0f), Offset(x, size.height)); x += step }
                    var y = step
                    while (y < size.height) { drawLine(Blue.copy(alpha = .22f), Offset(0f, y), Offset(size.width, y)); y += step }
                    val line = size.height * kotlin.math.abs(1 - 2 * ((t.value * 2) % 1f))
                    drawRect(Blue.copy(alpha = .25f), Offset(0f, line - 8.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 16.dp.toPx()))
                    drawLine(Color.White, Offset(0f, line), Offset(size.width, line), 1.5.dp.toPx())
                }
            }
            .clickable(onClickLabel = "Open USB dashboard") { onOpen() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val v = t.value
                val breath = kotlin.math.abs(1 - 2 * v)
                drawCircle(ring.copy(alpha = 0.08f + 0.2f * breath), size.minDimension * (0.34f + 0.06f * breath))
                val stroke = Stroke(2.5.dp.toPx())
                if (connected || ui.detecting) for (i in 0 until 3) {
                    val inset = (i * 5).dp.toPx()
                    drawArc(if (i == 1) Magenta else Blue, v * 360 * (if (i == 1) -1 else 1) + i * 110, 110f - i * 20, false,
                        Offset(inset, inset), androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset), style = stroke)
                } else {
                    // waiting signal: ripples leaving the icon
                    for (i in 0 until 2) { val r = (v + i * 0.5f) % 1f; drawCircle(ring.copy(alpha = 0.5f * (1 - r)), size.minDimension * (0.25f + 0.25f * r), style = stroke) }
                }
            }
            if (ui.detecting) GlyphIcon(Glyph.CHIP, Color.White, Modifier.size(38.dp).graphicsLayer {
                val beat = 0.8f + 0.2f * kotlin.math.abs(1 - 2 * ((t.value * 3) % 1f))
                scaleX = beat; scaleY = beat
            })
            else GlyphIcon(Glyph.USB, ring, Modifier.size(38.dp).graphicsLayer { alpha = if (connected) 1f else 0.55f + 0.45f * kotlin.math.abs(1 - 2 * t.value) })
        }
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text("USB OTG", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("● $status", color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                when {
                    ui.lost -> "Cable or adapter removed"
                    ui.detecting -> "Asking the chip to identify itself"
                    connected && ui.device != null -> "ESP8266 detected • ${ui.device?.mac}"
                    connected && ui.detectError != null -> ui.detectError!!
                    else -> usb.product ?: "Tap for connection details"
                }, fontSize = 13.sp,
            )
            if (connected && ui.device == null && !ui.locked && !ui.monitoring)
                TextButton(vm::detect, contentPadding = PaddingValues(0.dp)) { Text("Detect ESP8266 (restarts board)") }
        }
    }
}

@Composable
private fun FirmwarePanel(vm: MainViewModel) {
    val ui by vm.ui.collectAsState()
    val folder = LocalSettings.current.folder
    val picker = rememberLauncherForActivityResult(remember(folder) { OpenFirmware(folder) }) { it?.let(vm::loadFirmware) }
    val editable = !ui.busy && !ui.arming
    val t = loop(2000)
    NeonPanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { drawCircle(Magenta.copy(alpha = 0.08f + 0.22f * kotlin.math.abs(1 - 2 * t.value))) }
                GlyphIcon(Glyph.FOLDER, Magenta, Modifier.size(26.dp))
            }
            Text("Firmware File", Modifier.padding(start = 8.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        AnimatedContent(
            Triple(ui.loading, ui.firmware?.name, ui.firmwareError),
            transitionSpec = { (fadeIn(tween(500)) + expandVertically(tween(500))) togetherWith fadeOut(tween(150)) },
            label = "file",
        ) { (loading, name, error) ->
            Column(Modifier.fillMaxWidth()) {
                when {
                    loading -> { Text("Checking file…", color = Blue); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    error != null -> Text("✕ $error", color = Red)
                    name == null -> Text("Select Firmware File (.bin or .zip)")
                    else -> {
                        Text(name, fontWeight = FontWeight.Bold)
                        val f = ui.firmware
                        if (f != null) Text(
                            "${if (name.endsWith(".zip", true)) "ZIP" else "BIN"} • ${(ui.fileSize + 1023) / 1024} KB • ${f.source}" +
                                (f.version?.let { " • v$it" } ?: ""), fontSize = 12.sp, color = Color(0xFFA79FC4))
                    }
                }
            }
        }
        ui.firmware?.let { f ->
            f.parts.forEachIndexed { i, p -> PartRow(p, f.manual, editable) { vm.editPart(i, it) } }
            val problem = FirmwareReader.validate(f.selected, 16L * 1024 * 1024)
            val amber = Color(0xFFFFC14B)
            when {
                problem != null -> Text("✕ $problem", color = Red, fontSize = 13.sp)
                f.warnings.isNotEmpty() -> f.warnings.forEach { Text("⚠ $it", color = amber, fontSize = 13.sp) }
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    GlyphIcon(Glyph.SHIELD, Green, Modifier.size(18.dp))
                    Text("  File checks passed", color = Green, fontSize = 13.sp)
                }
            }
        }
        NeonButton("Browse File", { picker.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth(), editable)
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
            if (narrow) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Mode.entries.forEach { ModeButton(vm, it, ui.mode == it, !ui.busy && !ui.arming, Modifier.fillMaxWidth()) }
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Mode.entries.forEach { ModeButton(vm, it, ui.mode == it, !ui.busy && !ui.arming, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ModeButton(vm: MainViewModel, mode: Mode, selected: Boolean, enabled: Boolean, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    val haptics = LocalSettings.current.haptics
    // mechanical "clunk": overshoot, then settle
    val pop by animateFloatAsState(if (selected) 1f else 0.94f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "pop")
    val glyph = when (mode) { Mode.NORMAL -> Glyph.CHIP; Mode.ERASE -> Glyph.TRASH; Mode.VERIFY -> Glyph.SHIELD }
    Column(
        modifier.scale(pop).neon(selected, cut = 10).selectableMode(selected, enabled) {
            if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            vm.tick(); vm.setMode(mode)
        }.heightIn(min = 68.dp).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        GlyphIcon(glyph, if (selected) Color.White else Accent, Modifier.size(24.dp))
        Text(mode.label, fontSize = 12.sp, color = if (selected) Color.White else Color(0xFFA79FC4),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** What the operation is doing, worded from its real state. */
fun statusLine(arming: Boolean, p: Progress): Pair<String, Color>? {
    val noun = when (p.kind) { Op.ERASE -> "ERASE"; Op.BACKUP -> "BACKUP"; else -> "FLASH" }
    return when {
        arming -> "INITIALIZING FLASH SEQUENCE..." to Magenta
        p.outcome == Outcome.RUNNING && p.operation == "Connecting" -> "INITIALIZING $noun SEQUENCE..." to Magenta
        p.outcome == Outcome.RUNNING -> "$noun OPERATION IN PROGRESS..." to Silver
        p.outcome == Outcome.SUCCESS -> (if (p.kind == Op.FLASH_VERIFY) "FLASH COMPLETE — SYSTEM VERIFIED." else "$noun COMPLETE.") to Green
        p.outcome == Outcome.FAILED -> "$noun FAILED. CHECK THE LOG." to Red
        p.outcome == Outcome.CANCELLED -> "$noun CANCELLED." to Color(0xFFFFC14B)
        else -> null
    }
}

@Composable
private fun StartSection(vm: MainViewModel) {
    val ui by vm.ui.collectAsState()
    val usb by vm.usb.info.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    val blocker = vm.blocker(ui, usb.state == UsbState.CONNECTED)
    val running = ui.busy || ui.arming
    StartButton(
        text = if (running) "CANCEL" else "START FLASH",
        enabled = running || blocker == null,
        arming = ui.arming,
        running = ui.busy,
    ) { if (running) vm.cancelOperation() else confirm = true }
    statusLine(ui.arming, ui.progress)?.let { (text, color) ->
        Text(text, Modifier.fillMaxWidth(), color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
    if (blocker != null && !running) Text(blocker, color = Color(0xFFA79FC4), fontSize = 12.sp)
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Confirm ${ui.mode.label}") },
        text = {
            Text(if (ui.mode == Mode.ERASE) "This permanently erases the ENTIRE flash: firmware, Wi-Fi settings, calibration data and files. Back up first if you need them."
            else "This overwrites flash at: " + ui.firmware?.selected.orEmpty().joinToString { "0x${it.offset.toString(16)}" } +
                ". Existing data there will be lost. Keep the cable connected until it finishes.")
        },
        confirmButton = { TextButton({ confirm = false; vm.arm() }) { Text("Proceed") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
    )
}

@Composable
fun ProgressPanel(vm: MainViewModel) {
    val ui by vm.ui.collectAsState()
    val p = ui.progress
    // erase and connect report no byte count, so no percentage is shown for them
    val unknown = p.outcome == Outcome.RUNNING && p.total == 0L
    val speed = if (p.elapsed > 500 && p.done > 1) p.done * 1000 / p.elapsed else null
    NeonPanel {
        Row {
            Text("Progress", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(if (unknown) "—" else "${(p.fraction * 100).toInt()}%", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Magenta)
        }
        PlasmaBar(p.fraction, p.outcome, unknown)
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
fun HomeScreen(
    vm: MainViewModel, wide: Boolean, intro: Boolean, booted: Boolean, onBooted: () -> Unit,
    onSettings: () -> Unit, onInfo: () -> Unit, onUsb: () -> Unit,
) {
    val reduced = LocalSettings.current.reducedMotion
    // Panels stay hidden behind the startup sequence, then slide into place once.
    val build = remember { Animatable(if (booted || reduced) 1f else 0f) }
    LaunchedEffect(intro) {
        if (!intro && !booted) {
            if (!reduced) build.animateTo(1f, tween(900))
            onBooted()
        }
    }
    fun from(i: Int) = Modifier.graphicsLayer {
        val e = ((build.value * 1.6f) - i * 0.12f).coerceIn(0f, 1f)
        translationX = (1 - e) * (1 - e) * size.width * (if (i % 2 == 0) -1 else 1)
        alpha = e
    }
    @Composable
    fun Slot(i: Int, content: @Composable ColumnScope.() -> Unit) =
        Column(from(i), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Header(vm, onSettings, onInfo)
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) { Slot(0) { UsbPanel(vm, onUsb) }; Conduit(); Slot(1) { FirmwarePanel(vm) }; Conduit(); Slot(2) { ModePanel(vm) } }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { Slot(3) { StartSection(vm) }; Slot(4) { ProgressPanel(vm) } }
        } else {
            Slot(0) { UsbPanel(vm, onUsb) }; Conduit(); Slot(1) { FirmwarePanel(vm) }; Conduit(); Slot(2) { ModePanel(vm) }
            Conduit(); Slot(3) { StartSection(vm) }; Conduit(); Slot(4) { ProgressPanel(vm) }
        }
    }
}
