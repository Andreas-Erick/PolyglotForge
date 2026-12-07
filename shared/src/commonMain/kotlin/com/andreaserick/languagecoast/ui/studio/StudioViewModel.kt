package com.andreaserick.languagecoast.ui.studio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andreaserick.languagecoast.data.AiConnection
import com.andreaserick.languagecoast.data.AskAi
import com.andreaserick.languagecoast.data.CoastSummary
import com.andreaserick.languagecoast.data.FlashcardRepository
import com.andreaserick.languagecoast.data.Level
import com.andreaserick.languagecoast.data.SettingsRepository
import com.andreaserick.languagecoast.data.Translator
import com.andreaserick.languagecoast.data.WorksheetPrinter
import com.andreaserick.languagecoast.data.rememberedCardCount
import com.andreaserick.languagecoast.data.studioLevelFor
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * The Studio tab.
 *
 * @property coasts The learner's languages, oldest first.
 * @property selectedCoastId The language the studios open on.
 * @property level The level they are pitched at.
 * @property aiProblem Why the AI provider can't be asked, if it can't (every studio needs it).
 * @property canPrintSheets Whether this phone can draw practice sheets (Android can).
 */
data class StudioUiState(
    val coasts: List<CoastSummary> = emptyList(),
    val selectedCoastId: Int? = null,
    val level: Level = Level.A1,
    val aiProblem: String? = null,
    val canPrintSheets: Boolean = false,
    val isLoading: Boolean = true
) {
    val selectedCoast: CoastSummary? get() = coasts.firstOrNull { it.coast.coastId == selectedCoastId }
}

class StudioViewModel(
    private val flashcards: FlashcardRepository,
    private val settings: SettingsRepository,
    translator: Translator,
    clock: Clock,
    printer: WorksheetPrinter
) : ViewModel() {

    var uiState by mutableStateOf(StudioUiState(canPrintSheets = printer.isAvailable))
        private set

    private val askAi = AskAi(translator, settings)

    /** Levels the learner picked, by coast; a coast without one starts at the level its cards suggest. */
    private val pickedLevels = HashMap<Int, Level>()

    /** Remembered cards by coast, with the counts of its summary they were counted at. */
    private val remembered = HashMap<Int, Pair<List<Int>, Int>>()

    init {
        val now = clock.now().toEpochMilliseconds()
        viewModelScope.launch {
            combine(flashcards.observeCoastSummaries(now, now), settings.activeCoastId) { coasts, active -> coasts to active }
                .collect { (coasts, active) ->
                    val selected = uiState.selectedCoastId?.takeIf { id -> coasts.any { it.coast.coastId == id } }
                        ?: active?.takeIf { id -> coasts.any { it.coast.coastId == id } }
                        ?: coasts.firstOrNull()?.coast?.coastId
                    val level = levelFor(selected, coasts)
                    uiState = uiState.copy(coasts = coasts, selectedCoastId = selected, level = level, isLoading = false)
                }
        }
    }

    /**
     * Checks again whether the AI provider can be asked, and counts the cards remembered again (reviews change
     * them without changing a coast's totals); the screen calls it each time it is shown.
     */
    fun refreshAi() {
        viewModelScope.launch {
            val connection = askAi.connect()
            uiState = uiState.copy(aiProblem = (connection as? AiConnection.Unavailable)?.message)
        }
        remembered.clear()
        val coastId = uiState.selectedCoastId ?: return
        viewModelScope.launch {
            val level = levelFor(coastId, uiState.coasts)
            if (uiState.selectedCoastId == coastId) uiState = uiState.copy(level = level)
        }
    }

    fun selectCoast(coastId: Int) {
        uiState = uiState.copy(selectedCoastId = coastId)
        viewModelScope.launch {
            val level = levelFor(coastId, uiState.coasts)
            if (uiState.selectedCoastId == coastId) uiState = uiState.copy(level = level)
        }
    }

    fun selectLevel(level: Level) {
        uiState.selectedCoastId?.let { pickedLevels[it] = level }
        uiState = uiState.copy(level = level)
    }

    private suspend fun levelFor(coastId: Int?, coasts: List<CoastSummary>): Level {
        if (coastId == null) return Level.A1
        pickedLevels[coastId]?.let { return it }
        val summary = coasts.firstOrNull { it.coast.coastId == coastId } ?: return Level.A1
        return studioLevelFor(rememberedOn(summary))
    }

    /** The cards of [summary]'s coast the learner remembers ([rememberedCardCount]), counted again once its cards change. */
    private suspend fun rememberedOn(summary: CoastSummary): Int {
        val coastId = summary.coast.coastId
        val counted = listOf(summary.cardCount, summary.newCount, summary.dueCount)
        remembered[coastId]?.takeIf { it.first == counted }?.let { return it.second }
        return rememberedCardCount(flashcards.getWorksheetCards(coastId)).also { remembered[coastId] = counted to it }
    }
}
