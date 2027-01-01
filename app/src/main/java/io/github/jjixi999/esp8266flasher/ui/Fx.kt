package io.github.jjixi999.esp8266flasher.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jjixi999.esp8266flasher.Outcome
import io.github.jjixi999.esp8266flasher.R
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Metallic italic lettering with a purple extrusion. */
@Composable
fun Title(text: String, colors: List<Color>, size: Int, modifier: Modifier = Modifier) {
    val style = TextStyle(fontSize = size.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
    Box(modifier) {
        Text(text, Modifier.offset(2.dp, 2.dp).clearAndSetSemantics {}, color = Color(0xB34A0A9E), style = style)
        Text(text, style = TextStyle(brush = Brush.verticalGradient(colors), fontSize = size.sp,
            fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic))
    }
}

/** Energy streams, holographic particles and circuit pulses behind every page. */
@Composable
fun LivingBackground() {
    val slow = loop(14000)
    val fast = loop(4200)
    val lean = tilt()
    val accent = Accent
    val particles = remember { Random(8266).let { r -> List(38) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat()) } } }
    Canvas(Modifier.fillMaxSize()) {
        val shift = Offset(lean.value.x, -lean.value.y) * 14.dp.toPx()
        val breathe = 0.5f + 0.5f * sin(slow.value * 4 * PI).toFloat()
        // atmospheric glows: blue from the left, red from the right
        val left = Offset(-size.width * .1f, size.height * .18f) + shift
        val right = Offset(size.width * 1.1f, size.height * .28f) + shift
        drawCircle(Brush.radialGradient(listOf(Blue.copy(alpha = .16f + .07f * breathe), Color.Transparent), left, size.width * .8f), size.width * .8f, left)
        drawCircle(Brush.radialGradient(listOf(Red.copy(alpha = .20f - .07f * breathe), Color.Transparent), right, size.width * .8f), size.width * .8f, right)
        translate(shift.x * .5f, shift.y * .5f) { circuit(fast.value, accent) }
        // streams angled toward the centre
        for (i in 0 until 8) {
            val fromLeft = i % 2 == 0
            val phase = (fast.value + i * 0.137f) % 1f
            val y = size.height * ((i * 0.131f + 0.05f) % 1f)
            val x = if (fromLeft) size.width * (phase * .65f - .15f) else size.width * (1.15f - phase * .65f)
            val dir = if (fromLeft) 1f else -1f
            val tail = Offset(x - dir * 70.dp.toPx(), y + 34.dp.toPx())
            val color = if (fromLeft) Blue else Red
            drawLine(Brush.linearGradient(listOf(Color.Transparent, color.copy(alpha = .55f * sin(phase * PI).toFloat())), tail, Offset(x, y)),
                tail, Offset(x, y), 2.dp.toPx(), StrokeCap.Round)
        }
        particles.forEachIndexed { i, p ->
            val y = ((p[1] - slow.value * (1 + i % 3)) % 1f + 1f) % 1f
            val at = Offset(p[0] * size.width, y * size.height) + shift * (0.4f + p[2])
            drawCircle((if (i % 5 == 0) Blue else Magenta).copy(alpha = .15f + .35f * p[2]), (0.8f + 1.6f * p[2]).dp.toPx(), at)
        }
    }
}

/** A short circuit linking two panels, with a pulse running down it. */
@Composable
fun Conduit() {
    val t = loop(1600)
    val color = Accent
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        for ((i, x) in listOf(size.width * .14f, size.width * .86f).withIndex()) {
            drawLine(color.copy(alpha = .5f), Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            val y = ((t.value + i * .5f) % 1f) * size.height
            drawCircle(Color.White, 2.dp.toPx(), Offset(x, y))
            drawCircle(color.copy(alpha = .4f), 5.dp.toPx(), Offset(x, y))
        }
    }
}

private fun hex(size: Size, inset: Float): Path {
    val cut = size.height * .5f
    return Path().apply {
        moveTo(cut + inset, inset); lineTo(size.width - cut - inset, inset); lineTo(size.width - inset, size.height / 2)
        lineTo(size.width - cut - inset, size.height - inset); lineTo(cut + inset, size.height - inset); lineTo(inset, size.height / 2); close()
    }
}

/** The main control: plasma core, lightning on the rim, arrows feeding it from both sides. */
@Composable
fun StartButton(text: String, enabled: Boolean, arming: Boolean, running: Boolean, onClick: () -> Unit) {
    val flow = loop(1100)
    val plasma = loop(3600)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) .95f else 1f, label = "press")
    val charge by animateFloatAsState(if (arming) 1f else 0f, tween(if (arming) 1000 else 150, easing = FastOutSlowInEasing), label = "charge")
    val haptic = LocalHapticFeedback.current
    val haptics = LocalSettings.current.haptics
    val accent = if (running || arming) Color(0xFFD01A6A) else Accent
    Box(Modifier.fillMaxWidth().height(92.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 9.dp.toPx()
            for (side in 0..1) for (i in 0 until 3) {
                val p = (flow.value + i / 3f) % 1f
                val x = if (side == 0) p * 30.dp.toPx() else size.width - p * 30.dp.toPx()
                val d = if (side == 0) w else -w
                val path = Path().apply { moveTo(x, size.height * .3f); lineTo(x + d, size.height * .5f); lineTo(x, size.height * .7f) }
                drawPath(path, (if (side == 0) Blue else Red).copy(alpha = if (enabled) .25f + .75f * p else .25f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Box(
            Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 6.dp).scale(press)
                .clickable(source, null, enabled, role = Role.Button) {
                    if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val shape = hex(size, 0f)
                val core = if (enabled) accent else Color(0xFF4B4664)
                clipPath(shape) {
                    drawRect(Brush.verticalGradient(listOf(core.copy(alpha = .85f), Color(0xFF17072E), core.copy(alpha = .55f))))
                    if (enabled) for (i in 0 until 4) {
                        val a = (plasma.value * (i % 2 + 1) + i * .23f) * 2 * PI
                        val c = Offset(size.width * (.5f + .42f * sin(a).toFloat()), size.height * (.5f + .3f * sin(a * 2 + i).toFloat()))
                        val r = size.height * .8f
                        drawCircle(Brush.radialGradient(listOf((if (i % 2 == 0) Magenta else Blue).copy(alpha = .45f), Color.Transparent), c, r), r, c, blendMode = BlendMode.Plus)
                    }
                    if (charge > 0f) drawRect(Magenta.copy(alpha = .55f), Offset(size.width * (.5f - charge / 2), 0f), Size(size.width * charge, size.height))
                    if (running) {
                        val x = size.width * kotlin.math.abs(1 - 2 * flow.value)
                        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .55f), Color.Transparent), x - 40.dp.toPx(), x + 40.dp.toPx()))
                    }
                }
                drawPath(shape, core.copy(alpha = .35f), style = Stroke(9.dp.toPx()))
                drawPath(shape, Brush.horizontalGradient(listOf(Blue, Magenta, core, Magenta, Red)), style = Stroke(2.5.dp.toPx()))
                drawPath(hex(size, 5.dp.toPx()), Color.White.copy(alpha = .25f), style = Stroke(1.dp.toPx()))
                if (enabled) {
                    // lightning: short jagged arcs that jump along the rim
                    val r = Random((flow.value * 14).toInt())
                    repeat(if (arming) 9 else 4) {
                        val top = r.nextBoolean()
                        var x = size.height * .5f + r.nextFloat() * (size.width - size.height) * .85f
                        val y = if (top) 0f else size.height
                        val bolt = Path().apply { moveTo(x, y) }
                        repeat(5) { x += 7.dp.toPx(); bolt.lineTo(x, y + (r.nextFloat() - .5f) * 11.dp.toPx()) }
                        drawPath(bolt, Color.White.copy(alpha = .85f), style = Stroke(1.2.dp.toPx()))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(Glyph.BOLT, if (enabled) Color(0xFFF0B0FF) else Color.Gray, Modifier.size(34.dp))
                Spacer(Modifier.width(8.dp))
                Title(text, if (enabled) listOf(Color.White, Color(0xFFC9B8F0)) else listOf(Color.LightGray, Color.Gray), 27)
            }
        }
    }
}

/** Progress drawn as plasma. The filled length is the real fraction only. */
@Composable
fun PlasmaBar(fraction: Float, outcome: Outcome, unknown: Boolean) {
    val t = loop(1400)
    val shown by animateFloatAsState(fraction, tween(300), label = "fill")
    val color = when (outcome) { Outcome.SUCCESS -> Green; Outcome.FAILED -> Red; else -> Accent }
    Canvas(Modifier.fillMaxWidth().height(20.dp).semantics { contentDescription = if (unknown) "Working" else "${(fraction * 100).toInt()} percent" }) {
        val round = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        val frame = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, round)) }
        val from = if (unknown) t.value * size.width * 1.3f - size.width * .3f else 0f
        val width = if (unknown) size.width * .3f else size.width * shown
        clipPath(frame) {
            drawRect(Color(0xFF120A24))
            if (width > 0f) clipRect(from, 0f, from + width, size.height) {
                drawRect(Brush.horizontalGradient(listOf(Blue, color, Magenta, color), from - t.value * 120.dp.toPx(), from + 120.dp.toPx(), TileMode.Mirror))
                for (i in 0 until 14) {
                    val x = from + ((i / 14f + t.value) % 1f) * width
                    val y = size.height * (.5f + .3f * sin(i * 1.7f + t.value * 2 * PI.toFloat()))
                    drawCircle(Color.White.copy(alpha = .8f), 1.6.dp.toPx(), Offset(x, y))
                }
            }
        }
        if (outcome == Outcome.SUCCESS || outcome == Outcome.FAILED)
            drawPath(frame, color.copy(alpha = .3f + .4f * kotlin.math.abs(1 - 2 * t.value)), style = Stroke(6.dp.toPx()))
        drawPath(frame, color, style = Stroke(1.2.dp.toPx()))
    }
}

private fun DrawScope.arc(from: Offset, to: Offset, seed: Int, color: Color) {
    val r = Random(seed)
    val path = Path().apply { moveTo(from.x, from.y) }
    for (i in 1..9) {
        val p = from + (to - from) * (i / 9f)
        val j = if (i == 9) Offset.Zero else Offset(r.nextFloat() - .5f, r.nextFloat() - .5f) * 36.dp.toPx()
        path.lineTo(p.x + j.x, p.y + j.y)
    }
    drawPath(path, color.copy(alpha = .35f), style = Stroke(7.dp.toPx()))
    drawPath(path, color, style = Stroke(1.8.dp.toPx()))
}

/** Startup sequence: darkness, energy, collision, logo assembly, title, ready. */
@Composable
fun Intro(freezeAt: Float?, onDone: () -> Unit) {
    val p = remember { Animatable(freezeAt ?: 0f) }
    LaunchedEffect(Unit) {
        if (freezeAt == null) { p.animateTo(1f, tween(3600, easing = LinearEasing)); onDone() }
    }
    val logo = ImageBitmap.imageResource(R.drawable.logo)
    fun phase(v: Float, a: Float, b: Float) = ((v - a) / (b - a)).coerceIn(0f, 1f)
    val v = p.value
    Box(
        Modifier.fillMaxSize().background(Black.copy(alpha = 1f - phase(v, .93f, 1f)))
            .clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height * .38f)
            val seed = (v * 70).toInt()
            if (v > .08f && v < .5f) for (i in 0 until 5) {
                val a = i * 2 * PI / 5 + v * 3
                val reach = size.width * .55f * phase(v, .08f, .25f)
                arc(c, c + Offset(kotlin.math.cos(a).toFloat() * reach, sin(a).toFloat() * reach), seed + i, Purple)
            }
            val collide = phase(v, .24f, .40f)
            if (v > .24f && v < .48f) {
                arc(Offset(0f, c.y), Offset(c.x * collide, c.y), seed + 11, Blue)
                arc(Offset(size.width, c.y), Offset(size.width - (size.width - c.x) * collide, c.y), seed + 23, Red)
            }
            val flash = phase(v, .38f, .42f) * (1f - phase(v, .42f, .55f))
            if (flash > 0f) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = flash), Magenta.copy(alpha = flash * .6f), Color.Transparent), c, size.width * .7f), size.width * .7f, c)
            val build = phase(v, .42f, .64f)
            if (build > 0f && v < .99f) {
                val side = minOf(size.width * .42f, size.height * .22f)
                val origin = c - Offset(side / 2, side / 2 + 40.dp.toPx())
                val n = 4
                val r = Random(5)
                val ease = 1f - (1f - build) * (1f - build) * (1f - build)
                for (x in 0 until n) for (y in 0 until n) {
                    val scatter = Offset(r.nextFloat() - .5f, r.nextFloat() - .5f) * (size.width * 1.4f * (1f - ease))
                    val at = origin + Offset(x * side / n, y * side / n) + scatter
                    drawImage(
                        logo, IntOffset(x * logo.width / n, y * logo.height / n), IntSize(logo.width / n, logo.height / n),
                        IntOffset(at.x.toInt(), at.y.toInt()), IntSize((side / n).toInt() + 1, (side / n).toInt() + 1),
                        alpha = ease * (1f - phase(v, .93f, 1f)),
                    )
                }
                val eyes = phase(v, .64f, .72f)
                if (eyes > 0f) for (fx in listOf(.385f, .625f)) {
                    val e = origin + Offset(side * fx, side * .59f)
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = eyes), Magenta.copy(alpha = eyes * .7f), Color.Transparent), e, side * .13f), side * .13f, e, blendMode = BlendMode.Plus)
                }
            }
        }
        val name = phase(v, .68f, .84f)
        if (name > 0f && v < .95f) Column(Modifier.align(Alignment.Center).padding(top = 140.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // the lettering is uncovered behind a moving bar of light
            Column(
                Modifier.drawWithContent {
                    clipRect(right = size.width * name) { this@drawWithContent.drawContent() }
                    if (name < 1f) drawRect(Color.White, Offset(size.width * name - 2.dp.toPx(), 0f), Size(3.dp.toPx(), size.height))
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Title("ESP8266", listOf(Color.White, Color(0xFF8F8AAE), Color.White), 44)
                Title("FLASHER", listOf(Magenta, Color(0xFF8A1BE8), Magenta), 46)
            }
            if (v > .84f) Text("● System status: READY", color = Green, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        }
        TextButton(onDone, Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(12.dp)) { Text("Skip ›", fontSize = 16.sp) }
    }
}
