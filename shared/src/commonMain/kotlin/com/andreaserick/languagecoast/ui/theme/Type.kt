package com.andreaserick.languagecoast.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.andreaserick.languagecoast.resources.Res
import com.andreaserick.languagecoast.resources.nunito
import com.andreaserick.languagecoast.resources.onest
import org.jetbrains.compose.resources.Font

/** Onest (SIL Open Font License, see docs/licenses); a single variable font file covers every weight. */
@Composable
private fun onest() = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map { weight ->
        Font(Res.font.onest, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    }
)

/**
 * The app's type scale, all in Onest: bold display headings, text regular or medium, labels medium
 * to semibold. Scripts Onest doesn't cover (Arabic, Chinese and so on) fall back to the platform's font, so a
 * card in any language still shows.
 *
 * Screens should use these styles rather than their own font sizes, which is what keeps the app consistent.
 */
@Composable
fun coastTypography(): Typography {
    val family = onest()

    fun style(size: Int, lineHeight: Int, weight: FontWeight, letterSpacing: TextUnit = 0.sp) = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        letterSpacing = letterSpacing
    )

    return Typography(
        displayLarge = style(52, 56, FontWeight.ExtraBold, (-1).sp),
        displayMedium = style(44, 48, FontWeight.ExtraBold, (-0.8).sp),
        displaySmall = style(36, 40, FontWeight.ExtraBold, (-0.6).sp),
        // Display sizes are tracked in to about -0.025em, so big headlines read set, not loose.
        headlineLarge = style(35, 40, FontWeight.ExtraBold, (-1.1).sp),
        headlineMedium = style(27, 32, FontWeight.ExtraBold, (-0.6).sp),
        headlineSmall = style(23, 28, FontWeight.ExtraBold, (-0.2).sp),
        titleLarge = style(20, 26, FontWeight.Bold, (-0.1).sp),
        titleMedium = style(17, 23, FontWeight.Bold),
        titleSmall = style(15, 20, FontWeight.Bold),
        bodyLarge = style(16, 24, FontWeight.Normal),
        bodyMedium = style(14, 20, FontWeight.Normal),
        bodySmall = style(13, 18, FontWeight.Normal),
        labelLarge = style(16, 22, FontWeight.SemiBold),
        labelMedium = style(14, 20, FontWeight.Medium),
        labelSmall = style(12, 16, FontWeight.Medium)
    )
}

/**
 * Enables tabular numerals (`tnum`) for figures that change in place (counters, timers, download progress), so
 * they never jitter. Only for those: in Onest a tabular "1" is as wide as an "8", so a static "12" or "61%" set
 * this way reads as "1 2" or "6 1 %".
 */
val TextStyle.tabular: TextStyle
    get() = copy(fontFeatureSettings = "tnum")

/** Nunito (SIL Open Font License, see docs/licenses), the font from before Polyglot Studio. */
@Composable
private fun nunito() = FontFamily(
    listOf(FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map { weight ->
        Font(Res.font.nunito, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    }
)

/** The type scale of the legacy design: all in Nunito, rounded and heavy, as the app was before Polyglot Studio. */
@Composable
fun legacyTypography(): Typography {
    val family = nunito()

    fun style(size: Int, lineHeight: Int, weight: FontWeight, letterSpacing: TextUnit = 0.sp) = TextStyle(
        fontFamily = family,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        fontWeight = weight,
        letterSpacing = letterSpacing
    )

    return Typography(
        displayLarge = style(48, 56, FontWeight.ExtraBold, (-0.5).sp),
        displayMedium = style(40, 48, FontWeight.ExtraBold, (-0.5).sp),
        displaySmall = style(34, 42, FontWeight.ExtraBold, (-0.3).sp),
        headlineLarge = style(30, 38, FontWeight.ExtraBold, (-0.3).sp),
        headlineMedium = style(26, 32, FontWeight.ExtraBold, (-0.3).sp),
        headlineSmall = style(22, 28, FontWeight.ExtraBold),
        titleLarge = style(20, 26, FontWeight.ExtraBold),
        titleMedium = style(17, 23, FontWeight.ExtraBold),
        titleSmall = style(15, 20, FontWeight.Bold),
        bodyLarge = style(16, 24, FontWeight.Medium),
        bodyMedium = style(14, 20, FontWeight.SemiBold),
        bodySmall = style(13, 18, FontWeight.SemiBold),
        labelLarge = style(16, 22, FontWeight.ExtraBold),
        labelMedium = style(14, 20, FontWeight.Bold),
        labelSmall = style(12, 16, FontWeight.Bold)
    )
}
