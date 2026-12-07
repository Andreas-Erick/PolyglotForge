package com.andreaserick.languagecoast.ui.studio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andreaserick.languagecoast.data.AddedCard
import com.andreaserick.languagecoast.data.AskAi
import com.andreaserick.languagecoast.data.FlashcardRepository
import com.andreaserick.languagecoast.data.READING_TEXT_LIMIT
import com.andreaserick.languagecoast.data.ReadingText
import com.andreaserick.languagecoast.data.STORY_KNOWN_SENTENCES
import com.andreaserick.languagecoast.data.SettingsRepository
import com.andreaserick.languagecoast.data.StoryLength
import com.andreaserick.languagecoast.data.StudioIsland
import com.andreaserick.languagecoast.data.Translator
import com.andreaserick.languagecoast.data.buildExplainPrompt
import com.andreaserick.languagecoast.data.buildSentenceMeaningPrompt
import com.andreaserick.languagecoast.data.buildStoryPrompt
import com.andreaserick.languagecoast.data.isWholeStory
import com.andreaserick.languagecoast.data.parseCardAnswer
import com.andreaserick.languagecoast.data.parseSentenceMeaning
import com.andreaserick.languagecoast.data.parseStory
import com.andreaserick.languagecoast.data.sentenceAround
import com.andreaserick.languagecoast.data.studioCardKey
import com.andreaserick.languagecoast.data.wordRangeAt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The word tapped in a text, the sentence it is in, and what the AI provider said about them. */
data class TappedWord(
    val range: IntRange,
    val word: String,
    val sentence: String,
    val explanation: String? = null,
    val isExplaining: Boolean = true,
    val meaning: String? = null,
    val isTranslating: Boolean = false,
    val error: String? = null
)

/**
 * Reading.
 *
 * @property text The text being read, or null while the learner picks one.
 * @property isWriting A story is being written.
 * @property storyLengths The story lengths offered: not the long one when the model runs on the phone.
 * @property savedSentences Sentences saved as cards here, by [studioCardKey].
 * @property islandCards The cards on the reading island, by [studioCardKey]: saved before, also on another day.
 * @property knownCount The coast's cards the learner has studied, which stories are written around.
 */
data class ReadingUiState(
    val setup: StudioSetup? = null,
    val text: ReadingText? = null,
    val isWriting: Boolean = false,
    val error: String? = null,
    val tapped: TappedWord? = null,
    val savingSentence: Boolean = false,
    val savedSentences: Set<String> = emptySet(),
    val islandCards: Set<String> = emptySet(),
    val storyLengths: List<StoryLength> = StoryLength.entries,
    val knownCount: Int = 0,
    val isMissing: Boolean = false
) {
    /** Whether [sentence] is a card already, saved now or before. */
    fun isSaved(sentence: String): Boolean = studioCardKey(sentence).let { it in savedSentences || it in islandCards }
}

class ReadingViewModel(
    savedStateHandle: SavedStateHandle,
    private val flashcards: FlashcardRepository,
    private val settings: SettingsRepository,
    translator: Translator
) : ViewModel() {

    private val coastId: Int = checkNotNull(savedStateHandle["coastId"])
    private val levelName: String = savedStateHandle["level"] ?: ""
    private val askAi = AskAi(translator, settings)
    private var tapJob: Job? = null
    private var storyJob: Job? = null

    /** The coast's studied cards in the target language, shuffled, for a story to be written around. */
    private var studiedSentences: List<String> = emptyList()

    /** The coast's cards not studied yet, shuffled: words a story can introduce, named as new in the prompt. */
    private var newSentences: List<String> = emptyList()

    var uiState by mutableStateOf(ReadingUiState())
        private set

    init {
        viewModelScope.launch {
            val setup = loadStudioSetup(flashcards, settings, coastId, levelName)
            if (setup == null) {
                uiState = uiState.copy(isMissing = true)
                return@launch
            }
            val cards = flashcards.getWorksheetCards(coastId)
            studiedSentences = cards.filter { it.lastReviewed != null }.map { it.targetText }.shuffled()
            newSentences = cards.filter { it.lastReviewed == null }.map { it.targetText }.shuffled()
            uiState = uiState.copy(
                setup = setup,
                knownCount = cards.count { it.lastReviewed != null },
                storyLengths = StoryLength.offered(onPhone = askAi.runsOnPhone())
            )
            observeStudioCardKeys(flashcards, settings, coastId, StudioIsland.Reading).collect { uiState = uiState.copy(islandCards = it) }
        }
    }

    fun writeStory(length: StoryLength, theme: String) {
        val setup = uiState.setup ?: return
        if (uiState.isWriting) return
        uiState = uiState.copy(isWriting = true, error = null)
        storyJob = viewModelScope.launch {
            val reply = askAi.askWhole(
                prompt = { onPhone ->
                    // The settings may have changed since the lengths were offered.
                    val fitting = if (onPhone && !length.fitsOnPhone) StoryLength.offered(onPhone = true).last() else length
                    val studied = studiedSentences.take(STORY_KNOWN_SENTENCES)
                    buildStoryPrompt(
                        setup.level, fitting, theme.takeIf { it.isNotBlank() }, studied, setup.nativeLanguage, setup.targetLanguage, setup.region,
                        newSentences = newSentences.take(STORY_KNOWN_SENTENCES - studied.size)
                    )
                },
                isWhole = ::isWholeStory,
                parse = ::parseStory
            )
            val story = reply.value
            uiState = if (story != null) uiState.copy(isWriting = false, error = null, text = story, tapped = null)
            else uiState.copy(isWriting = false, error = reply.error)
        }
    }

    /** Reads the learner's own text; a story still being written is dropped, so it can't replace this one. */
    fun readPasted(title: String, body: String) {
        val text = body.trim().take(READING_TEXT_LIMIT)
        if (text.isEmpty()) return
        storyJob?.cancel()
        tapJob?.cancel()
        uiState = uiState.copy(text = ReadingText(title.trim().ifEmpty { "Your text" }, text), isWriting = false, error = null, tapped = null)
    }

    /** Back to picking a text. */
    fun closeText() {
        tapJob?.cancel()
        storyJob?.cancel()
        uiState = uiState.copy(text = null, tapped = null, isWriting = false, error = null)
    }

    /**
     * The learner tapped character [offset] of the text's body: explain the word there, in its sentence. Tapping
     * the same word again asks again if its explanation failed.
     */
    fun tap(offset: Int) {
        val setup = uiState.setup ?: return
        val body = uiState.text?.body ?: return
        val range = wordRangeAt(body, offset) ?: return
        uiState.tapped?.takeIf { it.range == range }?.let { if (it.isExplaining || it.explanation != null) return }
        val word = body.substring(range.first, range.last + 1)
        val sentence = sentenceAround(body, offset)
        tapJob?.cancel()
        uiState = uiState.copy(tapped = TappedWord(range, word, sentence))
        tapJob = viewModelScope.launch {
            val reply = askAi.ask(buildExplainPrompt(word, sentence, setup.targetLanguage, setup.nativeLanguage), ::parseCardAnswer)
            uiState.tapped?.takeIf { it.range == range }?.let {
                uiState = uiState.copy(tapped = it.copy(explanation = reply.value, isExplaining = false, error = reply.error))
            }
        }
    }

    fun dismissTapped() {
        tapJob?.cancel()
        uiState = uiState.copy(tapped = null)
    }

    /** Translates the tapped word's sentence. */
    fun translateSentence() {
        viewModelScope.launch { meaningOfTapped() }
    }

    private suspend fun meaningOfTapped(): String? {
        val setup = uiState.setup ?: return null
        val tapped = uiState.tapped ?: return null
        tapped.meaning?.let { return it }
        uiState = uiState.copy(tapped = tapped.copy(isTranslating = true, error = null))
        val reply = askAi.ask(buildSentenceMeaningPrompt(tapped.sentence, setup.nativeLanguage, setup.targetLanguage), ::parseSentenceMeaning)
        uiState.tapped?.takeIf { it.range == tapped.range }?.let {
            uiState = uiState.copy(tapped = it.copy(meaning = reply.value, isTranslating = false, error = reply.error))
        }
        return reply.value
    }

    /** Saves the tapped word's sentence as a card, translating it first if it hasn't been. */
    fun saveSentence(onSaved: (AddedCard) -> Unit) {
        val tapped = uiState.tapped ?: return
        if (uiState.savingSentence || uiState.isSaved(tapped.sentence)) return
        uiState = uiState.copy(savingSentence = true)
        viewModelScope.launch {
            val meaning = meaningOfTapped()
            if (meaning == null) {
                uiState = uiState.copy(savingSentence = false)
                return@launch
            }
            val added = saveStudioCard(flashcards, settings, coastId, StudioIsland.Reading, meaning, tapped.sentence)
            uiState = uiState.copy(savingSentence = false, savedSentences = uiState.savedSentences + studioCardKey(tapped.sentence))
            added?.let(onSaved)
        }
    }

    fun undoSave(added: AddedCard) {
        viewModelScope.launch {
            flashcards.undoAdd(added)
            uiState = uiState.copy(savedSentences = uiState.savedSentences - studioCardKey(added.card.targetText))
        }
    }
}
