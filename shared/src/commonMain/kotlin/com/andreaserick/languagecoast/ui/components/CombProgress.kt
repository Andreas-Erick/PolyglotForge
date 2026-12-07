package com.andreaserick.languagecoast.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.andreaserick.languagecoast.ui.theme.Amber
import com.andreaserick.languagecoast.ui.theme.LocalLegacyDesign
import com.andreaserick.languagecoast.ui.theme.Sunlit
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.WaveLineColor

/**
 * The progress bar. In the Nordic design one thin continuous bar in the accent on a hairline track; in the
 * legacy design a comb of thin rounded bars, the filled ones warming into amber along the way. Read by screen
 * readers as an ordinary progress bar.
 *
 * @param progress From 0 to 1; a bar counts as filled once progress reaches its middle.
 * @param bars How many bars (legacy design only); fewer for a short span (a session of 8 cards), more for a long one (a level).
 * @param height The bars' height: about 16dp where the progress is the point of a card, 4dp as a quiet line.
 */
@Composable
fun CombProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    bars: Int = 30,
    height: Dp = 16.dp,
    empty: Color = TextPrimary.copy(alpha = 0.12f)
) {
    val clamped = progress.coerceIn(0f, 1f)
    if (!LocalLegacyDesign.current) {
        // The Nordic design: one thin, continuous bar instead of a comb of dots.
        Canvas(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f) }
        ) {
            val thickness = minOf(size.height, 5.dp.toPx())
            val top = (size.height - thickness) / 2f
            val radius = CornerRadius(thickness / 2f)
            drawRoundRect(color = WaveLineColor, topLeft = Offset(0f, top), size = Size(size.width, thickness), cornerRadius = radius)
            if (clamped > 0f) {
                // Even a sliver of progress shows as a dot, not as nothing.
                val width = maxOf(size.width * clamped, thickness)
                drawRoundRect(color = Sunlit, topLeft = Offset(0f, top), size = Size(width, thickness), cornerRadius = radius)
            }
        }
        return
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f) }
    ) {
        val count = bars.coerceAtLeast(1)
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
        val radius = CornerRadius(minOf(barWidth, size.height) / 2f)
        val filled = (clamped * count + 0.5f).toInt().coerceIn(0, count).let { if (clamped > 0f && it == 0) 1 else it }
        for (i in 0 until count) {
            val colour = if (i < filled) lerp(Sunlit, Amber, if (count == 1) 0f else i / (count - 1f)) else empty
            drawRoundRect(
                color = colour,
                topLeft = Offset(i * (barWidth + gap), 0f),
                size = Size(barWidth, size.height),
                cornerRadius = radius
            )
        }
    }
}
