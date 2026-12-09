package com.andreaserick.languagecoast.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How wide the window is, in the Material window size classes: a phone held upright is [Compact], a tablet held
 * upright or an unfolded phone [Medium], a tablet on its side or a desktop window [Expanded].
 */
enum class WidthClass {
    Compact, Medium, Expanded;

    companion object {
        fun of(width: Dp): WidthClass = when {
            width < 600.dp -> Compact
            width < 840.dp -> Medium
            else -> Expanded
        }
    }
}

/** The window's [WidthClass], provided at the root of the app. */
val LocalWidthClass = staticCompositionLocalOf { WidthClass.Compact }

/** Whether the screens have room for two columns side by side: a tablet on its side or a wide window. */
@Composable
fun isTwoColumn(): Boolean = LocalWidthClass.current == WidthClass.Expanded

/** The widest a screen of one column gets, so that lines of text stay easy to read. */
val ReadingWidth = 640.dp

/** The widest a screen with two columns ([TwoColumns], a grid of cards) gets. */
val WideWidth = 1120.dp

/** The space between the two columns of [TwoColumns]. */
val ColumnGap = 24.dp

/**
 * Two columns side by side where there is room for them ([isTwoColumn]), one after the other where there isn't.
 * Called inside a scrolling column, so on a tablet both columns scroll together as one page, and something
 * scrolled to by its position (Settings' sections) is found in either.
 *
 * @param firstWeight How much wider than the second the first column is: above 1 where the first holds the screen's
 *     focus (Today's session), so it isn't squeezed to the width of what sits beside it.
 */
@Composable
fun ColumnScope.TwoColumns(
    spacing: Dp,
    firstWeight: Float = 1f,
    first: @Composable ColumnScope.() -> Unit,
    second: @Composable ColumnScope.() -> Unit
) {
    if (isTwoColumn()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(ColumnGap),
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing), modifier = Modifier.weight(firstWeight), content = first)
            Column(verticalArrangement = Arrangement.spacedBy(spacing), modifier = Modifier.weight(1f), content = second)
        }
    } else {
        first()
        second()
    }
}

/**
 * Keeps [content] to [ReadingWidth] in the middle of a wide screen: a welcome or an empty state with one button
 * across it, which would otherwise stretch over the two columns' width.
 */
@Composable
fun ReadingColumn(content: @Composable () -> Unit) {
    Box(contentAlignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.widthIn(max = ReadingWidth).fillMaxSize()) { content() }
    }
}
