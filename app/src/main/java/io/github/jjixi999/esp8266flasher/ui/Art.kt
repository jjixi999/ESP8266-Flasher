package io.github.jjixi999.esp8266flasher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.sin

/* Original vector artwork drawn for this project (MIT, see LICENSE). */

private fun DrawScope.poly(vararg p: Float): Path = Path().apply {
    moveTo(p[0] * size.width, p[1] * size.height)
    var i = 2
    while (i < p.size) { lineTo(p[i] * size.width, p[i + 1] * size.height); i += 2 }
    close()
}

private fun DrawScope.plate(color: Color, edge: Color, vararg p: Float) {
    val path = poly(*p)
    drawPath(path, Brush.verticalGradient(listOf(color, Color(0xFF0B0718))))
    drawPath(path, edge, style = Stroke(size.minDimension * 0.012f))
}

/** Sentinel mascot: visor glow pulses and the head sways. */
@Composable
fun Mascot(modifier: Modifier) {
    val t by loop(4000)
    Canvas(modifier.semantics { contentDescription = "Robot mascot" }) {
        val glow = 0.6f + 0.4f * sin(t * 4 * PI).toFloat()
        val steel = Color(0xFF3B2477)
        plate(steel, Blue, .02f, .98f, .12f, .66f, .34f, .60f, .40f, .72f, .30f, .98f)
        plate(Color(0xFF6B1738), Red, .98f, .98f, .88f, .66f, .66f, .60f, .60f, .72f, .70f, .98f)
        plate(steel, Purple, .30f, .98f, .28f, .70f, .50f, .62f, .72f, .70f, .70f, .98f)
        drawCircle(Magenta.copy(alpha = glow), size.minDimension * .055f, Offset(size.width * .5f, size.height * .80f))
        translate(left = sin(t * 2 * PI).toFloat() * size.width * .012f) {
            plate(steel, Blue, .27f, .34f, .18f, .08f, .36f, .26f)
            plate(steel, Red, .73f, .34f, .82f, .08f, .64f, .26f)
            plate(Color(0xFF4A2B95), Purple, .28f, .28f, .40f, .14f, .60f, .14f, .72f, .28f, .68f, .52f, .56f, .62f, .44f, .62f, .32f, .52f)
            plate(Color(0xFF2A1A55), Magenta, .46f, .10f, .54f, .10f, .56f, .30f, .50f, .36f, .44f, .30f)
            drawPath(poly(.33f, .36f, .47f, .40f, .45f, .44f, .35f, .42f), Magenta.copy(alpha = glow))
            drawPath(poly(.67f, .36f, .53f, .40f, .55f, .44f, .65f, .42f), Magenta.copy(alpha = glow))
            plate(Color(0xFF8A86A8), Silver, .40f, .48f, .60f, .48f, .55f, .58f, .45f, .58f)
        }
    }
}

/** Angular helmet logo with a gentle pulse. */
@Composable
fun Logo(modifier: Modifier) {
    val t by loop(2600)
    Canvas(modifier.semantics { contentDescription = "ESP8266 Flasher logo" }) {
        val k = 0.96f + 0.04f * sin(t * 2 * PI).toFloat()
        scale(k) {
            plate(Purple, Magenta, .04f, .12f, .30f, .34f, .28f, .76f, .12f, .56f)
            plate(Purple, Magenta, .96f, .12f, .70f, .34f, .72f, .76f, .88f, .56f)
            plate(Purple, Magenta, .28f, .30f, .50f, .18f, .72f, .30f, .66f, .72f, .50f, .94f, .34f, .72f)
            drawPath(poly(.36f, .46f, .47f, .52f, .38f, .56f), Color.White)
            drawPath(poly(.64f, .46f, .53f, .52f, .62f, .56f), Color.White)
        }
    }
}

enum class Glyph { USB, CHIP, BOLT, HOME, INFO, GEAR }

@Composable
fun GlyphIcon(glyph: Glyph, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val s = Stroke(w * .08f, cap = StrokeCap.Round)
        fun line(a: Float, b: Float, c: Float, d: Float) = drawLine(color, Offset(a * w, b * h), Offset(c * w, d * h), s.width, s.cap)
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
        }
    }
}
