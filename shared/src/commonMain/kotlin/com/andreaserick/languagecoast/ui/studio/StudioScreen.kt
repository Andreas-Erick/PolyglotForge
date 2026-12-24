package com.andreaserick.languagecoast.ui.studio

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.andreaserick.languagecoast.data.Languages
import com.andreaserick.languagecoast.data.Level
import com.andreaserick.languagecoast.ui.components.CoastButton
import com.andreaserick.languagecoast.ui.components.ContentCard
import com.andreaserick.languagecoast.ui.components.EmptyState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import com.andreaserick.languagecoast.ui.theme.SailCream
import com.andreaserick.languagecoast.ui.theme.SailRed
import com.andreaserick.languagecoast.ui.components.ScreenHeader
import com.andreaserick.languagecoast.ui.components.ScreenMargin
import com.andreaserick.languagecoast.ui.components.SegmentedSwitch
import com.andreaserick.languagecoast.ui.components.coastChipBorder
import com.andreaserick.languagecoast.ui.components.coastChipColors
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary
import org.koin.compose.viewmodel.koinViewModel

/**
 * The Studio tab: a language and a level, then a studio to use them in.
 *
 * @param onOpen Opens a studio on a language at a level.
 * @param onOpenSettings Opens Settings at the AI providers, for when none is set up.
 * @param onAddLanguage Opens Today, where a language is added, for a learner without one.
 */
@Composable
fun StudioScreen(
    onOpen: (studio: Studio, coastId: Int, coastName: String, level: Level) -> Unit,
    onOpenSettings: () -> Unit,
    onAddLanguage: () -> Unit,
    viewModel: StudioViewModel = koinViewModel()
) {
    val uiState = viewModel.uiState
    // A provider set up in Settings meanwhile counts as soon as the tab is back.
    LaunchedEffect(Unit) { viewModel.refreshAi() }

    if (!uiState.isLoading && uiState.coasts.isEmpty()) {
        EmptyState(
            icon = Icons.Default.Translate,
            title = "No language yet",
            body = "Add a language on Today, and you can talk, write and read in it here."
        ) {
            CoastButton(onClick = onAddLanguage) { Text("Add a language") }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(title = "Studio", subtitle = "Practice with the words you’ve learned.")

        if (uiState.coasts.size > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = ScreenMargin)
            ) {
                uiState.coasts.forEach { summary ->
                    val selected = summary.coast.coastId == uiState.selectedCoastId
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.selectCoast(summary.coast.coastId) },
                        label = { Text("${Languages.byName(summary.coast.language)?.flag ?: "🌍"}  ${summary.coast.displayName}") },
                        colors = coastChipColors(),
                        border = coastChipBorder(enabled = true, selected = selected)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        Column(modifier = Modifier.padding(horizontal = ScreenMargin)) {
            Text("Level", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            // Six levels fit as codes; the one picked is named in full under them.
            SegmentedSwitch(
                options = Level.entries.map { it.label },
                selectedIndex = uiState.level.ordinal,
                onSelect = { viewModel.selectLevel(Level.entries[it]) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(uiState.level.shortLabel, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(
                "${uiState.level.can} You can change levels at any time.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = ScreenMargin).padding(bottom = 24.dp)) {
            uiState.aiProblem?.let { problem ->
                ContentCard {
                    Text("Set up Studio", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(problem, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Spacer(modifier = Modifier.height(12.dp))
                    CoastButton(onClick = onOpenSettings) { Text("Open settings") }
                }
            }
            val coast = uiState.selectedCoast?.coast
            val ready = coast != null && uiState.aiProblem == null
            // Practice sheets are drawn as PDFs, which only the Android app can do.
            val modes = Studio.entries.filter { it != Studio.PracticeSheets || uiState.canPrintSheets }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth < 308.dp || LocalDensity.current.fontScale > 1.2f) 1 else 2
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    modes.chunked(columns).forEach { pair ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                        ) {
                            pair.forEach { studio ->
                                StudioCard(
                                    studio = studio,
                                    enabled = ready,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    onClick = { if (coast != null) onOpen(studio, coast.coastId, coast.displayName, uiState.level) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The studios, in the order the tab shows them. */
enum class Studio(val title: String, val description: String, val icon: ImageVector) {
    Conversation("Conversation", "Role-play a scene with AI feedback.", Icons.AutoMirrored.Filled.Chat),
    Writing("Writing", "Write a journal entry and get corrections.", Icons.Default.Edit),
    Reading("Reading", "Read a story or paste your own text.", Icons.AutoMirrored.Filled.MenuBook),
    PracticeSheets("Practice sheets", "Print exercises based on your cards.", Icons.Default.PictureAsPdf)
}

@Composable
private fun StudioCard(studio: Studio, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = when (studio) {
        Studio.Conversation -> Color(0xFFBDE4F9)
        Studio.Writing -> SailCream
        Studio.Reading -> Color(0xFFBFEADA)
        Studio.PracticeSheets -> Color(0xFFFFD6D9)
    }
    ContentCard(modifier = modifier, onClick = if (enabled) onClick else null, onClickLabel = "open ${studio.title}") {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.size(42.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                Icon(studio.icon, contentDescription = null,
                    tint = if (studio == Studio.PracticeSheets) SailRed else Color(0xFF103557))
            }
            if (enabled) {
                Spacer(Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(studio.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Spacer(Modifier.height(4.dp))
        Text(studio.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}
