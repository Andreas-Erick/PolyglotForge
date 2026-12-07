package com.andreaserick.languagecoast.ui.studio

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andreaserick.languagecoast.data.Languages
import com.andreaserick.languagecoast.data.StoryLength
import com.andreaserick.languagecoast.data.StudioIsland
import com.andreaserick.languagecoast.ui.components.CoastButton
import com.andreaserick.languagecoast.ui.components.CoastSecondaryButton
import com.andreaserick.languagecoast.ui.components.CoastTextField
import com.andreaserick.languagecoast.ui.components.ContentCard
import com.andreaserick.languagecoast.ui.components.EmptyState
import com.andreaserick.languagecoast.ui.components.LocalUndoMessenger
import com.andreaserick.languagecoast.ui.components.PlatformBackHandler
import com.andreaserick.languagecoast.ui.components.ScreenHeader
import com.andreaserick.languagecoast.ui.components.ScreenMargin
import com.andreaserick.languagecoast.ui.components.SegmentedSwitch
import com.andreaserick.languagecoast.ui.components.TooltipIconButton
import com.andreaserick.languagecoast.ui.components.inLanguage
import com.andreaserick.languagecoast.ui.components.plural
import com.andreaserick.languagecoast.ui.theme.AccentTint
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary
import org.koin.compose.viewmodel.koinViewModel

/** Reading Studio: pick or paste a text, then read it with any word explained. */
@Composable
fun ReadingScreen(onNavigateBack: () -> Unit, viewModel: ReadingViewModel = koinViewModel()) {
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
    val text = uiState.text
    if (text == null) {
        TextPicker(uiState, subtitle, onNavigateBack, viewModel)
    } else {
        PlatformBackHandler { if (uiState.tapped != null) viewModel.dismissTapped() else viewModel.closeText() }
        Reader(uiState, setup.targetLanguage, viewModel)
    }
}

@Composable
private fun TextPicker(uiState: ReadingUiState, subtitle: String, onNavigateBack: () -> Unit, viewModel: ReadingViewModel) {
    var length by rememberSaveable { mutableIntStateOf(StoryLength.Short.ordinal) }
    var theme by rememberSaveable { mutableStateOf("") }
    var pastedTitle by rememberSaveable { mutableStateOf("") }
    var pasted by rememberSaveable { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenHeader(title = "Reading", subtitle = subtitle, onBack = onNavigateBack)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = ScreenMargin).padding(bottom = 24.dp)) {
            ContentCard {
                Text("A story for you", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    if (uiState.knownCount > 0) "Written at your level, around words from your ${plural(uiState.knownCount, "studied card")}."
                    else "Written at your level. Once you've studied some cards, stories use their words.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                // The lengths offered depend on the AI provider: a model on the phone can't write the long one.
                val lengths = uiState.storyLengths
                val picked = lengths.indexOfFirst { it.ordinal == length }.takeIf { it >= 0 } ?: lengths.lastIndex
                SegmentedSwitch(
                    options = lengths.map { it.label },
                    selectedIndex = picked,
                    onSelect = { length = lengths[it].ordinal },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                CoastTextField(
                    value = theme,
                    onValueChange = { theme = it.take(200) },
                    placeholder = { Text("About… (optional), e.g. a lost dog") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                // The working line takes the button's height, so the card below doesn't jump when writing starts.
                Box(modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MinHeight), contentAlignment = Alignment.CenterStart) {
                    if (uiState.isWriting) {
                        StudioWorking("Writing your story…")
                    } else {
                        CoastButton(onClick = { viewModel.writeStory(lengths[picked], theme) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Write a story")
                        }
                    }
                }
                uiState.error?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    StudioError(it)
                }
            }
            ContentCard {
                Text("Your own text", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    if (uiState.isWriting) "An article, a message, song lyrics: paste anything to read it with help. Reading it stops the story being written."
                    else "An article, a message, song lyrics: paste anything to read it with help.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                CoastTextField(
                    value = pastedTitle,
                    onValueChange = { pastedTitle = it.take(100) },
                    placeholder = { Text("Title (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                CoastTextField(
                    value = pasted,
                    onValueChange = { pasted = it.take(com.andreaserick.languagecoast.data.READING_TEXT_LIMIT) },
                    placeholder = { Text("Paste the text here") },
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                CoastSecondaryButton(onClick = { viewModel.readPasted(pastedTitle, pasted) }, enabled = pasted.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text("Read it")
                }
            }
        }
    }
}

@Composable
private fun Reader(uiState: ReadingUiState, language: String, viewModel: ReadingViewModel) {
    val text = uiState.text ?: return
    val tapped = uiState.tapped
    val undo = LocalUndoMessenger.current
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val body = remember(text.body, tapped?.range) {
        buildAnnotatedString {
            append(inLanguage(text.body, language))
            tapped?.range?.let { addStyle(SpanStyle(background = AccentTint, fontWeight = FontWeight.SemiBold), it.first, it.last + 1) }
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = text.title, subtitle = "Tap a word to have it explained", onBack = { viewModel.closeText() })
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp, lineHeight = 30.sp),
            color = TextPrimary,
            onTextLayout = { layout = it },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenMargin, vertical = 8.dp)
                .pointerInput(text.body) {
                    detectTapGestures { position -> layout?.let { viewModel.tap(it.getOffsetForPosition(position)) } }
                }
        )
        if (tapped != null) {
            ContentCard(
                modifier = Modifier.padding(horizontal = ScreenMargin - 8.dp).padding(bottom = 8.dp),
                padding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(inLanguage(tapped.word, language), style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.weight(1f))
                    TooltipIconButton(icon = Icons.Default.Close, label = "Close", onClick = { viewModel.dismissTapped() }, tint = TextSecondary)
                }
                Column(modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()).padding(end = 12.dp)) {
                    when {
                        tapped.isExplaining -> StudioWorking("Explaining…")
                        tapped.explanation != null -> Text(tapped.explanation, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                    tapped.meaning?.let { meaning ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("The sentence", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Text(meaning, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, fontStyle = FontStyle.Italic)
                    }
                    if (tapped.isTranslating) {
                        Spacer(modifier = Modifier.height(8.dp))
                        StudioWorking("Translating the sentence…")
                    }
                    tapped.error?.let {
                        Spacer(modifier = Modifier.height(8.dp))
                        StudioError(it)
                    }
                }
                // Wraps when both don't fit; pulled back by the buttons' own padding, so their text lines up with the word.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.offset(x = (-12).dp)) {
                    if (tapped.meaning == null) {
                        TextButton(onClick = { viewModel.translateSentence() }, enabled = !tapped.isTranslating) { Text("Translate sentence") }
                    }
                    val saved = uiState.isSaved(tapped.sentence)
                    TextButton(
                        onClick = {
                            viewModel.saveSentence { added ->
                                undo.show(savedMessage(StudioIsland.Reading, added)) { viewModel.undoSave(added) }
                            }
                        },
                        enabled = !saved && !uiState.savingSentence
                    ) { Text(if (saved) "Sentence saved" else if (uiState.savingSentence) "Saving…" else "Save sentence as card") }
                }
            }
        }
    }
}
