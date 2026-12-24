package com.andreaserick.languagecoast.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import com.andreaserick.languagecoast.ui.theme.CoastPalette
import kotlin.math.PI
import kotlin.math.sin

/** A soft wash behind the controls. Keep the more detailed seascape inside the pass. */
private class SkySpace(width: Float, density: Float) {
    val sx = width / DESIGN_WIDTH
    // Heights scale like widths in dp terms, but no further than MAX_SCALE.
    val sy = minOf(sx / density, MAX_SCALE) * density
    val skyBottom = SKY_HEIGHT * sy
    fun at(x: Float, y: Float) = Offset(x * sx, y * sy)
}

/**
 * The sky gradient fades smoothly into the paper behind the list.
 *
 * @param lift How bright the sky's light is (see [AuroraLift]): the glow fades below 1 and swells above it.
 */
internal fun DrawScope.drawNordicSkyBase(p: CoastPalette, lift: Float = 1f) {
    val space = SkySpace(size.width, density)
    val skyBottom = space.skyBottom
    drawRect(Brush.verticalGradient(listOf(p.oceanSurface, p.oceanGround), startY = 0f, endY = skyBottom), size = Size(size.width, skyBottom))
    clipRect(bottom = skyBottom) {
        val sunCenter = space.at(300f, 132f)
        val glowRadius = 168f * space.sy * (1f + 0.3f * (lift - 1f).coerceAtLeast(0f))
        val glow = p.glowColor.copy(alpha = (p.glowColor.alpha * lift).coerceIn(0f, 1f))
        drawCircle(
            brush = Brush.radialGradient(listOf(glow, Color.Transparent), center = sunCenter, radius = glowRadius),
            radius = glowRadius,
            center = sunCenter
        )
        drawRect(Brush.verticalGradient(
            listOf(p.oceanGround.copy(alpha = 0f), p.oceanGround),
            startY = skyBottom * .6f, endY = skyBottom
        ))
    }
}

/**
 * Two bands of aurora, green and violet, as wide soft strokes. Drawn into a blurred layer they become curtains
 * of light; where the platform can't blur (Android before 12), the strokes' layers still soften their edges.
 *
 * @param drift From 0 to 1, slowly: how far along their sway the bands are (0 holds them still).
 * @param lift How bright the bands are (see [AuroraLift]): 1 as usual, quieter while studying, and above 1 for the
 *     flare at a session's end, when they also rise a little.
 */
internal fun DrawScope.drawNordicAurora(p: CoastPalette, drift: Float, lift: Float = 1f) {
    if (p.aurora <= 0f) return
    val space = SkySpace(size.width, density)
    val sway = sin(drift * 2 * PI).toFloat()
    fun band(points: List<Pair<Float, Float>>, dx: Float, dy: Float): Path = Path().apply {
        val start = space.at(points[0].first + dx, points[0].second + dy)
        moveTo(start.x, start.y)
        var i = 1
        while (i + 2 < points.size) {
            val c1 = space.at(points[i].first + dx, points[i].second + dy)
            val c2 = space.at(points[i + 1].first + dx, points[i + 1].second + dy)
            val end = space.at(points[i + 2].first + dx, points[i + 2].second + dy)
            cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
            i += 3
        }
    }
    val rise = 14f * (lift - 1f).coerceAtLeast(0f)
    val green = band(AURORA_GREEN, -14f * sway, 6f * sway - rise)
    val violet = band(AURORA_VIOLET, 12f * sway, 4f * sway - rise)
    for ((path, color, width) in listOf(Triple(violet, AURORA_VIOLET_COLOR, 18f), Triple(green, AURORA_GREEN_COLOR, 26f))) {
        for (layer in 0 until 3) {
            val w = width * (1.6f - layer * 0.4f) * space.sy
            drawPath(path, color.copy(alpha = (0.06f * p.aurora * lift).coerceIn(0f, 1f)), style = Stroke(width = w, cap = StrokeCap.Round))
        }
    }
}

/** Where the sky ends and the ground begins, in pixels: stars stay above it. */
internal fun DrawScope.nordicSkyBottom(): Float = SkySpace(size.width, density).skyBottom

/** How far the aurora's blur reaches, in dp. */
internal const val AURORA_BLUR_DP = 16f

private const val DESIGN_WIDTH = 390f
private const val MAX_SCALE = 1.4f
private const val SKY_HEIGHT = 250f

// Start point, then control, control, end for each curve.
private val AURORA_GREEN = listOf(-30f to 110f, 50f to 50f, 120f to 120f, 200f to 70f, 280f to 20f, 330f to 30f, 420f to 90f)
private val AURORA_VIOLET = listOf(-30f to 80f, 70f to 40f, 140f to 90f, 230f to 50f, 320f to 10f, 360f to 20f, 420f to 50f)
private val AURORA_GREEN_COLOR = Color(0xFF5FE0B0)
private val AURORA_VIOLET_COLOR = Color(0xFF9B7BFF)
