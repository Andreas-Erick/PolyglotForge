package com.andreaserick.languagecoast.ui.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.andreaserick.languagecoast.ui.components.LocalReducedMotion
import com.andreaserick.languagecoast.ui.components.SettingsLink
import com.andreaserick.languagecoast.ui.theme.tabular
import kotlinx.coroutines.delay
import kotlin.time.TimeSource
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.andreaserick.languagecoast.data.AddedCard
import com.andreaserick.languagecoast.data.AiConnection
import com.andreaserick.languagecoast.data.AiReply
import com.andreaserick.languagecoast.data.AskAi
import com.andreaserick.languagecoast.data.Coast
import com.andreaserick.languagecoast.data.CutAnswer
import com.andreaserick.languagecoast.data.FlashcardRepository
import com.andreaserick.languagecoast.data.Level
import com.andreaserick.languagecoast.data.SettingsRepository
import com.andreaserick.languagecoast.data.StudioIsland
import com.andreaserick.languagecoast.data.Wording
import com.andreaserick.languagecoast.data.cutShort
import com.andreaserick.languagecoast.data.freeStudioIslandName
import com.andreaserick.languagecoast.data.studioCardKey
import com.andreaserick.languagecoast.data.studioIslandOf
import com.andreaserick.languagecoast.ui.theme.CoralText
import com.andreaserick.languagecoast.ui.theme.TextSecondary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** What every studio needs to know about the coast it is on and the learner. */
data class StudioSetup(
    val coast: Coast,
    val nativeLanguage: String,
    val wording: Wording,
    val level: Level
) {
    val targetLanguage: String get() = coast.language
    val region: String? get() = coast.region
}

/** The setup of a studio on coast [coastId] at the level named [levelName]; null if the coast is gone. */
suspend fun loadStudioSetup(flashcards: FlashcardRepository, settings: SettingsRepository, coastId: Int, levelName: String): StudioSetup? {
    val coast = flashcards.observeCoast(coastId).first() ?: return null
    return StudioSetup(
        coast = coast,
        nativeLanguage = settings.nativeLanguage.first(),
        wording = settings.wording.first(),
        level = Level.entries.firstOrNull { it.name == levelName } ?: Level.A1
    )
}

/**
 * Saves a sentence met in a studio as a card on that studio's island of coast [coastId] (see [studioIslandOf]),
 * making the island if it has none yet. Null if the island already has a card for [targetText] (see
 * [studioCardKey]): saving it again after coming back would only make a second copy to study.
 */
suspend fun saveStudioCard(
    flashcards: FlashcardRepository,
    settings: SettingsRepository,
    coastId: Int,
    studio: StudioIsland,
    nativeText: String,
    targetText: String,
    note: String? = null
): AddedCard? {
    val islands = flashcards.observeIslands(coastId).first()
    val storedId = settings.studioIslandId(coastId, studio).first()
    val island = studioIslandOf(studio, islands, storedId)
    val key = studioCardKey(targetText)
    if (island != null && flashcards.observeCards(island.islandId).first().any { studioCardKey(it.targetText) == key }) return null
    val islandName = island?.name ?: freeStudioIslandName(studio, islands)
    val added = flashcards.addFlashcard(
        coastId = coastId,
        nativeText = nativeText.trim(),
        targetText = targetText.trim(),
        category = islandName,
        emoji = studio.emoji,
        note = note?.trim()?.takeIf { it.isNotEmpty() }
    )
    if (added.card.islandId != storedId) settings.setStudioIslandId(coastId, studio, added.card.islandId)
    return added.copy(islandName = islandName)
}

/**
 * The cards on [studio]'s island of coast [coastId], as [studioCardKey]s, kept up to date: what shows as saved,
 * also after the studio is left and opened again, and no longer once a save is undone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun observeStudioCardKeys(flashcards: FlashcardRepository, settings: SettingsRepository, coastId: Int, studio: StudioIsland): Flow<Set<String>> =
    combine(flashcards.observeIslands(coastId), settings.studioIslandId(coastId, studio)) { islands, storedId -> studioIslandOf(studio, islands, storedId)?.islandId }
        .distinctUntilChanged()
        .flatMapLatest { islandId ->
            if (islandId == null) flowOf(emptySet())
            else flashcards.observeCards(islandId).map { cards -> cards.mapTo(HashSet()) { studioCardKey(it.targetText) } }
        }

/** The IDs of the islands the studios save onto on coast [coastId]: what came out of them, not topics of the learner's. */
suspend fun studioIslandIds(flashcards: FlashcardRepository, settings: SettingsRepository, coastId: Int): Set<Int> {
    val islands = flashcards.observeIslands(coastId).first()
    return StudioIsland.entries.mapNotNullTo(HashSet()) { studio -> studioIslandOf(studio, islands, settings.studioIslandId(coastId, studio).first())?.islandId }
}

/**
 * Asks the AI provider picked in Settings for an answer that is only right whole (a correction, a story, the
 * partner's next line): one cut short is turned down ([CutAnswer.Refuse]). [prompt] gets whether the model runs on
 * the phone, to ask it for less. A model on the phone doesn't say when it ran out of room, so [isWhole] looks at
 * the answer itself (did it reach its last line?); one that can be read but isn't whole is turned down as cut short.
 */
suspend fun <T : Any> AskAi.askWhole(
    prompt: (onPhone: Boolean) -> String,
    isWhole: (String) -> Boolean = { true },
    parse: (String) -> T?
): AiReply<T> = when (val connection = connect()) {
    is AiConnection.Unavailable -> AiReply.failed(connection.message)
    is AiConnection.Ready -> {
        var stoppedShort = false
        val reply = connection.ask(prompt(connection.capacity.runsOnPhone), whole = CutAnswer.Refuse) { text ->
            parse(text)?.takeIf { isWhole(text) || run { stoppedShort = true; false } }
        }
        if (reply.value == null && stoppedShort) AiReply(null, cutShort(connection.provider), isCut = true) else reply
    }
}

/** Whether the AI provider picked in Settings runs on the phone, and so is asked for less; false if it can't be asked. */
suspend fun AskAi.runsOnPhone(): Boolean = (connect() as? AiConnection.Ready)?.capacity?.runsOnPhone == true

/** What the snackbar says once [added] is saved from [studio]: the island it really went on, be it "Reading (Studio)". */
fun savedMessage(studio: StudioIsland, added: AddedCard) = "Saved to ${studio.emoji} ${added.islandName ?: studio.islandName}"

/**
 * A quiet line that the AI provider is working, with a spinner. Read out by screen readers. Nothing shows for the
 * first moment, so a quick answer doesn't flash it; after two seconds the seconds waited count up beside it, so a
 * slow cloud call reads as busy, not stuck. With reduced motion an hourglass stands still in the spinner's place.
 */
@Composable
fun StudioWorking(text: String, modifier: Modifier = Modifier) {
    val start = remember { TimeSource.Monotonic.markNow() }
    var shown by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        delay(WORKING_GRACE_MILLIS)
        shown = true
        while (true) {
            delay(1_000)
            seconds = start.elapsedNow().inWholeSeconds.toInt()
        }
    }
    val reducedMotion = LocalReducedMotion.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = 24.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .alpha(if (shown) 1f else 0f)
    ) {
        if (reducedMotion) Icon(Icons.Default.HourglassTop, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
        else CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        if (seconds >= 2) {
            // Kept out of the live region's text, so a screen reader isn't told every second.
            Text(
                " · $seconds s",
                style = MaterialTheme.typography.bodyMedium.tabular,
                color = TextSecondary,
                modifier = Modifier.clearAndSetSemantics {}
            )
        }
    }
}

/** How long a quick answer may take before [StudioWorking] shows. */
private const val WORKING_GRACE_MILLIS = 150L

/** What went wrong, in the coral of errors, with an optional action under it. */
@Composable
fun StudioError(message: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = CoralText, modifier = Modifier.size(20.dp).padding(top = 2.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = CoralText)
        }
        action?.invoke()
        SettingsLink(message)
    }
}
