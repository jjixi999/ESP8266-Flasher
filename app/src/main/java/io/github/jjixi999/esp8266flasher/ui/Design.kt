package io.github.jjixi999.esp8266flasher.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.jjixi999.esp8266flasher.data.Settings

val Black = Color(0xFF05030A)
val Panel = Color(0xE6100A1E)
val Purple = Color(0xFFB026FF)
val Magenta = Color(0xFFE04BFF)
val Blue = Color(0xFF1E7BFF)
val Red = Color(0xFFFF1F4B)
val Green = Color(0xFF22FF5A)
val Silver = Color(0xFFE6E4F0)

val LocalSettings = staticCompositionLocalOf { Settings() }
val Accent: Color @Composable get() = listOf(Purple, Blue, Red)[LocalSettings.current.accent.coerceIn(0, 2)]

@Composable
fun FlasherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent, secondary = Blue, error = Red, background = Black,
            surface = Color(0xFF120B22), onBackground = Silver, onSurface = Silver, onPrimary = Color.White,
        ),
        content = { CompositionLocalProvider(LocalContentColor provides Silver, content = content) },
    )
}

/** 0..1 looping value. Stops when motion is reduced or the app is not in the foreground. */
@Composable
fun loop(periodMs: Int): State<Float> {
    val s = LocalSettings.current
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (s.reducedMotion || s.animation <= 0.05f || !state.isAtLeast(Lifecycle.State.RESUMED)) {
        return remember { mutableFloatStateOf(0.25f) }
    }
    return rememberInfiniteTransition(label = "loop").animateFloat(
        0f, 1f, infiniteRepeatable(tween((periodMs / s.animation).toInt(), easing = LinearEasing)), label = "v",
    )
}

fun DrawScope.circuit(phase: Float, color: Color) {
    val step = 56.dp.toPx()
    var y = step / 2
    var row = 0
    while (y < size.height) {
        val bend = size.width * (0.2f + (row * 37 % 50) / 100f)
        val path = Path().apply { moveTo(0f, y); lineTo(bend, y); lineTo(bend + 18.dp.toPx(), y + 18.dp.toPx()); lineTo(size.width, y + 18.dp.toPx()) }
        drawPath(path, color.copy(alpha = 0.08f), style = Stroke(1.dp.toPx()))
        val x = ((phase + row * 0.29f) % 1f) * size.width
        val dotY = if (x < bend) y else if (x > bend + 18.dp.toPx()) y + 18.dp.toPx() else y + x - bend
        drawCircle(color.copy(alpha = 0.55f), 2.dp.toPx(), Offset(x, dotY))
        y += step
        row++
    }
}

/** Angular panel with a spark of energy travelling around its border. */
@Composable
fun Modifier.neon(active: Boolean = false, color: Color = Accent, cut: Int = 14): Modifier {
    val t = loop(if (active) 2200 else 5200)
    val shape = CutCornerShape(cut.dp)
    return this
        .background(Panel, shape)
        .background(if (active) color.copy(alpha = 0.18f) else Color.Transparent, shape)
        .drawWithCache {
            val outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
            val measure = PathMeasure().apply { setPath(outline, true) }
            val spark = Path()
            onDrawWithContent {
                drawContent()
                drawPath(outline, color.copy(alpha = 0.22f), style = Stroke((if (active) 7 else 4).dp.toPx()))
                drawPath(outline, color.copy(alpha = if (active) 1f else 0.65f), style = Stroke((if (active) 2f else 1.2f).dp.toPx()))
                val length = measure.length
                val run = length * 0.16f
                val from = t.value * length
                spark.reset()
                measure.getSegment(from, minOf(length, from + run), spark, true)
                if (from + run > length) measure.getSegment(0f, from + run - length, spark, true)
                drawPath(spark, if (active) Color.White else Magenta, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
}

@Composable
fun NeonPanel(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().neon().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Silver)
        content()
    }
}

@Composable
fun NeonButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, color: Color = Accent, big: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val useHaptics = LocalSettings.current.haptics
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, label = "press")
    val shape = CutCornerShape(if (big) 26.dp else 10.dp)
    val c = if (enabled) color else Color(0xFF55506A)
    Box(
        modifier.scale(scale)
            .background(Brush.verticalGradient(listOf(c.copy(.65f), c.copy(.2f))), shape)
            .border(if (big) 3.dp else 1.dp, Brush.horizontalGradient(listOf(Blue, c, Magenta, c, Red)), shape)
            .clickable(source, ripple(), enabled, role = Role.Button) {
                if (useHaptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .heightIn(min = if (big) 72.dp else 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) Color.White else Color.LightGray, fontSize = if (big) 26.sp else 15.sp,
            fontWeight = if (big) FontWeight.Black else FontWeight.Medium)
    }
}

@Composable
fun InfoRow(label: String, value: String?) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(0.42f), color = Color(0xFFA79FC4), fontSize = 14.sp)
        Text(value ?: "Unavailable", Modifier.weight(0.58f), fontSize = 14.sp)
    }
}
