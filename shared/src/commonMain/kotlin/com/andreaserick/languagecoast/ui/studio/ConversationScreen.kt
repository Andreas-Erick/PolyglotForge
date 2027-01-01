package com.andreaserick.languagecoast.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Surface
import com.andreaserick.languagecoast.data.ConversationTurn
import com.andreaserick.languagecoast.data.Languages
import com.andreaserick.languagecoast.data.SCENARIOS
import com.andreaserick.languagecoast.data.Speaker
import com.andreaserick.languagecoast.data.StudioIsland
import com.andreaserick.languagecoast.ui.components.CoastButton
import com.andreaserick.languagecoast.ui.components.CoastTextField
import com.andreaserick.languagecoast.ui.components.ContentCard
import com.andreaserick.languagecoast.ui.components.EmptyState
import com.andreaserick.languagecoast.ui.components.LocalUndoMessenger
import com.andreaserick.languagecoast.ui.components.Pill
import com.andreaserick.languagecoast.ui.components.PlatformBackHandler
import com.andreaserick.languagecoast.ui.components.ScreenHeader
import com.andreaserick.languagecoast.ui.components.ScreenMargin
import com.andreaserick.languagecoast.ui.components.TileEmoji
import com.andreaserick.languagecoast.ui.components.IconTile
import com.andreaserick.languagecoast.ui.components.TooltipIconButton
import com.andreaserick.languagecoast.ui.components.coastChipBorder
import com.andreaserick.languagecoast.ui.components.coastChipColors
import com.andreaserick.languagecoast.ui.components.inLanguage
import com.andreaserick.languagecoast.ui.theme.AccentTint
import com.andreaserick.languagecoast.ui.theme.CardEdge
import com.andreaserick.languagecoast.ui.theme.CoralText
import com.andreaserick.languagecoast.ui.theme.Seafoam
import com.andreaserick.languagecoast.ui.theme.SunlitText
import com.andreaserick.languagecoast.ui.theme.SurfaceCard
import com.andreaserick.languagecoast.ui.theme.SurfaceRaised
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary
import org.koin.compose.viewmodel.koinViewModel

/** Conversation Studio: pick a scene, then role-play it. */
@Composable
fun ConversationScreen(onNavigateBack: () -> Unit, viewModel: ConversationViewModel = koinViewModel()) {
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
    val scenario = uiState.scenario
    if (scenario == null) {
        ScenePicker(uiState, subtitle, onNavigateBack, viewModel)
    } else {
        var confirmLeave by rememberSaveable { mutableStateOf(false) }
        // Before the learner has said anything there is nothing to lose.
        val leave: () -> Unit = { if (uiState.hasLearnerSpoken) confirmLeave = true else viewModel.leaveScene() }
        PlatformBackHandler(onBack = leave)
        if (confirmLeave) {
            AlertDialog(
                onDismissRequest = { confirmLeave = false },
                title = { Text("End this conversation?") },
                text = { Text("It isn't saved. Cards you saved from it stay.", color = TextSecondary) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmLeave = false
                        viewModel.leaveScene()
                    }) { Text("End", color = CoralText, style = MaterialTheme.typography.labelMedium) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmLeave = false }) {
                        Text("Keep talking", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                }
            )
        }
        Chat(uiState, "${scenario.emoji} ${scenario.title}", subtitle, viewModel, onLeave = leave)
    }
}

@Composable
private fun ScenePicker(uiState: ConversationUiState, subtitle: String, onNavigateBack: () -> Unit, viewModel: ConversationViewModel) {
    val level = uiState.setup?.level
    var custom by rememberSaveable { mutableStateOf("") }
    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "header") { ScreenHeader(title = "Conversation", subtitle = subtitle, onBack = onNavigateBack) }
        item(key = "custom") {
            ContentCard(modifier = Modifier.padding(horizontal = ScreenMargin)) {
                Text("Your own scene", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(8.dp))
                CoastTextField(
                    value = custom,
                    onValueChange = { custom = it.take(200) },
                    placeholder = { Text("Buying a train ticket to Porto") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                CoastButton(onClick = { viewModel.startCustom(custom) }, enabled = custom.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text("Start")
                }
            }
        }
        if (uiState.topics.isNotEmpty()) {
            item(key = "topics") {
                Column {
                    SectionLabel("Talk about your topics")
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = ScreenMargin)
                    ) {
                        uiState.topics.forEach { topic ->
                            FilterChip(
                                selected = false,
                                onClick = { viewModel.startTopic(topic) },
                                label = { Text("${topic.emoji}  ${topic.name}") },
                                colors = coastChipColors(),
                                border = coastChipBorder(enabled = true, selected = false)
                            )
                        }
                    }
                }
            }
        }
        item(key = "scenes-label") { SectionLabel("Scenes") }
        // The scenes of the learner's level first; the others still work, a step easier or harder.
        val scenes = SCENARIOS.sortedBy { if (it.level == level) 0 else 1 }
        itemsIndexed(scenes, key = { _, scene -> scene.id }) { _, scene ->
            ContentCard(onClick = { viewModel.start(scene) }, onClickLabel = "start", modifier = Modifier.padding(horizontal = ScreenMargin)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile { TileEmoji(scene.emoji) }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(scene.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(scene.situation, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    scene.level?.let { Spacer(modifier = Modifier.width(8.dp)); Pill(it.label, container = if (it == level) AccentTint else SurfaceRaised) }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = TextSecondary,
        modifier = Modifier.padding(start = ScreenMargin, end = ScreenMargin, top = 8.dp, bottom = 6.dp)
    )
}

@Composable
private fun Chat(uiState: ConversationUiState, title: String, subtitle: String, viewModel: ConversationViewModel, onLeave: () -> Unit) {
    val setup = uiState.setup ?: return
    val undo = LocalUndoMessenger.current
    var message by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val itemCount = uiState.turns.size + 1
    // Follow the conversation down as lines arrive.
    LaunchedEffect(uiState.turns.size, uiState.isThinking, uiState.error, uiState.ideas, uiState.ideasError, uiState.saveError) {
        listState.animateScrollToItem(itemCount)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = title, subtitle = subtitle, onBack = onLeave)
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, top = 8.dp, bottom = 12.dp),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            item(key = "hint") {
                Text(
                    "Answer in ${setup.targetLanguage}. Stuck? Write it in ${setup.nativeLanguage} and you'll see how to say it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            itemsIndexed(uiState.turns) { index, turn ->
                TurnBubble(
                    turn = turn,
                    language = setup.targetLanguage,
                    saving = uiState.savingTurn == index,
                    saved = uiState.isSaved(index),
                    canSave = uiState.canSave(index),
                    onSave = {
                        viewModel.saveTurn(index) { added ->
                            undo.show(savedMessage(StudioIsland.Conversation, added)) { viewModel.undoSave(added) }
                        }
                    }
                )
            }
            item(key = "status") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (uiState.isThinking) StudioWorking("Thinking…")
                    uiState.error?.let { error ->
                        StudioError(error) {
                            TextButton(onClick = { viewModel.retry() }) { Text("Try again") }
                        }
                    }
                    uiState.saveError?.let { StudioError(it) }
                    if (uiState.ideasLoading) StudioWorking("Finding ideas…")
                    uiState.ideasError?.let { error ->
                        StudioError(error) {
                            TextButton(onClick = { viewModel.askForIdeas() }, enabled = uiState.canAskForIdeas) { Text("Try again") }
                        }
                    }
                    uiState.ideas?.let { ideas ->
                        Text("You could say… (tap one to use it)", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        ideas.forEach { idea ->
                            ContentCard(
                                onClick = {
                                    message = idea.text
                                    viewModel.dismissIdeas()
                                },
                                onClickLabel = "use",
                                padding = PaddingValues(12.dp)
                            ) {
                                Text(inLanguage(idea.text, setup.targetLanguage), style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                                Text(idea.meaning, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.fillMaxWidth().padding(start = ScreenMargin - 8.dp, end = ScreenMargin - 8.dp, bottom = 8.dp)
        ) {
            TooltipIconButton(
                icon = Icons.Default.Lightbulb,
                label = "What could I say?",
                onClick = { viewModel.askForIdeas() },
                tint = if (uiState.canAskForIdeas) SunlitText else TextSecondary
            )
            CoastTextField(
                value = message,
                onValueChange = { message = it.take(600) },
                placeholder = { Text("Your answer") },
                maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { if (viewModel.send(message)) message = "" },
                enabled = message.isNotBlank() && !uiState.isThinking
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = if (message.isNotBlank() && !uiState.isThinking) SunlitText else TextSecondary)
            }
        }
    }
}

@Composable
private fun TurnBubble(turn: ConversationTurn, language: String, saving: Boolean, saved: Boolean, canSave: Boolean, onSave: () -> Unit) {
    val fromLearner = turn.speaker == Speaker.Learner
    var showMeaning by rememberSaveable { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = if (fromLearner) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(horizontalAlignment = if (fromLearner) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = 340.dp)) {
            val shape = RoundedCornerShape(
                topStart = 20.dp, topEnd = 20.dp,
                bottomStart = if (fromLearner) 20.dp else 6.dp,
                bottomEnd = if (fromLearner) 6.dp else 20.dp
            )
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .background(if (fromLearner) AccentTint else SurfaceCard, shape)
                    .border(1.dp, CardEdge, shape)
                    .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = if (canSave || saved) 4.dp else 10.dp)
            ) {
                Column(modifier = Modifier.weight(1f, fill = false).padding(end = 4.dp)) {
                    Text(inLanguage(turn.text, language), style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                    if (!fromLearner && turn.meaning != null) {
                        if (showMeaning) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(turn.meaning, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, fontStyle = FontStyle.Italic)
                        }
                        TextButton(onClick = { showMeaning = !showMeaning }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                            Text(if (showMeaning) "Hide meaning" else "Show meaning", style = MaterialTheme.typography.labelMedium, color = SunlitText)
                        }
                    }
                }
                // A learner's line that was already right is worth less as a card than its correction; both can be saved.
                // One not checked yet can't: it might be wrong.
                if (canSave || saved) SaveButton(saving = saving, saved = saved, onSave = onSave)
            }
            if (fromLearner && turn.corrected != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(shape = RoundedCornerShape(14.dp), color = SurfaceRaised) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text("Better:", style = MaterialTheme.typography.labelMedium, color = Seafoam, fontWeight = FontWeight.SemiBold)
                        Text(inLanguage(turn.corrected, language), style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                        turn.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TextSecondary) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SaveButton(saving: Boolean, saved: Boolean, onSave: () -> Unit) {
    if (saving) {
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        }
    } else {
        TooltipIconButton(
            icon = if (saved) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
            label = if (saved) "Saved as a card" else "Save as a card",
            onClick = { if (!saved) onSave() },
            tint = if (saved) Seafoam else TextSecondary
        )
    }
}
