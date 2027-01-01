package io.github.jjixi999.esp8266flasher

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jjixi999.esp8266flasher.ui.*

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val initial = intent.getStringExtra("screen") ?: "home"
        val fresh = savedInstanceState == null && intent.getStringExtra("screen") == null
        // screenshot tooling only: hold the startup sequence at one moment
        val freeze = intent.getFloatExtra("intro_at", -1f).takeIf { it in 0f..1f }
        setContent {
            val settings by vm.settings.collectAsState()
            val ui by vm.ui.collectAsState()
            LaunchedEffect(ui.busy, ui.monitoring) {
                if (ui.busy || ui.monitoring) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            CompositionLocalProvider(LocalSettings provides settings) { FlasherTheme { App(vm, initial, fresh, freeze) } }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!vm.ui.value.busy && !vm.ui.value.monitoring) vm.usb.refresh()
    }
}

@Composable
private fun App(vm: MainViewModel, initial: String, fresh: Boolean, freeze: Float?) {
    val settings = LocalSettings.current
    var intro by rememberSaveable { mutableStateOf(fresh && settings.intro && !settings.reducedMotion) }
    var booted by rememberSaveable { mutableStateOf(false) }
    var screen by rememberSaveable { mutableStateOf(initial) }
    val wide = LocalConfiguration.current.screenWidthDp >= 700
    val short = LocalConfiguration.current.screenHeightDp < 500
    BackHandler(screen != "home") { screen = "home" }
    Box(Modifier.fillMaxSize().background(Black)) {
        LivingBackground()
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 1100.dp)) {
                    Crossfade(screen, label = "page") {
                        when (it) {
                            "usb" -> UsbScreen(vm) { screen = "home" }
                            "firmware" -> FirmwareScreen(vm)
                            "about" -> AboutScreen()
                            "settings" -> SettingsScreen(vm, { screen = "home" }, { screen = "about" })
                            else -> HomeScreen(vm, wide, intro, booted, { booted = true }, { screen = "settings" }, { screen = "about" }, { screen = "usb" })
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(Triple("home", "Home", Glyph.HOME), Triple("firmware", "Firmware", Glyph.CHIP), Triple("about", "About", Glyph.INFO))
                    .forEach { (id, label, glyph) ->
                        val active = screen == id
                        val pulse by loop(1800)
                        val tab = Modifier.weight(1f).neon(active, cut = if (short) 14 else 20)
                            .selectableMode(active, true) { screen = id }.padding(vertical = if (short) 4.dp else 6.dp)
                        val size = if (active && glyph == Glyph.CHIP) 24.dp + (3 * kotlin.math.abs(1 - 2 * pulse)).dp else 26.dp
                        val icon: @Composable () -> Unit = {
                            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { GlyphIcon(glyph, Accent, Modifier.size(size)) }
                        }
                        val text: @Composable () -> Unit = { Text(label, fontSize = 12.sp, color = if (active) Silver else Accent) }
                        if (short) Row(tab, Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { icon(); text() }
                        else Column(tab, horizontalAlignment = Alignment.CenterHorizontally) { icon(); text() }
                    }
            }
        }
        if (intro) Intro(freeze) { intro = false }
    }
}
