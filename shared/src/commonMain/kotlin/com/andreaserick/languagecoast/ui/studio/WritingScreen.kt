package com.andreaserick.languagecoast.ui.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.andreaserick.languagecoast.data.JOURNAL_ENTRY_LIMIT
import com.andreaserick.languagecoast.data.JournalEntry
import com.andreaserick.languagecoast.data.Languages
import com.andreaserick.languagecoast.data.StudioIsland
import com.andreaserick.languagecoast.data.studioCardKey
import com.andreaserick.languagecoast.ui.components.CoastButton
import com.andreaserick.languagecoast.ui.components.CoastSecondaryButton
import com.andreaserick.languagecoast.ui.components.CoastTextField
import com.andreaserick.languagecoast.ui.components.ContentCard
import com.andreaserick.languagecoast.ui.components.EmptyState
import com.andreaserick.languagecoast.ui.components.LocalUndoMessenger
import com.andreaserick.languagecoast.ui.components.Pill
import com.andreaserick.languagecoast.ui.components.PlatformBackHandler
import com.andreaserick.languagecoast.ui.components.ScreenHeader
import com.andreaserick.languagecoast.ui.components.ScreenMargin
import com.andreaserick.languagecoast.ui.components.TooltipIconButton
import com.andreaserick.languagecoast.ui.components.dayOfWeekName
import com.andreaserick.languagecoast.ui.components.inLanguage
import com.andreaserick.languagecoast.ui.components.plural
import com.andreaserick.languagecoast.ui.theme.CoralText
import com.andreaserick.languagecoast.ui.theme.Seafoam
import com.andreaserick.languagecoast.ui.theme.SurfaceRaised
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary
import com.andreaserick.languagecoast.ui.theme.tabular
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import org.koin.compose.viewmodel.koinViewModel

/** Writing Studio: write an entry, get it back corrected, and keep the mistakes as cards. */
@Composable
fun WritingScreen(onNavigateBack: () -> Unit, viewModel: WritingViewModel = koinViewModel()) {
    val uiState = viewModel.uiState
    val setup = uiState.setup
    if (uiState.isMissing) {
        EmptyState(icon = Icons.Default.Refresh, title = "This language is gone", body = "It was deleted. Pick another in the Studio.") {
            CoastButton(onClick = onNavigateBack) { Text("Back to the Studio") }
        }
        return
    }
    if (setup == null) return
    val subtitle = "${Languages.byName(setup.targetLanguage)?.flag ?: "🌍"} ${setup.targetLanguage} · ${setup.level.shortLabel}"
    val open = uiState.openEntry
    if (open != null) {
        PlatformBackHandler { viewModel.close() }
        EntryView(open, uiState, setup.targetLanguage, setup.nativeLanguage, viewModel)
    } else {
        Journal(uiState, subtitle, setup.targetLanguage, onNavigateBack, viewModel)
    }
}

@Composable
private fun Journal(uiState: WritingUiState, subtitle: String, language: String, onNavigateBack: () -> Unit, viewModel: WritingViewModel) {
    val undo = LocalUndoMessenger.current
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "header") { ScreenHeader(title = "Writing", subtitle = subtitle, onBack = onNavigateBack) }
        item(key = "write") {
            ContentCard(modifier = Modifier.padding(horizontal = ScreenMargin)) {
                val prompt = uiState.prompt
                Text(if (prompt != null) "Write about" else "Write about anything", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                if (prompt != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(prompt, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                // Wraps when both don't fit; pulled back by the buttons' own padding, so their text lines up with the prompt.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.offset(x = (-12).dp)) {
                    TextButton(onClick = { viewModel.nextPrompt() }) { Text(if (prompt != null) "Another prompt" else "Give me a prompt") }
                    if (prompt != null) TextButton(onClick = { viewModel.writeFreely() }) { Text("Write freely") }
                }
                CoastTextField(
                    value = viewModel.draft,
                    onValueChange = viewModel::onDraftChange,
                    placeholder = { Text("A few sentences in $language") },
                    minLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    supportingText = if (viewModel.draft.length > uiState.entryLimit - 200) {
                        {
                            val over = viewModel.draft.trim().length > uiState.entryLimit
                            Text(
                                if (over && uiState.entryLimit < JOURNAL_ENTRY_LIMIT) "${viewModel.draft.length} / ${uiState.entryLimit}: Local AI checks this much at a time"
                                else "${viewModel.draft.length} / ${uiState.entryLimit}",
                                style = MaterialTheme.typography.labelSmall.tabular,
                                color = if (over) CoralText else TextSecondary
                            )
                        }
                    } else null,
                    modifier = Modifier.fillMaxWidth().then(Modifier)
                )
                Spacer(modifier = Modifier.height(12.dp))
                CoastButton(
                    onClick = { viewModel.submit() },
                    enabled = viewModel.draft.isNotBlank() && uiState.checkingEntryId == null && viewModel.draft.trim().length <= uiState.entryLimit,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Check my writing") }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Write what you can; mistakes are what this is for. Words you don't know yet can go in your own language.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
        if (uiState.entries.isNotEmpty()) {
            item(key = "past") {
                Text(
                    "Your journal",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                    modifier = Modifier.padding(start = ScreenMargin, end = ScreenMargin, top = 8.dp)
                )
            }
            items(uiState.entries, key = { it.entryId }) { entry ->
                val review = entry.parsedReview
                ContentCard(
                    onClick = { viewModel.open(entry) },
                    onClickLabel = "open",
                    modifier = Modifier.padding(horizontal = ScreenMargin).animateItem()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entryDate(entry.creationDate), style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                            entry.prompt?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            Text(inLanguage(entry.text, language), style = MaterialTheme.typography.bodyMedium, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        when {
                            entry.entryId == uiState.checkingEntryId -> Pill("Checking…", container = SurfaceRaised)
                            review == null -> Pill("Not checked", container = SurfaceRaised)
                            review.mistakesUnread(entry.text) -> Pill("Corrected", container = SurfaceRaised)
                            review.mistakes.isEmpty() -> Pill("No mistakes")
                            else -> Pill(plural(review.mistakes.size, "mistake"), container = SurfaceRaised)
                        }
                        TooltipIconButton(
                            icon = Icons.Default.Delete,
                            label = "Delete entry",
                            onClick = { viewModel.delete(entry) { undo.show("Entry deleted") { viewModel.restore(entry) } } },
                            tint = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryView(entry: JournalEntry, uiState: WritingUiState, language: String, nativeLanguage: String, viewModel: WritingViewModel) {
    val undo = LocalUndoMessenger.current
    val review = entry.parsedReview
    val checking = uiState.checkingEntryId == entry.entryId
    var showMeaning by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "header") { ScreenHeader(title = entry.prompt ?: "Journal entry", subtitle = entryDate(entry.creationDate), onBack = { viewModel.close() }) }
        if (checking) item(key = "checking") { StudioWorking("Your teacher is reading it…", modifier = Modifier.padding(horizontal = ScreenMargin)) }
        // Shown over an earlier correction too: a failed "Check it again" says so instead of nothing.
        uiState.error?.takeIf { !checking }?.let { error ->
            item(key = "error") {
                StudioError(error, modifier = Modifier.padding(horizontal = ScreenMargin)) {
                    TextButton(onClick = { viewModel.recheck(entry) }) { Text("Check again") }
                }
            }
        }
        if (review == null && !checking && uiState.error == null) {
            item(key = "unchecked") {
                CoastButton(onClick = { viewModel.recheck(entry) }, modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenMargin)) { Text("Check my writing") }
            }
        }
        if (review != null) {
            review.praise?.let { praise ->
                item(key = "praise") {
                    Text("👏  $praise", style = MaterialTheme.typography.bodyLarge, color = Seafoam, modifier = Modifier.padding(horizontal = ScreenMargin))
                }
            }
            item(key = "corrected") {
                ContentCard(modifier = Modifier.padding(horizontal = ScreenMargin)) {
                    Text("Corrected", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(inLanguage(review.corrected, language), style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                    review.meaning?.let { meaning ->
                        TextButton(onClick = { showMeaning = !showMeaning }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                            Text(if (showMeaning) "Hide the $nativeLanguage" else "Show it in $nativeLanguage")
                        }
                        if (showMeaning) Text(meaning, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, fontStyle = FontStyle.Italic)
                    }
                }
            }
            if (review.mistakes.isEmpty()) {
                item(key = "none") {
                    Text(
                        if (review.mistakesUnread(entry.text)) "Your teacher changed a few things, but the list of mistakes couldn't be read. Compare the corrected text with yours, or check it again."
                        else "No mistakes to learn from this time.",
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = ScreenMargin)
                    )
                }
            } else {
                item(key = "mistakes-header") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = ScreenMargin, end = ScreenMargin - 8.dp)) {
                        Text(plural(review.mistakes.size, "mistake"), style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
                        val allSaved = review.mistakes.all { uiState.isSaved(it) }
                        // At most half the row, so a large font can't squeeze the title out.
                        TextButton(
                            enabled = !allSaved,
                            modifier = Modifier.weight(1f, fill = false),
                            onClick = {
                                viewModel.saveAllMistakes(review.mistakes) { keys, added ->
                                    undo.show("${plural(added.size, "card")} saved to ${StudioIsland.Writing.emoji} ${added.firstNotNullOfOrNull { it.islandName } ?: StudioIsland.Writing.islandName}") {
                                        viewModel.undoSaves(keys, added)
                                    }
                                }
                            }
                        ) { Text(if (allSaved) "All saved" else "Save all as cards", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
                review.mistakes.forEachIndexed { index, mistake ->
                    item(key = "mistake-$index") {
                        ContentCard(modifier = Modifier.padding(horizontal = ScreenMargin), padding = PaddingValues(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(modifier = Modifier.weight(1f)) {
                                    if (mistake.wrong.isNotEmpty()) {
                                        Text(
                                            inLanguage(mistake.wrong, language),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = CoralText,
                                            textDecoration = TextDecoration.LineThrough
                                        )
                                    }
                                    Text(inLanguage(mistake.right, language), style = MaterialTheme.typography.bodyLarge, color = Seafoam, fontWeight = FontWeight.SemiBold)
                                    Text(mistake.meaning, style = MaterialTheme.typography.bodySmall, color = TextSecondary, fontStyle = FontStyle.Italic)
                                    if (mistake.why.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(mistake.why, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                    }
                                }
                                SaveButton(
                                    saving = false,
                                    saved = uiState.isSaved(mistake),
                                    onSave = {
                                        viewModel.saveMistake(mistake) { added ->
                                            undo.show(savedMessage(StudioIsland.Writing, added)) { viewModel.undoSaves(listOf(studioCardKey(mistake.right)), listOf(added)) }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        item(key = "original") {
            ContentCard(modifier = Modifier.padding(horizontal = ScreenMargin)) {
                Text("What you wrote", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(inLanguage(entry.text, language), style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            }
        }
        if (review != null) {
            item(key = "recheck") {
                CoastSecondaryButton(onClick = { viewModel.recheck(entry) }, enabled = !checking, modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenMargin)) {
                    Text("Check it again")
                }
            }
        }
    }
}

/** "Monday 30 Nov", in the phone's time zone. */
private fun entryDate(millis: Long): String {
    val date = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault()).date
    val month = date.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)
    return "${dayOfWeekName(date.dayOfWeek, narrow = false)} ${date.day} $month"
}
