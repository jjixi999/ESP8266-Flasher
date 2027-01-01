package io.github.jjixi999.esp8266flasher.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.jjixi999.esp8266flasher.MainViewModel
import io.github.jjixi999.esp8266flasher.Outcome
import io.github.jjixi999.esp8266flasher.R
import io.github.jjixi999.esp8266flasher.usb.UsbState
import kotlin.math.PI
import kotlin.math.sin

/** Device tilt as -1..1 offsets. Zero, with the sensor off, when motion is reduced or the app is not visible. */
@Composable
fun tilt(): State<Offset> {
    val context = LocalContext.current
    val reduced = LocalSettings.current.reducedMotion
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = !reduced && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val value = remember { mutableStateOf(Offset.Zero) }
    DisposableEffect(active) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var rest: Offset? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val now = Offset(e.values[0], e.values[1])
                // the resting angle drifts slowly, so any way of holding the phone becomes "centre"
                val base = rest?.let { it + (now - it) * 0.01f } ?: now
                rest = base
                val target = Offset(((now.x - base.x) / 3f).coerceIn(-1f, 1f), ((now.y - base.y) / 3f).coerceIn(-1f, 1f))
                value.value = value.value + (target - value.value) * 0.12f
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
        }
        if (active && sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        else value.value = Offset.Zero
        onDispose { manager.unregisterListener(listener) }
    }
    return value
}

private const val ART_W = 594f
private const val ART_H = 359f
private val leftEye = floatArrayOf(332f, 143f, 362f, 147f, 370f, 156f, 345f, 156f)
private val rightEye = floatArrayOf(398f, 158f, 425f, 155f, 418f, 165f, 402f, 166f)
/* path along the armour that the energy pulses follow */
private val armour = listOf(Offset(130f, 320f), Offset(235f, 250f), Offset(300f, 285f), Offset(420f, 330f), Offset(480f, 270f), Offset(540f, 320f))

/** The robot from the reference art. Its eyes follow the app's real state. */
@Composable
fun Mascot(vm: MainViewModel, modifier: Modifier) {
    val base = ImageBitmap.imageResource(R.drawable.mascot)
    val head = ImageBitmap.imageResource(R.drawable.mascot_head)
    val ui by vm.ui.collectAsState()
    val usb by vm.usb.info.collectAsState()
    val t = loop(4800)
    val lean = tilt()
    val connected = usb.state == UsbState.CONNECTED

    val burst = remember { Animatable(1f) }          // eyes flare on start and on connect
    LaunchedEffect(connected) { burst.snapTo(1f); burst.animateTo(0f, tween(1400)) }
    var result by remember { mutableStateOf<Outcome?>(null) }
    var seen by remember { mutableStateOf(ui.progress.outcome) }
    LaunchedEffect(ui.progress.outcome) {
        val now = ui.progress.outcome
        if (now != seen && (now == Outcome.SUCCESS || now == Outcome.FAILED)) {
            result = now
            kotlinx.coroutines.delay(3500)
        }
        seen = now
        result = null
    }
    val scanning = ui.detecting || usb.state == UsbState.SCANNING
    val focused = ui.busy || ui.arming
    val target = when {
        result == Outcome.SUCCESS -> Green
        result == Outcome.FAILED || ui.lost -> Red
        scanning -> Blue
        focused -> Color(0xFFFF35D5)
        else -> Purple
    }
    val eye by animateColorAsState(target, tween(250), label = "eyes")
    val mood = when { result == Outcome.SUCCESS -> "operation succeeded"; result == Outcome.FAILED -> "operation failed"; focused -> "working"; scanning -> "scanning"; else -> "idle" }

    Canvas(modifier.semantics { contentDescription = "Robot mascot, $mood" }) {
        val v = t.value
        val k = size.width / ART_W
        val wave = sin(v * 2 * PI).toFloat()
        val dst = IntSize(size.width.toInt(), size.height.toInt())
        translate(lean.value.x * 7 * k, -lean.value.y * 5 * k) {
            // shoulders breathe, head turns a little on its own rhythm
            val breathe = sin(v * 4 * PI).toFloat() * 1.2f * k
            drawImage(base, dstOffset = IntOffset(0, breathe.toInt()), dstSize = dst)
            translate(if (focused) 0f else wave * 2.2f * k, breathe + (if (focused) 2f * k else 0f)) {
                drawImage(head, dstSize = dst)
                val strength = (0.55f + 0.2f * sin(v * 6 * PI).toFloat() + 0.45f * burst.value + (if (focused) 0.25f else 0f)).coerceIn(0f, 1f)
                for (shape in listOf(leftEye, rightEye)) {
                    val path = Path().apply {
                        moveTo(shape[0] * k, shape[1] * k)
                        for (i in 2 until shape.size step 2) lineTo(shape[i] * k, shape[i + 1] * k)
                        close()
                    }
                    if (eye != Purple) drawPath(path, eye)
                    val c = Offset((shape[0] + shape[2] + shape[4] + shape[6]) / 4 * k, (shape[1] + shape[3] + shape[5] + shape[7]) / 4 * k)
                    val r = (26f + 14f * burst.value) * k
                    drawCircle(Brush.radialGradient(listOf(eye.copy(alpha = strength), Color.Transparent), c, r), r, c, blendMode = BlendMode.Plus)
                    if (focused) drawLine(Color(0xFF07030F), Offset(shape[0] * k, (shape[1] - 1) * k), Offset(shape[2] * k, (shape[3] + 2) * k), 4f * k)
                }
                if (scanning) {
                    val y = (135f + 40f * kotlin.math.abs(1 - 2 * ((v * 3) % 1f))) * k
                    drawLine(Blue.copy(alpha = .9f), Offset(315 * k, y), Offset(445 * k, y), 1.5f * k, blendMode = BlendMode.Plus)
                }
            }
            for (n in 0 until 3) {
                val s = ((v * (if (focused) 3f else 1f) + n / 3f) % 1f) * (armour.size - 1)
                val i = s.toInt().coerceAtMost(armour.size - 2)
                val p = (armour[i] + (armour[i + 1] - armour[i]) * (s - i)) * k
                drawCircle(Brush.radialGradient(listOf(Magenta.copy(alpha = .85f), Color.Transparent), p, 16 * k), 16 * k, p, blendMode = BlendMode.Plus)
            }
        }
    }
}

@Composable
fun Logo(modifier: Modifier) {
    val t = loop(2600)
    val image = ImageBitmap.imageResource(R.drawable.logo)
    Canvas(modifier.semantics { contentDescription = "ESP8266 Flasher logo" }) {
        val pulse = sin(t.value * 2 * PI).toFloat()
        drawCircle(Brush.radialGradient(listOf(Purple.copy(alpha = .28f + .18f * pulse), Color.Transparent)))
        scale(0.97f + 0.03f * pulse) { drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
    }
}

enum class Glyph { USB, CHIP, BOLT, HOME, INFO, GEAR, FOLDER, TRASH, SHIELD }

@Composable
fun GlyphIcon(glyph: Glyph, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val s = Stroke(w * .08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(a: Float, b: Float, c: Float, d: Float) = drawLine(color, Offset(a * w, b * h), Offset(c * w, d * h), s.width, s.cap)
        fun poly(vararg p: Float) = Path().apply {
            moveTo(p[0] * w, p[1] * h)
            for (i in 2 until p.size step 2) lineTo(p[i] * w, p[i + 1] * h)
            close()
        }
        when (glyph) {
            Glyph.USB -> {
                line(.5f, .12f, .5f, .82f); drawPath(poly(.5f, .0f, .38f, .2f, .62f, .2f), color)
                drawCircle(color, w * .1f, Offset(w * .5f, h * .87f))
                line(.5f, .66f, .2f, .46f); line(.2f, .46f, .2f, .34f); drawCircle(color, w * .08f, Offset(w * .2f, h * .31f))
                line(.5f, .56f, .8f, .40f); line(.8f, .40f, .8f, .30f); drawRect(color, Offset(w * .73f, h * .18f), Size(w * .14f, h * .14f))
            }
            Glyph.CHIP -> {
                drawRect(color, Offset(w * .24f, h * .24f), Size(w * .52f, h * .52f), style = s)
                drawRect(color, Offset(w * .39f, h * .39f), Size(w * .22f, h * .22f))
                for (i in listOf(.36f, .5f, .64f)) { line(i, .08f, i, .2f); line(i, .8f, i, .92f); line(.08f, i, .2f, i); line(.8f, i, .92f, i) }
            }
            Glyph.BOLT -> drawPath(poly(.60f, .02f, .18f, .56f, .45f, .56f, .36f, .98f, .84f, .38f, .54f, .38f), color)
            Glyph.HOME -> { drawPath(poly(.5f, .08f, .95f, .48f, .05f, .48f), color); drawRect(color, Offset(w * .2f, h * .46f), Size(w * .6f, h * .46f)) }
            Glyph.INFO -> { drawCircle(color, w * .42f, style = s); line(.5f, .46f, .5f, .7f); drawCircle(color, w * .06f, Offset(w * .5f, h * .3f)) }
            Glyph.GEAR -> {
                drawCircle(color, w * .26f, style = Stroke(w * .14f))
                for (i in 0 until 8) rotate(i * 45f) { line(.5f, .06f, .5f, .18f) }
            }
            Glyph.FOLDER -> {
                drawPath(poly(.06f, .18f, .38f, .18f, .48f, .30f, .86f, .30f, .86f, .42f, .06f, .42f), color)
                drawPath(poly(.18f, .46f, .98f, .46f, .84f, .84f, .06f, .84f), color)
            }
            Glyph.TRASH -> {
                line(.14f, .24f, .86f, .24f); line(.38f, .12f, .62f, .12f)
                drawPath(poly(.24f, .30f, .76f, .30f, .70f, .90f, .30f, .90f), color, style = s)
                line(.42f, .44f, .43f, .76f); line(.58f, .44f, .57f, .76f)
            }
            Glyph.SHIELD -> {
                drawPath(poly(.5f, .06f, .88f, .20f, .82f, .66f, .5f, .94f, .18f, .66f, .12f, .20f), color, style = s)
                line(.32f, .50f, .46f, .64f); line(.46f, .64f, .70f, .38f)
            }
        }
    }
}
