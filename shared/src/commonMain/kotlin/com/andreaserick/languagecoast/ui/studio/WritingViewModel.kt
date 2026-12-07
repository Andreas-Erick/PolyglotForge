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
import com.andreaserick.languagecoast.data.JOURNAL_ENTRY_LIMIT
import com.andreaserick.languagecoast.data.JOURNAL_ENTRY_LIMIT_ON_PHONE
import com.andreaserick.languagecoast.data.JOURNAL_PROMPTS
import com.andreaserick.languagecoast.data.JournalEntry
import com.andreaserick.languagecoast.data.JournalMistake
import com.andreaserick.languagecoast.data.JournalRepository
import com.andreaserick.languagecoast.data.SettingsRepository
import com.andreaserick.languagecoast.data.StudioIsland
import com.andreaserick.languagecoast.data.TranslationProvider
import com.andreaserick.languagecoast.data.Translator
import com.andreaserick.languagecoast.data.buildJournalReviewPrompt
import com.andreaserick.languagecoast.data.isWholeJournalReview
import com.andreaserick.languagecoast.data.parseJournalReview
import com.andreaserick.languagecoast.data.studioCardKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How long after the last keystroke the journal draft is kept in Settings. */
const val JOURNAL_DRAFT_SAVE_DELAY_MS = 400L

/**
 * The journal.
 *
 * @property prompts What to write about at the learner's level, in a shuffled order.
 * @property promptIndex The prompt being answered, or null for free writing.
 * @property openEntryId The entry being looked at, with its correction.
 * @property checkingEntryId The entry being corrected right now.
 * @property error Why the last correction failed; shown on the entry, with or without an earlier correction.
 * @property savedMistakes Mistakes saved as cards here, by [studioCardKey] of their right form.
 * @property islandCards The cards on the journal's island, by [studioCardKey]: saved before, also on another day.
 * @property entryLimit The longest entry the AI provider picked is asked to correct; see [JOURNAL_ENTRY_LIMIT_ON_PHONE].
 */
data class WritingUiState(
    val setup: StudioSetup? = null,
    val entries: List<JournalEntry> = emptyList(),
    val prompts: List<String> = emptyList(),
    val promptIndex: Int? = 0,
    val openEntryId: Int? = null,
    val checkingEntryId: Int? = null,
    val error: String? = null,
    val savedMistakes: Set<String> = emptySet(),
    val islandCards: Set<String> = emptySet(),
    val entryLimit: Int = JOURNAL_ENTRY_LIMIT,
    val isMissing: Boolean = false
) {
    val prompt: String? get() = promptIndex?.let { prompts.getOrNull(it) }
    val openEntry: JournalEntry? get() = entries.firstOrNull { it.entryId == openEntryId }

    /** Whether [mistake] is a card already, saved now or before. */
    fun isSaved(mistake: JournalMistake): Boolean = studioCardKey(mistake.right).let { it in savedMistakes || it in islandCards }
}

class WritingViewModel(
    savedStateHandle: SavedStateHandle,
    private val flashcards: FlashcardRepository,
    private val journal: JournalRepository,
    private val settings: SettingsRepository,
    translator: Translator
) : ViewModel() {

    private val coastId: Int = checkNotNull(savedStateHandle["coastId"])
    private val levelName: String = savedStateHandle["level"] ?: ""
    private val askAi = AskAi(translator, settings)
    private var checkJob: Job? = null
    private var draftJob: Job? = null
    private var typed = false

    /** Set from the tap on "Check my writing" until the entry is saved, so a second tap can't save it twice. */
    private var submitting = false

    var uiState by mutableStateOf(WritingUiState())
        private set

    /** What the learner is writing; Compose state so the field never waits on anything. Kept while they are away. */
    var draft by mutableStateOf("")
        private set

    init {
        viewModelScope.launch {
            // The draft comes back first, unless the learner already started typing.
            val kept = settings.journalDraft(coastId).first()
            if (!typed && draft.isEmpty()) draft = kept
            val setup = loadStudioSetup(flashcards, settings, coastId, levelName)
            if (setup == null) {
                uiState = uiState.copy(isMissing = true)
                return@launch
            }
            uiState = uiState.copy(
                setup = setup,
                prompts = JOURNAL_PROMPTS.getValue(setup.level).shuffled(),
                entryLimit = if (askAi.runsOnPhone()) JOURNAL_ENTRY_LIMIT_ON_PHONE else JOURNAL_ENTRY_LIMIT
            )
            launch {
                observeStudioCardKeys(flashcards, settings, coastId, StudioIsland.Writing).collect { uiState = uiState.copy(islandCards = it) }
            }
            journal.observeEntries(coastId).collectLatest { entries -> uiState = uiState.copy(entries = entries) }
        }
    }

    fun onDraftChange(text: String) {
        typed = true
        draft = text.take(JOURNAL_ENTRY_LIMIT)
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            delay(JOURNAL_DRAFT_SAVE_DELAY_MS)
            settings.setJournalDraft(coastId, draft)
        }
    }

    fun nextPrompt() {
        val count = uiState.prompts.size
        if (count == 0) return
        uiState = uiState.copy(promptIndex = ((uiState.promptIndex ?: -1) + 1) % count)
    }

    fun writeFreely() {
        uiState = uiState.copy(promptIndex = null)
    }

    /** Saves the draft as an entry and has it corrected; the entry is kept even if the correction fails. */
    fun submit() {
        val text = draft.trim()
        if (text.isEmpty() || submitting || uiState.checkingEntryId != null || text.length > uiState.entryLimit) return
        submitting = true
        // Cleared now, not once saved: the button is off from this tap on.
        draft = ""
        draftJob?.cancel()
        val prompt = uiState.prompt
        checkJob = viewModelScope.launch {
            try {
                settings.setJournalDraft(coastId, "")
                val id = journal.save(JournalEntry(coastId = coastId, prompt = prompt, text = text))
                uiState = uiState.copy(openEntryId = id)
                // The next entry gets a fresh prompt.
                if (uiState.promptIndex != null) nextPrompt()
                submitting = false
                check(JournalEntry(entryId = id, coastId = coastId, prompt = prompt, text = text))
            } finally {
                submitting = false
            }
        }
    }

    /** Has [entry] corrected (again). */
    fun recheck(entry: JournalEntry) {
        if (uiState.checkingEntryId == null) checkJob = viewModelScope.launch { check(entry) }
    }

    private suspend fun check(entry: JournalEntry) {
        val setup = uiState.setup ?: return
        uiState = uiState.copy(checkingEntryId = entry.entryId, error = null)
        try {
            if (entry.text.length > JOURNAL_ENTRY_LIMIT_ON_PHONE && askAi.runsOnPhone()) {
                uiState = uiState.copy(error = tooLongOnPhone())
                return
            }
            val reply = askAi.askWhole(
                prompt = { onPhone -> buildJournalReviewPrompt(entry.text, entry.prompt, setup.level, setup.nativeLanguage, setup.targetLanguage, setup.region, setup.wording, onPhone) },
                isWhole = ::isWholeJournalReview
            ) { text -> text.takeIf { parseJournalReview(it) != null } }
            // The answer is kept as it came. An entry deleted meanwhile stays deleted.
            reply.value?.let { journal.saveReview(entry.entryId, it) }
            uiState = uiState.copy(error = reply.error)
        } finally {
            uiState = uiState.copy(checkingEntryId = null)
        }
    }

    fun open(entry: JournalEntry) {
        uiState = uiState.copy(openEntryId = entry.entryId, error = null)
    }

    fun close() {
        uiState = uiState.copy(openEntryId = null, error = null)
    }

    /** Deletes [entry]; a correction on its way is dropped with it. */
    fun delete(entry: JournalEntry, onDeleted: () -> Unit) {
        if (uiState.checkingEntryId == entry.entryId) {
            checkJob?.cancel()
            uiState = uiState.copy(checkingEntryId = null)
        }
        viewModelScope.launch {
            journal.delete(entry)
            if (uiState.openEntryId == entry.entryId) close()
            onDeleted()
        }
    }

    fun restore(entry: JournalEntry) {
        viewModelScope.launch { journal.restore(entry) }
    }

    /** Saves [mistake] as a card: what it means on the front, the right form on the back, and why as its note. */
    fun saveMistake(mistake: JournalMistake, onSaved: (AddedCard) -> Unit) {
        if (uiState.isSaved(mistake)) return
        val key = studioCardKey(mistake.right)
        uiState = uiState.copy(savedMistakes = uiState.savedMistakes + key)
        viewModelScope.launch {
            saveCard(mistake)?.let(onSaved)
        }
    }

    /** Saves every mistake of [mistakes] not saved yet; [onSaved] gets their keys and the cards added. */
    fun saveAllMistakes(mistakes: List<JournalMistake>, onSaved: (keys: List<String>, added: List<AddedCard>) -> Unit) {
        val pending = mistakes.filterNot { uiState.isSaved(it) }.distinctBy { studioCardKey(it.right) }
        if (pending.isEmpty()) return
        val keys = pending.map { studioCardKey(it.right) }
        uiState = uiState.copy(savedMistakes = uiState.savedMistakes + keys)
        viewModelScope.launch {
            val added = pending.mapNotNull { saveCard(it) }
            if (added.isNotEmpty()) onSaved(keys, added)
        }
    }

    fun undoSaves(keys: List<String>, added: List<AddedCard>) {
        viewModelScope.launch {
            flashcards.undoAddAll(added)
            uiState = uiState.copy(savedMistakes = uiState.savedMistakes - keys.toSet())
        }
    }

    private suspend fun saveCard(mistake: JournalMistake): AddedCard? {
        val why = mistake.why.takeIf { it.isNotEmpty() }?.let { " $it" }.orEmpty()
        return saveStudioCard(flashcards, settings, coastId, StudioIsland.Writing, mistake.meaning, mistake.right, note = "You wrote \"${mistake.wrong}\".$why")
    }

    private fun tooLongOnPhone(): String =
        "${TranslationProvider.LocalAi.label} checks entries of up to $JOURNAL_ENTRY_LIMIT_ON_PHONE characters. " +
            "Shorten this one in a new entry, or pick a cloud provider in Settings."
}
