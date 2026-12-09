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

/**
 * The Nordic sky behind the top of every screen, in three layers: [drawNordicSkyBase] (the sky gradient and the
 * low sun or the night's glow), [drawNordicAurora] (bands of aurora, meant for a blurred layer of their own) and
 * [drawNordicRidges] (two mountain ridges fading into the ground). Drawn in a 390-unit-wide design space,
 * stretched to the screen's width; heights grow with the width only up to [MAX_SCALE], so a tablet gets a wider
 * range, not a taller one.
 */
private class SkySpace(width: Float, density: Float) {
    val sx = width / DESIGN_WIDTH
    // Heights scale like widths in dp terms, but no further than MAX_SCALE.
    val sy = minOf(sx / density, MAX_SCALE) * density
    val skyBottom = SKY_HEIGHT * sy
    fun at(x: Float, y: Float) = Offset(x * sx, y * sy)
}

/**
 * The sky gradient and the low sun (Snow) or the pale glow (Polar night), kept above the ridges' foot.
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
        if (!p.isDark) drawCircle(p.glowColor.copy(alpha = 0.9f), radius = 20f * space.sy, center = sunCenter)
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
            drawPath(path, color.copy(alpha = (0.16f * p.aurora * lift).coerceIn(0f, 1f)), style = Stroke(width = w, cap = StrokeCap.Round))
        }
    }
}

/** The far and near ridges, the near one fading into the ground so the sky has no hard bottom edge. */
internal fun DrawScope.drawNordicRidges(p: CoastPalette) {
    val space = SkySpace(size.width, density)
    val skyBottom = space.skyBottom
    drawPath(ridge(RIDGE_BACK, space::at, skyBottom), p.ridgeBack)
    drawPath(ridge(RIDGE_FRONT, space::at, skyBottom), p.ridgeFront)
    val fadeTop = 205f * space.sy
    drawRect(
        Brush.verticalGradient(listOf(p.ridgeFront.copy(alpha = 0f), p.oceanGround), startY = fadeTop, endY = skyBottom),
        topLeft = Offset(0f, fadeTop),
        size = Size(size.width, skyBottom - fadeTop)
    )
}

/** Where the sky ends and the ground begins, in pixels: stars stay above it. */
internal fun DrawScope.nordicSkyBottom(): Float = SkySpace(size.width, density).skyBottom

/** How far the aurora's blur reaches, in dp. */
internal const val AURORA_BLUR_DP = 16f

/** A ridge through [points], closed down to [bottom]. */
private fun ridge(points: List<Pair<Float, Float>>, at: (Float, Float) -> Offset, bottom: Float): Path = Path().apply {
    val first = at(points[0].first, points[0].second)
    moveTo(first.x, first.y)
    points.drop(1).forEach { (x, y) -> at(x, y).let { lineTo(it.x, it.y) } }
    val last = at(points.last().first, 0f)
    lineTo(last.x, bottom)
    lineTo(first.x, bottom)
    close()
}

private const val DESIGN_WIDTH = 390f
private const val MAX_SCALE = 1.4f
private const val SKY_HEIGHT = 250f

private val RIDGE_BACK = listOf(
    0f to 175f, 40f to 145f, 70f to 160f, 110f to 112f, 150f to 152f, 190f to 124f,
    230f to 148f, 275f to 98f, 320f to 142f, 360f to 120f, 390f to 138f
)
private val RIDGE_FRONT = listOf(
    0f to 200f, 50f to 172f, 95f to 188f, 140f to 164f, 185f to 190f,
    240f to 166f, 290f to 194f, 340f to 172f, 390f to 186f
)
// Start point, then control, control, end for each curve.
private val AURORA_GREEN = listOf(-30f to 110f, 50f to 50f, 120f to 120f, 200f to 70f, 280f to 20f, 330f to 30f, 420f to 90f)
private val AURORA_VIOLET = listOf(-30f to 80f, 70f to 40f, 140f to 90f, 230f to 50f, 320f to 10f, 360f to 20f, 420f to 50f)
private val AURORA_GREEN_COLOR = Color(0xFF5FE0B0)
private val AURORA_VIOLET_COLOR = Color(0xFF9B7BFF)
