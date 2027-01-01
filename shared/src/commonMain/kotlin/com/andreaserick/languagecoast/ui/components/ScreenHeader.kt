package com.andreaserick.languagecoast.ui.components

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.unit.sp
import com.andreaserick.languagecoast.ui.theme.OceanGround
import com.andreaserick.languagecoast.ui.theme.OceanSurface
import com.andreaserick.languagecoast.ui.theme.palette
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary

/** Keeps the title and actions together, leaving the full width for longer subtitles. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Column(modifier.fillMaxWidth().padding(top = if (onBack == null) 16.dp else 4.dp, bottom = 12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .padding(start = if (onBack == null) ScreenMargin else 4.dp, end = 8.dp)
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
            }
            val titleStyle = if (onBack == null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall
            Text(
                title,
                style = titleStyle,
                color = TextPrimary,
                // A tab's title is one word: beside its actions on a narrow phone it shrinks rather than breaks.
                maxLines = if (onBack == null) 1 else 2,
                autoSize = if (onBack == null) TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = titleStyle.fontSize) else null,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            actions()
        }
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary,
                modifier = Modifier.padding(horizontal = ScreenMargin))
        }
    }
}

/**
 * The app background: the palette's ground with a soft glow of light in the top right corner (and, for a
 * palette with stars, a field of them that thins out down the screen). Enough depth for the glass surfaces
 * to show, not enough to compete with them.
 */
@Composable
fun OceanBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val p = palette
    if (p.ridgeBack.isSpecified && p.ridgeFront.isSpecified) {
        // The Nordic sky: ground below, sky, sunlight or aurora across the top. The aurora sways slowly,
        // unless the phone asks for less motion.
        val swaying = p.aurora > 0f && !LocalReducedMotion.current
        // Read only while drawing, so the sway redraws the sky without recomposing the screen.
        val drift = if (swaying) {
            rememberInfiniteTransition(label = "aurora").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(AURORA_CYCLE_MILLIS, easing = LinearEasing)),
                label = "aurora drift"
            )
        } else null
        Box(modifier = modifier.fillMaxSize().background(OceanGround)) {
            // The lift is read while drawing, so a change of it redraws the sky without recomposing the screen.
            Spacer(modifier = Modifier.matchParentSize().drawBehind { drawNordicSkyBase(p, AuroraLift.strength.floatValue) })
            if (p.aurora > 0f) {
                Spacer(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            val radius = AURORA_BLUR_DP.dp.toPx()
                            renderEffect = BlurEffect(radius, radius, TileMode.Decal)
                        }
                        .drawBehind { drawNordicAurora(p, drift?.value ?: 0f, AuroraLift.strength.floatValue) }
                )
            }
            Spacer(
                modifier = Modifier.matchParentSize().drawBehind {
                    if (p.stars > 0f) clipRect(bottom = nordicSkyBottom()) { drawStars(p.stars, p.starColor) }
                }
            )
            content()
        }
        return
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(OceanSurface, OceanGround)))
            .drawBehind {
                // Aurora's soft glow: one pool of rose light just past the top right corner, gone by mid-screen.
                val center = Offset(size.width * 0.88f, -size.width * 0.08f)
                val radius = size.width * 0.95f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.glowColor, palette.glowColor.copy(alpha = palette.glowColor.alpha * 0.35f), Color.Transparent),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )
                val stars = palette.stars
                if (stars > 0f) drawStars(stars, palette.starColor)
            },
        content = content
    )
}

/**
 * One star of the night background, in fractions of the screen's width and of the top part of its height,
 * with its size in dp and how bright it is. Fixed, so the sky looks the same on every screen and every start.
 */
private class Star(val x: Float, val y: Float, val radius: Float, val brightness: Float)

/** The night sky: about seventy small stars and a handful of brighter ones with a soft halo. */
private val NIGHT_SKY: List<Star> = run {
    val random = kotlin.random.Random(1987)
    List(72) { i ->
        val bright = i % 12 == 0
        // More stars high up than low down: y is weighted towards the top.
        val y = random.nextFloat().let { it * it }
        Star(
            x = random.nextFloat(),
            y = y,
            radius = if (bright) 1.5f + random.nextFloat() * 0.6f else 0.5f + random.nextFloat() * 0.7f,
            brightness = if (bright) 0.85f else 0.25f + random.nextFloat() * 0.45f
        )
    }
}

/** How far down the screen the stars reach, as a fraction of its height. */
private const val STAR_DEPTH = 0.62f

/** One slow sway of the aurora, there and back. */
private const val AURORA_CYCLE_MILLIS = 20_000

/** Draws [NIGHT_SKY] in [starColor] at [strength] (0 to 1), fading out towards the bottom of the starry part. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStars(strength: Float, starColor: Color) {
    for (star in NIGHT_SKY) {
        val fade = 1f - star.y
        val alpha = (star.brightness * fade * strength).coerceIn(0f, 1f)
        if (alpha < 0.02f) continue
        val center = Offset(star.x * size.width, star.y * size.height * STAR_DEPTH)
        val radius = star.radius.dp.toPx()
        if (star.radius > 1.4f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(starColor.copy(alpha = alpha * 0.35f), Color.Transparent),
                    center = center,
                    radius = radius * 5f
                ),
                radius = radius * 5f,
                center = center
            )
        }
        drawCircle(color = starColor.copy(alpha = alpha), radius = radius, center = center)
    }
}
