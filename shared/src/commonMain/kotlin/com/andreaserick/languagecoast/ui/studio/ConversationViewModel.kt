package com.andreaserick.languagecoast.ui.studio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andreaserick.languagecoast.data.AddedCard
import com.andreaserick.languagecoast.data.AskAi
import com.andreaserick.languagecoast.data.CONVERSATION_MEMORY_CHARS_ON_PHONE
import com.andreaserick.languagecoast.data.CONVERSATION_MESSAGE_LIMIT
import com.andreaserick.languagecoast.data.ConversationTurn
import com.andreaserick.languagecoast.data.FlashcardRepository
import com.andreaserick.languagecoast.data.ReplyIdea
import com.andreaserick.languagecoast.data.Scenario
import com.andreaserick.languagecoast.data.SettingsRepository
import com.andreaserick.languagecoast.data.Speaker
import com.andreaserick.languagecoast.data.StudioIsland
import com.andreaserick.languagecoast.data.Translator
import com.andreaserick.languagecoast.data.buildConversationPrompt
import com.andreaserick.languagecoast.data.buildReplyIdeasPrompt
import com.andreaserick.languagecoast.data.buildSentenceMeaningPrompt
import com.andreaserick.languagecoast.data.customScenario
import com.andreaserick.languagecoast.data.isWholeConversationReply
import com.andreaserick.languagecoast.data.islandEmoji
import com.andreaserick.languagecoast.data.parseConversationReply
import com.andreaserick.languagecoast.data.parseReplyIdeas
import com.andreaserick.languagecoast.data.parseSentenceMeaning
import com.andreaserick.languagecoast.data.studioCardKey
import com.andreaserick.languagecoast.data.topicScenario
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** One of the learner's topics, offered as a scene. */
data class TopicChoice(val name: String, val emoji: String)

/**
 * A role-play.
 *
 * @property scenario The scene being played, or null while the learner picks one.
 * @property isThinking The partner's next line is being written.
 * @property error Why the partner's last line couldn't be had; [ConversationViewModel.retry] asks again.
 * @property ideas Things the learner could say next, once asked for.
 * @property ideasError Why the ideas couldn't be had; asking for ideas again retries.
 * @property saveError Why the last turn couldn't be saved as a card.
 * @property savedTurns Turns saved as cards here, by [studioCardKey] of what they said.
 * @property islandCards The cards on the conversations' island, by [studioCardKey]: saved before, also on another day.
 */
data class ConversationUiState(
    val setup: StudioSetup? = null,
    val topics: List<TopicChoice> = emptyList(),
    val scenario: Scenario? = null,
    val turns: List<ConversationTurn> = emptyList(),
    val isThinking: Boolean = false,
    val error: String? = null,
    val ideas: List<ReplyIdea>? = null,
    val ideasLoading: Boolean = false,
    val ideasError: String? = null,
    val savingTurn: Int? = null,
    val saveError: String? = null,
    val savedTurns: Set<String> = emptySet(),
    val islandCards: Set<String> = emptySet(),
    val isMissing: Boolean = false
) {
    /**
     * Whether turn [index] can be saved as a card: a partner's line, or a learner's line once the partner has
     * answered it, and so checked it. A line not checked yet (or whose check failed) might be wrong.
     */
    fun canSave(index: Int): Boolean {
        val turn = turns.getOrNull(index) ?: return false
        return turn.speaker == Speaker.Partner || turns.getOrNull(index + 1)?.speaker == Speaker.Partner
    }

    /** Whether turn [index] is a card already, saved now or before. */
    fun isSaved(index: Int): Boolean {
        val key = turns.getOrNull(index)?.let { studioCardKey(it.spoken) } ?: return false
        return key in savedTurns || key in islandCards
    }

    /** Whether the learner has said anything yet: leaving then loses it, so the screen asks first. */
    val hasLearnerSpoken: Boolean get() = turns.any { it.speaker == Speaker.Learner }

    /** Whether ideas can be asked for now: there is a conversation, and the partner isn't answering. */
    val canAskForIdeas: Boolean get() = scenario != null && turns.isNotEmpty() && !isThinking && !ideasLoading
}

class ConversationViewModel(
    savedStateHandle: SavedStateHandle,
    private val flashcards: FlashcardRepository,
    private val settings: SettingsRepository,
    translator: Translator
) : ViewModel() {

    private val coastId: Int = checkNotNull(savedStateHandle["coastId"])
    private val levelName: String = savedStateHandle["level"] ?: ""
    private val askAi = AskAi(translator, settings)
    private var askJob: Job? = null
    private var ideasJob: Job? = null

    var uiState by mutableStateOf(ConversationUiState())
        private set

    init {
        viewModelScope.launch {
            val setup = loadStudioSetup(flashcards, settings, coastId, levelName)
            if (setup == null) {
                uiState = uiState.copy(isMissing = true)
                return@launch
            }
            // The studios' own islands are what came out of them, not topics to talk about.
            val studioIslands = studioIslandIds(flashcards, settings, coastId)
            val topics = flashcards.observeIslands(coastId).first()
                .filter { it.islandId !in studioIslands }
                .map { TopicChoice(it.name, islandEmoji(it)) }
            uiState = uiState.copy(setup = setup, topics = topics)
            observeStudioCardKeys(flashcards, settings, coastId, StudioIsland.Conversation).collect { uiState = uiState.copy(islandCards = it) }
        }
    }

    fun start(scenario: Scenario) {
        stopAsking()
        uiState = uiState.copy(scenario = scenario, turns = emptyList(), error = null, ideas = null, ideasLoading = false, ideasError = null, saveError = null, savedTurns = emptySet())
        askPartner()
    }

    fun startCustom(description: String) {
        if (description.isNotBlank()) start(customScenario(description))
    }

    fun startTopic(topic: TopicChoice) = start(topicScenario(topic.name, topic.emoji))

    /** Back to choosing a scene; the conversation is dropped. */
    fun leaveScene() {
        stopAsking()
        uiState = uiState.copy(
            scenario = null, turns = emptyList(), isThinking = false, error = null,
            ideas = null, ideasLoading = false, ideasError = null, saveError = null, savedTurns = emptySet()
        )
    }

    /** Sends the learner's [message]; false if it can't be sent now (empty, or the partner is still answering). */
    fun send(message: String): Boolean {
        val text = message.trim().take(CONVERSATION_MESSAGE_LIMIT)
        if (text.isEmpty() || uiState.isThinking || uiState.scenario == null) return false
        // Ideas on their way were for the line before this one.
        ideasJob?.cancel()
        uiState = uiState.copy(
            turns = uiState.turns + ConversationTurn(Speaker.Learner, text),
            ideas = null, ideasLoading = false, ideasError = null, error = null, saveError = null
        )
        askPartner()
        return true
    }

    /**
     * Asks the partner again after [ConversationUiState.error]: only when a line of theirs is missing (the learner
     * spoke last, or the scene hasn't opened), so the partner never answers or greets twice.
     */
    fun retry() {
        if (uiState.isThinking) return
        val last = uiState.turns.lastOrNull()
        if (last == null || last.speaker == Speaker.Learner) askPartner() else uiState = uiState.copy(error = null)
    }

    private fun askPartner() {
        val setup = uiState.setup ?: return
        val scenario = uiState.scenario ?: return
        val turns = uiState.turns
        val learnerMessage = turns.lastOrNull()?.takeIf { it.speaker == Speaker.Learner }?.text
        uiState = uiState.copy(isThinking = true, error = null)
        askJob = viewModelScope.launch {
            val reply = askAi.askWhole(
                prompt = { onPhone ->
                    buildConversationPrompt(
                        scenario, setup.level, setup.nativeLanguage, setup.targetLanguage, setup.region, setup.wording, turns,
                        historyChars = CONVERSATION_MEMORY_CHARS_ON_PHONE.takeIf { onPhone }
                    )
                },
                isWhole = ::isWholeConversationReply
            ) { parseConversationReply(it, learnerMessage, setup.targetLanguage) }
            val answer = reply.value
            if (answer == null) {
                uiState = uiState.copy(isThinking = false, error = reply.error)
                return@launch
            }
            val checked = if (learnerMessage != null) {
                turns.dropLast(1) + turns.last().copy(corrected = answer.corrected, note = answer.note)
            } else turns
            uiState = uiState.copy(
                turns = checked + ConversationTurn(Speaker.Partner, answer.reply, meaning = answer.meaning),
                isThinking = false
            )
        }
    }

    /** Asks for things the learner could say next; not while the partner is answering, whose line they would follow. */
    fun askForIdeas() {
        val setup = uiState.setup ?: return
        val scenario = uiState.scenario ?: return
        if (!uiState.canAskForIdeas) return
        val turns = uiState.turns
        uiState = uiState.copy(ideasLoading = true, ideasError = null, ideas = null)
        ideasJob = viewModelScope.launch {
            val historyChars = CONVERSATION_MEMORY_CHARS_ON_PHONE.takeIf { askAi.runsOnPhone() }
            val prompt = buildReplyIdeasPrompt(scenario, setup.level, setup.nativeLanguage, setup.targetLanguage, setup.region, turns, historyChars)
            val reply = askAi.ask(prompt, ::parseReplyIdeas)
            uiState = uiState.copy(ideas = reply.value, ideasLoading = false, ideasError = reply.error)
        }
    }

    fun dismissIdeas() {
        uiState = uiState.copy(ideas = null)
    }

    /**
     * Saves turn [index] as a card: the partner's line with its meaning, or the learner's line as corrected
     * (or as written, if it was right), translated first since a learner's line comes without a meaning.
     * A learner's line not checked yet can't be saved (see [ConversationUiState.canSave]).
     */
    fun saveTurn(index: Int, onSaved: (AddedCard) -> Unit) {
        val setup = uiState.setup ?: return
        val turn = uiState.turns.getOrNull(index) ?: return
        if (uiState.savingTurn != null || !uiState.canSave(index) || uiState.isSaved(index)) return
        val key = studioCardKey(turn.spoken)
        uiState = uiState.copy(savingTurn = index, saveError = null)
        viewModelScope.launch {
            val target = turn.spoken
            val meaning = turn.meaning ?: askAi.ask(buildSentenceMeaningPrompt(target, setup.nativeLanguage, setup.targetLanguage), ::parseSentenceMeaning).let { reply ->
                reply.value ?: run {
                    uiState = uiState.copy(savingTurn = null, saveError = reply.error)
                    return@launch
                }
            }
            val added = saveStudioCard(flashcards, settings, coastId, StudioIsland.Conversation, meaning, target, note = turn.note)
            uiState = uiState.copy(savingTurn = null, savedTurns = uiState.savedTurns + key)
            added?.let(onSaved)
        }
    }

    fun undoSave(added: AddedCard) {
        viewModelScope.launch {
            flashcards.undoAdd(added)
            uiState = uiState.copy(savedTurns = uiState.savedTurns - studioCardKey(added.card.targetText))
        }
    }

    private fun stopAsking() {
        askJob?.cancel()
        ideasJob?.cancel()
    }
}
