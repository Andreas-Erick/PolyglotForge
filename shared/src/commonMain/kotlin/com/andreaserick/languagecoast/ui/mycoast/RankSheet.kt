package com.andreaserick.languagecoast.ui.mycoast

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andreaserick.languagecoast.data.Rank
import com.andreaserick.languagecoast.data.rankProgress
import com.andreaserick.languagecoast.ui.components.CombProgress
import com.andreaserick.languagecoast.ui.components.RankMedal
import com.andreaserick.languagecoast.ui.components.plural
import com.andreaserick.languagecoast.ui.theme.AccentControl
import com.andreaserick.languagecoast.ui.theme.CardEdge
import com.andreaserick.languagecoast.ui.theme.SunlitText
import com.andreaserick.languagecoast.ui.theme.SurfaceRaised
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary
import com.andreaserick.languagecoast.ui.theme.tabular

/**
 * Every rank, from Spark to Polyglot: the user's own at the top with its motto and the way to the next, then
 * the whole ladder, the earned ranks in colour and the rest in grey with how far away they are.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RankSheet(streak: Int, bestStreak: Int, onDismiss: () -> Unit) {
    val progress = rankProgress(streak, bestStreak)
    val earned = progress.earned
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp)
        ) {
            RankMedal(rank = earned ?: Rank.Spark, size = 176.dp, locked = earned == null)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = if (earned != null) "RANK ${earned.numeral} · ${earned.span.uppercase()}" else "NO RANK YET",
                style = MaterialTheme.typography.labelMedium,
                color = SunlitText
            )
            Text(
                text = earned?.title ?: "Your first rank is a day away",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = earned?.motto ?: "Finish a session today and Spark is yours.",
                style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                color = TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp)
            )
            val next = progress.next
            if (next != null) {
                Spacer(modifier = Modifier.height(18.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Next: ${next.title}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text("${plural(progress.daysToGo, "day")} to go", style = MaterialTheme.typography.bodyMedium.tabular, color = TextSecondary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                CombProgress(progress = progress.progress, height = 6.dp)
                if (earned != null && streak < earned.days) {
                    Text(
                        "Your rank stays. A new streak counts towards ${next.title}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            Text("All ranks", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth().semantics { heading() })
            Spacer(modifier = Modifier.height(10.dp))
            Rank.entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    row.forEach { rank -> RankTile(rank, streak, bestStreak, current = rank == earned, modifier = Modifier.weight(1f)) }
                    repeat(3 - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** One rank on the ladder: its medal, name, the streak it takes, and where the user stands with it. */
@Composable
private fun RankTile(rank: Rank, streak: Int, bestStreak: Int, current: Boolean, modifier: Modifier = Modifier) {
    val best = maxOf(streak, bestStreak)
    val earned = best >= rank.days
    val shape = MaterialTheme.shapes.large
    Surface(
        color = SurfaceRaised,
        contentColor = TextPrimary,
        shape = shape,
        modifier = modifier.border(BorderStroke(if (current) 1.5.dp else 1.dp, if (current) AccentControl else CardEdge), shape)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp)) {
            RankMedal(rank = rank, size = 88.dp, locked = !earned, animated = current)
            Spacer(modifier = Modifier.height(6.dp))
            // A tile is about 88dp of text wide on a phone, too narrow for "Cartographer" or "1095 days to go" at full size.
            val titleStyle = MaterialTheme.typography.titleSmall
            Text(
                rank.title,
                style = titleStyle,
                color = if (earned) TextPrimary else TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = titleStyle.fontSize),
                overflow = TextOverflow.Ellipsis
            )
            val noteStyle = MaterialTheme.typography.bodySmall.tabular
            Text(
                text = when {
                    current -> "Your rank"
                    earned -> "Earned"
                    else -> "${plural(rank.days - streak, "day")} to go"
                },
                style = noteStyle,
                color = if (current) SunlitText else TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = noteStyle.fontSize),
                overflow = TextOverflow.Ellipsis
            )
            Text(rank.span, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
    }
}
