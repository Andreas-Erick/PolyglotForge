package com.andreaserick.languagecoast.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.andreaserick.languagecoast.resources.Res
import com.andreaserick.languagecoast.resources.logo_mark
import com.andreaserick.languagecoast.resources.logo_mark_light
import com.andreaserick.languagecoast.ui.theme.SailCream
import com.andreaserick.languagecoast.ui.theme.SailRed
import com.andreaserick.languagecoast.ui.theme.WaveLineColor
import com.andreaserick.languagecoast.ui.theme.palette
import org.jetbrains.compose.resources.painterResource
import kotlin.math.sin

/** A short arrival for the original ship. Only the ship moves, and all drawing stops once it docks. */
@Composable
fun Harbor(modifier: Modifier = Modifier, centered: Boolean = false, content: @Composable BoxScope.() -> Unit = {}) {
    val p = palette
    val reduced = LocalReducedMotion.current
    val arrival = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) arrival.snapTo(1f)
        else arrival.animateTo(1f, tween(820, easing = FastOutSlowInEasing))
    }
    val dark = p.isDark
    val sky = if (dark) Color(0xFF103557) else Color(0xFFD6EFFA)
    val horizon = if (dark) Color(0xFF336681) else Color(0xFFFFE9BE)
    val sea = if (dark) Color(0xFF092537) else Color(0xFF246589)
    Box(modifier.fillMaxWidth().heightIn(min = if (centered) 158.dp else 136.dp).drawWithCache {
        val w = size.width
        val h = size.height
        val water = h - 29.dp.toPx()
        val x = if (centered) w / 2 else w - 70.dp.toPx()
        val light = Offset(x + (if (centered) 64.dp else 38.dp).toPx(), water - (if (centered) 84.dp else 76.dp).toPx())
        val glow = Brush.radialGradient(listOf(horizon, horizon.copy(alpha = 0f)), light, 138.dp.toPx())
        val sun = if (dark) Color(0xFFFFEDCC) else Color(0xFFFFC45C)
        fun swell(y: Float, rise: Float) = Path().apply {
            moveTo(0f, y)
            cubicTo(w * .25f, y - rise, w * .46f, y + rise, w * .7f, y)
            cubicTo(w * .82f, y - rise * .4f, w * .92f, y - rise * .4f, w, y)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        val distant = swell(water - 2.dp.toPx(), 19.dp.toPx())
        val middle = swell(water + 5.dp.toPx(), -16.dp.toPx())
        val near = swell(water + 17.dp.toPx(), 15.dp.toPx())
        val bird = Path().apply {
            moveTo(-7.dp.toPx(), -2.dp.toPx())
            quadraticTo(-3.dp.toPx(), -3.dp.toPx(), 0f, 1.dp.toPx())
            quadraticTo(3.dp.toPx(), -3.dp.toPx(), 7.dp.toPx(), -2.dp.toPx())
        }
        val glints = listOf(.07f, .22f, .4f, .55f, .65f, .86f, .93f)
        onDrawBehind {
            drawRect(sky)
            drawRect(glow)
            drawCircle(sun, (if (centered) 30.dp else 19.dp).toPx(), light)
            if (dark) {
                val cutout = light - Offset(7.dp.toPx(), 5.dp.toPx())
                val radius = (if (centered) 27.dp else 17.dp).toPx()
                drawCircle(sky, radius, cutout)
                drawCircle(glow, radius, cutout)
            }
            repeat(3) { i ->
                val origin = Offset(x - (if (centered) 80 else 51).dp.toPx() + i * 18.dp.toPx(),
                    water - (if (centered) 98 else 81).dp.toPx() - (if (i == 1) 7.dp else 0.dp).toPx())
                translate(origin.x, origin.y) {
                    drawPath(bird, if (dark) SailCream else sea, style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            drawPath(distant, if (p.ridgeBack.isSpecified) p.ridgeBack else Color(0xFF78B3CC))
            drawPath(middle, if (p.ridgeFront.isSpecified) p.ridgeFront else Color(0xFF47819D))
            drawPath(near, sea)
            glints.forEachIndexed { index, start ->
                val a = Offset(w * start, water + (10 + index * 7 % 17).dp.toPx())
                drawLine(Color.White.copy(alpha = .46f), a, a + Offset((6 + index % 4 * 3).dp.toPx(), 0f),
                    1.5.dp.toPx(), StrokeCap.Round)
            }
        }
    }) {
        Image(
            painterResource(if (dark) Res.drawable.logo_mark else Res.drawable.logo_mark_light),
            contentDescription = null,
            modifier = Modifier.align(if (centered) Alignment.BottomCenter else Alignment.BottomEnd)
                .padding(end = if (centered) 0.dp else 30.dp, bottom = 10.dp)
                .size(if (centered) 100.dp else 80.dp)
                .graphicsLayer {
                    val t = 1f - arrival.value
                    translationX = -20.dp.toPx() * t
                    translationY = 3.dp.toPx() * sin(t * 6.28f)
                    rotationZ = -4f * sin(t * 4.7f)
                }
        )
        content()
    }
}

/** Two offset rows of panels, taken from the longship's sail. */
@Composable
fun SailCheck(modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 35.dp, height = 14.dp)) {
        val cell = Size(size.width / 5, size.height / 2)
        repeat(10) { i ->
            drawRect(if (i % 2 == 0) SailRed else SailCream, Offset(i % 5 * cell.width, i / 5 * cell.height), cell)
        }
    }
}

@Composable
fun TicketSeam() {
    val line = WaveLineColor
    val paper = palette.oceanGround
    Spacer(Modifier.fillMaxWidth().height(20.dp).drawWithCache {
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        onDrawBehind {
            drawLine(line, Offset(12.dp.toPx(), center.y), Offset(size.width - 12.dp.toPx(), center.y),
                1.dp.toPx(), pathEffect = dash)
            for (x in listOf(0f, size.width)) {
                drawCircle(paper, 8.dp.toPx(), Offset(x, center.y))
                drawCircle(line, 8.dp.toPx(), Offset(x, center.y), style = Stroke(1.dp.toPx()))
            }
        }
    })
}
