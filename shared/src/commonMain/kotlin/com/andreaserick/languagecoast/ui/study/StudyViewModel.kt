package com.andreaserick.languagecoast.ui.study

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andreaserick.languagecoast.data.AiConnection
import com.andreaserick.languagecoast.data.AiReply
import com.andreaserick.languagecoast.data.AlternativeVerdict
import com.andreaserick.languagecoast.data.AskAi
import com.andreaserick.languagecoast.data.BONUS_NEW_SENTENCES
import com.andreaserick.languagecoast.data.CardExchange
import com.andreaserick.languagecoast.data.CardEdit
import com.andreaserick.languagecoast.data.CardVerdict
import com.andreaserick.languagecoast.data.Cloze
import com.andreaserick.languagecoast.data.DailyPlan
import com.andreaserick.languagecoast.data.DeletedContent
import com.andreaserick.languagecoast.data.Flashcard
import com.andreaserick.languagecoast.data.FlashcardRepository
import com.andreaserick.languagecoast.data.Grade
import com.andreaserick.languagecoast.data.LanguageIsland
import com.andreaserick.languagecoast.data.Languages
import com.andreaserick.languagecoast.data.PlacedCard
import com.andreaserick.languagecoast.data.Rank
import com.andreaserick.languagecoast.data.SettingsDefaults
import com.andreaserick.languagecoast.data.SettingsRepository
import com.andreaserick.languagecoast.data.StarterBundle
import com.andreaserick.languagecoast.data.SuggestedSentence
import com.andreaserick.languagecoast.data.TranslationProvider
import com.andreaserick.languagecoast.data.Translator
import com.andreaserick.languagecoast.data.buildAlternativeCheckPrompt
import com.andreaserick.languagecoast.data.buildCardCheckPrompt
import com.andreaserick.languagecoast.data.buildCardQuestionPrompt
import com.andreaserick.languagecoast.data.buildCardReadingPrompt
import com.andreaserick.languagecoast.data.buildExplainPrompt
import com.andreaserick.languagecoast.data.clozeOf
import com.andreaserick.languagecoast.data.Pace
import com.andreaserick.languagecoast.data.DailyContext
import com.andreaserick.languagecoast.data.StudyScope
import com.andreaserick.languagecoast.data.engineReady
import com.andreaserick.languagecoast.data.practiceAllOrder
import com.andreaserick.languagecoast.data.startSession
import com.andreaserick.languagecoast.data.isSameSentence
import com.andreaserick.languagecoast.data.parseAlternativeCheck
import com.andreaserick.languagecoast.data.parseCardAnswer
import com.andreaserick.languagecoast.data.parseCardCheck
import com.andreaserick.languagecoast.data.parseCardReading
import com.andreaserick.languagecoast.data.reviewOutcomes
import com.andreaserick.languagecoast.navigation.StudyScreenRoute
import com.andreaserick.languagecoast.speech.Speaker
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.Instant

/** How a card is answered: flipped, typed in full, or typed into a gap in the translation. */
enum class StudyMode { Flip, Type, Cloze }

/** An explanation of a word on the current card, asked from the AI provider. */
data class WordExplanation(
    val word: String,
    val sentence: String,
    val providerLabel: String,
    val text: String? = null,
    val error: String? = null,
    /** Why no word can be explained (no AI service set up, or one that only translates); null when one can. */
    val unavailable: String? = null,
    /** The language the word and its sentence are in. */
    val targetLanguage: String = ""
) {
    val isLoading: Boolean get() = text == null && error == null && unavailable == null
}

/** A check of a card's translation, asked from the AI provider; see [CardVerdict]. */
data class CardCheck(
    val cardId: Int,
    val nativeText: String,
    val targetText: String,
    val providerLabel: String,
    val verdict: CardVerdict? = null,
    /** The translation read back word for word into the user's language, for them to compare; null until (or unless) the provider gives one. */
    val readsAs: String? = null,
    val error: String? = null,
    /** Why no card can be checked (no AI service set up, or one that only translates); null when one can. */
    val unavailable: String? = null,
    /** The language the card's translation is in, which another translation is asked for in. */
    val targetLanguage: String = "",
    /** Whether the provider can be asked about another translation: it is set up and is a language model. */
    val canAskAlternative: Boolean = false,
    /** The user's own translation they asked about ("is this correct as well?"), if they did. */
    val alternative: AlternativeCheck? = null
) {
    val isLoading: Boolean get() = verdict == null && error == null && unavailable == null
}

/**
 * Another translation of a card that the user asked the AI provider about; see [AlternativeVerdict].
 *
 * @property text What the user typed.
 * @property saved The sentence that was added to the card's alternatives, once one was: [text], or the
 *     provider's correction of it.
 */
data class AlternativeCheck(
    val text: String,
    val verdict: AlternativeVerdict? = null,
    val error: String? = null,
    val saved: String? = null
) {
    val isLoading: Boolean get() = verdict == null && error == null

    /** The sentence [StudyViewModel.saveAlternative] would add to the card: the user's if it is right, else its correction. */
    val savable: String?
        get() = when (verdict) {
            is AlternativeVerdict.Correct -> text
            is AlternativeVerdict.Incorrect -> verdict.corrected
            else -> null
        }
}

/**
 * The questions the user asked the AI provider about a card, newest last; see [StudyViewModel.askAboutCard].
 *
 * @property unavailable Why nothing can be asked (no provider set up, or one that only translates); null when it can.
 */
data class CardQuestions(
    val cardId: Int,
    val nativeText: String,
    val targetText: String,
    val providerLabel: String,
    val unavailable: String? = null,
    val asked: List<AskedQuestion> = emptyList(),
    /** The language the card's translation is in. */
    val targetLanguage: String = ""
) {
    /** Whether a question is still waiting for its answer; the next one can be asked once it has it. */
    val isAsking: Boolean get() = asked.lastOrNull()?.isLoading == true
}

/** A question about a card, with the provider's answer or why there is none. */
data class AskedQuestion(val question: String, val answer: String? = null, val error: String? = null) {
    val isLoading: Boolean get() = answer == null && error == null
}

data class StudyUiState(
    /** The island's name, or the session's title for the other scopes ("Today's review"). */
    val islandName: String = "",
    val scope: StudyScope = StudyScope.Island,
    val isLoading: Boolean = true,
    /** Whether the session's scope has any cards in the database at all. */
    val hasCards: Boolean = false,
    /** Cards still left in this session, in study order. */
    val sessionCards: List<PlacedCard> = emptyList(),
    /** Number of cards the session started with. */
    val totalCards: Int = 0,
    val currentIndex: Int = 0,
    val mode: StudyMode = StudyMode.Flip,
    val isSessionComplete: Boolean = false,
    /** The scope has cards, but none were due (or leaky) when the session started. */
    val isCaughtUp: Boolean = false,
    /** Days until the scope's next card is due, or null if none is scheduled. */
    val nextDueInDays: Int? = null,
    /** Days until the current card would be due again after each grade. */
    val gradeIntervals: Map<Grade, Int> = emptyMap(),
    /** How many times "Again" was pressed in this session. */
    val againCount: Int = 0,
    val streakCount: Int = 0,
    val nativeLanguage: String = SettingsDefaults.NATIVE_LANGUAGE,
    /** The language of the scope's coast, for sessions on one coast; blank across coasts. */
    val scopeLanguage: String = "",
    /** Languages the phone has a voice for. */
    val spokenLanguages: Set<String> = emptySet(),
    /** Every island, so a card can be moved to another island on its coast when editing it. */
    val allIslands: List<LanguageIsland> = emptyList(),
    /** Cards are shown in the coast's language and answered in [nativeLanguage], training recognition instead of recall. */
    val isReversed: Boolean = false,
    /** An explanation being shown (or fetched) for a word on the current card. */
    val explanation: WordExplanation? = null,
    /** A check of a card's translation being shown (or fetched). */
    val cardCheck: CardCheck? = null,
    /** The questions asked about a card, while their sheet is open. */
    val cardQuestions: CardQuestions? = null,
    /** In a daily session: the new sentence being offered, once the due cards are done; null while reviewing. */
    val learning: SuggestedSentence? = null,
    /** New sentences the daily session started with, and how many are still to be offered. */
    val learnTotal: Int = 0,
    val learnLeft: Int = 0,
    /** New sentences the user kept in this session (they became cards). */
    val keptCount: Int = 0,
    /** In a daily session: the card being introduced (one on the coast that was never studied), once the due cards are done. */
    val introducing: PlacedCard? = null,
    /** Cards the daily session set out to introduce, and how many are still to come. */
    val introTotal: Int = 0,
    val introLeft: Int = 0,
    /** Cards introduced in this session that the user is learning (not the ones they said they knew). */
    val learnedCount: Int = 0,
    /** The daily session was shrunk because the user was away for days. */
    val isWelcomeBack: Boolean = false,
    /** Whether the scope has any card to practice; a coast without cards has none after every new sentence was skipped. */
    val canPracticeAll: Boolean = true,
    /**
     * A daily session that is the user's first ever (nothing was studied before it started). Its end screen
     * says where the cards live and offers a bonus round, so install day doesn't end after a minute.
     */
    val isFirstSession: Boolean = false,
    /** New items a bonus round could offer now: never-studied cards on the coast and prepared sentences, up to [BONUS_NEW_SENTENCES]. */
    val bonusAvailable: Int = 0,
    /** The pace picked in Settings, for the pace sheet on the first session's end screen. */
    val pace: Pace = Pace.Steady,
    /** Cards on the session's coast that were never studied, which the pace sheet says how long take. */
    val newWaiting: Int = 0,
    /** Whether an AI service is set up that can explain a word; without one a tapped word only leads to the dictionary. */
    val canExplain: Boolean = false
) {
    val currentPlaced: PlacedCard? get() = sessionCards.getOrNull(currentIndex)
    val currentCard: Flashcard? get() = currentPlaced?.card
    val canGoBack: Boolean get() = currentIndex > 0
    val canGoForward: Boolean get() = currentIndex < sessionCards.size - 1
    val isTypingMode: Boolean get() = mode == StudyMode.Type

    /** The language of the current card's coast (or of the scope's coast before the first card). */
    val targetLanguage: String get() = currentPlaced?.language ?: scopeLanguage

    /** Whether the phone has a voice to read [targetLanguage] aloud. */
    val canSpeak: Boolean get() = targetLanguage in spokenLanguages

    /** The islands on the current card's coast, which the card can be moved to when editing it. */
    val coastIslands: List<LanguageIsland> get() = currentPlaced?.let { placed -> allIslands.filter { it.coastId == placed.coastId } }.orEmpty()

    /**
     * Whether the current card's language puts spaces between its words. Fill gap and tapping a word need
     * that, so they are left out where it doesn't (Japanese).
     */
    val hasSpacedWords: Boolean get() = Languages.isSpaceSeparated(targetLanguage)

    /** How the current card is answered: [mode], or typed in full where Fill gap has no words to blank. */
    val cardMode: StudyMode get() = if (mode == StudyMode.Cloze && !hasSpacedWords) StudyMode.Type else mode

    /** The current card's translation with its key word blanked, in [StudyMode.Cloze]; null when it is a single word. */
    val cloze: Cloze? get() = if (cardMode == StudyMode.Cloze) currentCard?.let { clozeOf(it.targetText) } else null

    /**
     * Whether a completed session counts as a day studied. One in which every offered sentence was skipped
     * doesn't: nothing was reviewed, introduced or kept.
     */
    val countsAsStudied: Boolean get() = totalCards > 0 || keptCount > 0 || introTotal > 0

    /** Share of the session already done: cards passed (graded anything but "Again") and new sentences decided, from 0 to 1. */
    val progress: Float get() {
        val steps = totalCards + learnTotal + introTotal
        return if (steps == 0) 0f else ((totalCards - sessionCards.size) + (learnTotal - learnLeft) + (introTotal - introLeft)).toFloat() / steps
    }
}

/**
 * Runs a study session over the cards in its [StudyScope]: an island's or a coast's due cards, today's
 * due cards across every coast, the leaky words, or a coast's daily session. Every grade reschedules the
 * card with [reviewOutcomes]; "Again" also moves it to the end of the session, any other grade removes it.
 * A daily session reviews a capped number of due cards, then introduces the coast's cards that were never
 * studied (as many as the user's [Pace] allows) and offers its new sentences one by one; what the user takes
 * on is practiced once before the session is complete. Sessions over a whole coast or every coast review
 * only: cards never studied wait for a daily session, or for their island to be opened.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StudyViewModel(
    savedStateHandle: SavedStateHandle,
    private val flashcards: FlashcardRepository,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val timeZone: TimeZone,
    private val speaker: Speaker,
    private val translator: Translator
) : ViewModel() {

    // Populated by Navigation from the StudyScreenRoute properties.
    private val scope: StudyScope = StudyScope.fromKey(savedStateHandle["scope"])
    private val islandId: Int = savedStateHandle["islandId"] ?: 0
    /** The coast of a coast or daily session; 0 for the other scopes. */
    val coastId: Int = savedStateHandle["coastId"] ?: 0
    private val title: String = savedStateHandle["islandName"] ?: ""
    /** Above 0 for a bonus round (see [StudyScreenRoute.bonus]): no reviews, up to this many new items. */
    private val bonusNew: Int = savedStateHandle["bonusNew"] ?: 0

    /** Asks the AI provider picked in Settings: to explain a word, check a card, answer a question. */
    private val ai = AskAi(translator, settings)

    /**
     * Where each fresh read of the scope's cards is looked through: off the screen's thread, since a coast can
     * hold hundreds of thousands of cards and every grade reads them again. It is read each time there is work,
     * so a test can set its own before the session starts.
     */
    var background: CoroutineDispatcher = Dispatchers.Default

    /** One read of the scope's cards with what the session takes from all of them, worked out once per read. */
    private class ScopeCards(val cards: List<PlacedCard>) {
        val byId: Map<Int, PlacedCard> = cards.associateBy { it.card.cardId }
        val languages: Set<String> = cards.mapTo(HashSet()) { it.language }
        val newCount: Int = cards.count { it.card.due == null }
    }

    private data class Session(
        /** Every card in the scope, whether in the session or not. */
        val allCards: List<PlacedCard> = emptyList(),
        /** The languages of [allCards]. */
        val languages: Set<String> = emptySet(),
        /** How many of [allCards] were never studied. */
        val newCount: Int = 0,
        val cards: List<PlacedCard> = emptyList(),
        val total: Int = 0,
        val index: Int = 0,
        val againCount: Int = 0,
        val isStarted: Boolean = false,
        val isLoading: Boolean = true,
        val mode: StudyMode = StudyMode.Flip,
        /** The islands the session's cards came from, marked studied when it is completed. */
        val islandIds: Set<Int> = emptySet(),
        /** New sentences still to offer (daily sessions). */
        val learnQueue: List<SuggestedSentence> = emptyList(),
        val learnTotal: Int = 0,
        /** Sentences kept so far, practiced once the last one is decided. */
        val kept: List<PlacedCard> = emptyList(),
        val keptCount: Int = 0,
        /** Kept sentences still being saved as cards; the practice round waits for them. */
        val pendingKeeps: Int = 0,
        val plan: DailyPlan? = null,
        /** Cards never studied still to introduce (daily sessions). */
        val introQueue: List<PlacedCard> = emptyList(),
        val introTotal: Int = 0,
        val learnedCount: Int = 0
    ) {
        /** Nothing left to review, introduce, offer or practice (and there was something to begin with). */
        val isComplete: Boolean
            get() = isStarted && cards.isEmpty() && introQueue.isEmpty() && learnQueue.isEmpty() && kept.isEmpty() && pendingKeeps == 0 &&
                (total > 0 || learnTotal > 0 || introTotal > 0)

        /** The scope has cards, but the session had nothing to do from the start. */
        val isCaughtUp: Boolean
            get() = isStarted && allCards.isNotEmpty() && total == 0 && learnTotal == 0 && introTotal == 0

        /** The card to introduce: once the due cards are done, the next in the queue. */
        val introducing: PlacedCard? get() = if (cards.isEmpty()) introQueue.firstOrNull() else null

        /** The new sentence to offer: once the due cards are done and the coast's own new cards introduced, the next in the queue. */
        val learning: SuggestedSentence? get() = if (cards.isEmpty() && introQueue.isEmpty()) learnQueue.firstOrNull() else null
    }

    /** The coast's language for a daily session, which may have no cards yet to read it from. */
    private var dailyLanguage: String = ""

    private val session = MutableStateFlow(Session())

    private val _rankUp = MutableStateFlow<Rank?>(null)

    /** A rank the session just finished has earned, to celebrate; null once seen or when none was reached. */
    val rankUp: StateFlow<Rank?> = _rankUp

    /** The rank-up has been seen. */
    fun dismissRankUp() {
        _rankUp.value = null
    }
    private val explanation = MutableStateFlow<WordExplanation?>(null)
    private var explainJob: Job? = null
    private val cardCheck = MutableStateFlow<CardCheck?>(null)
    private var checkJob: Job? = null
    private var alternativeJob: Job? = null
    private val cardQuestions = MutableStateFlow<CardQuestions?>(null)
    private var questionJob: Job? = null

    /** What the sheets over a session show. */
    private data class Sheets(val explanation: WordExplanation?, val cardCheck: CardCheck?, val cardQuestions: CardQuestions?)

    /** The languages of the session's coasts that have a voice. */
    private val spokenLanguages: Flow<Set<String>> = session
        .map { s -> s.languages + listOfNotNull(dailyLanguage.takeIf { it.isNotEmpty() }) }
        .distinctUntilChanged()
        .flatMapLatest { languages ->
            if (languages.isEmpty()) flowOf(emptySet())
            else combine(languages.map { language -> speaker.canSpeak(language).map { language to it } }) { pairs ->
                pairs.filter { it.second }.mapTo(HashSet()) { it.first }
            }
        }

    /** Prepared sentences still in the coast's pool, live, so the end screen knows whether a bonus round has any to offer. */
    private val poolSize: Flow<Int> =
        if (scope == StudyScope.Daily) flashcards.observeSuggestions(coastId).map { it.size }.distinctUntilChanged() else flowOf(0)

    /** Whether the provider picked in Settings can be asked about words: it is set up, and does more than translate. */
    private val canExplain: Flow<Boolean> =
        combine(settings.translationProvider, settings.engineReady()) { provider, ready -> ready && provider != TranslationProvider.OnDevice }
            .distinctUntilChanged()

    /** What the screen shows besides the session and its sheets that comes from elsewhere. */
    private data class Surroundings(val spoken: Set<String>, val islands: List<LanguageIsland>, val poolSize: Int, val pace: Pace, val canExplain: Boolean)

    val uiState: StateFlow<StudyUiState> = combine(
        combine(session, explanation, cardCheck, cardQuestions) { s, e, c, q -> s to Sheets(e, c, q) },
        settings.nativeLanguage,
        combine(spokenLanguages, flashcards.observeAllIslands(), poolSize, settings.pace, canExplain) { spoken, islands, pool, pace, canExplain ->
            Surroundings(spoken, islands, pool, pace, canExplain)
        },
        settings.streakCount,
        settings.studyReversed
    ) { (s, sheets), nativeLanguage, surroundings, streak, reversed ->
        val (spoken, islands) = surroundings
        val now = clock.now()
        val newWaiting = if (scope == StudyScope.Daily) s.newCount else 0
        StudyUiState(
            islandName = title,
            scope = scope,
            isLoading = s.isLoading,
            hasCards = s.allCards.isNotEmpty() || s.learnTotal > 0 || s.keptCount > 0,
            introducing = s.introducing,
            introTotal = s.introTotal,
            introLeft = s.introQueue.size,
            learnedCount = s.learnedCount,
            sessionCards = s.cards,
            totalCards = s.total,
            currentIndex = s.index,
            mode = s.mode,
            isSessionComplete = s.isComplete,
            isCaughtUp = s.isCaughtUp,
            // Only the end screens say when the next card is due, so it isn't worked out from every card after each grade.
            nextDueInDays = if (s.isComplete || s.isCaughtUp) daysUntilNextDue(s.allCards.map { it.card }, now) else null,
            gradeIntervals = s.cards.getOrNull(s.index)
                ?.let { placed -> reviewOutcomes(placed.card, now, timeZone).mapValues { it.value.intervalDays } }
                .orEmpty(),
            againCount = s.againCount,
            streakCount = streak,
            nativeLanguage = nativeLanguage,
            scopeLanguage = when (scope) {
                StudyScope.Island, StudyScope.Coast -> s.allCards.firstOrNull()?.language.orEmpty()
                StudyScope.Daily -> dailyLanguage
                else -> ""
            },
            spokenLanguages = spoken,
            allIslands = islands,
            isReversed = reversed,
            explanation = sheets.explanation,
            cardCheck = sheets.cardCheck,
            cardQuestions = sheets.cardQuestions,
            learning = s.learning,
            learnTotal = s.learnTotal,
            learnLeft = s.learnQueue.size,
            keptCount = s.keptCount,
            isWelcomeBack = s.plan?.isWelcomeBack == true,
            canPracticeAll = s.allCards.isNotEmpty(),
            isFirstSession = isFirstSession,
            // The same order a daily session takes new items in: the coast's own cards, then prepared sentences.
            bonusAvailable = minOf(BONUS_NEW_SENTENCES, newWaiting + surroundings.poolSize),
            pace = surroundings.pace,
            newWaiting = newWaiting,
            canExplain = surroundings.canExplain
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StudyUiState(islandName = title, scope = scope))

    /** What a daily session is sized by, read once before it starts. */
    private var dailySuggestions: List<SuggestedSentence> = emptyList()
    private var lastStudy: LocalDate? = null
    private var pace: Pace = Pace.Steady

    /** Whether this daily session is the user's first ever; a bonus round never is. Read before the session starts. */
    private var isFirstSession: Boolean = false

    init {
        viewModelScope.launch {
            if (scope == StudyScope.Daily) {
                dailyLanguage = flashcards.observeCoast(coastId).first()?.language.orEmpty()
                dailySuggestions = StarterBundle.inOfferOrder(
                    flashcards.observeSuggestions(coastId).first(), settings.nativeLanguage.first(), dailyLanguage
                )
                lastStudy = settings.lastStudyDate.first()
                pace = settings.pace.first()
                isFirstSession = lastStudy == null && bonusNew == 0
            }
            // A newer read replaces one still being looked through, so quick grades don't queue up whole-coast work.
            // A few hundred cards take no time to look through, so only more than that leave the screen's thread.
            scopeCards()
                .mapLatest { cards -> if (cards.size < OFF_MAIN_FROM) ScopeCards(cards) else withContext(background) { ScopeCards(cards) } }
                .collect(::onCardsChanged)
        }
    }

    /**
     * The cards of the session's scope. An island or a coast reads only its own cards, so grading one doesn't
     * read every card of every coast again.
     */
    private fun scopeCards(): Flow<List<PlacedCard>> = when (scope) {
        StudyScope.Island -> flashcards.getPlacedCardsForIsland(islandId)
        StudyScope.Coast, StudyScope.Daily -> flashcards.getPlacedCardsForCoast(coastId)
        StudyScope.Today, StudyScope.Leaky -> flashcards.observeAllCards()
    }

    /**
     * Starts the session once the cards first load; later updates only refresh or drop cards already in it.
     * A daily session also starts on a coast without cards, since it may still have new sentences to offer.
     */
    private fun onCardsChanged(scopeCards: ScopeCards) = updateSession { s ->
        val cards = scopeCards.cards
        if (!s.isStarted && (cards.isNotEmpty() || scope == StudyScope.Daily)) {
            val daily = if (scope == StudyScope.Daily) DailyContext(dailySuggestions, lastStudy, pace, bonusNew) else null
            val start = startSession(scope, cards, clock.now().toEpochMilliseconds(), clock.todayIn(timeZone), daily)
            val opening = start.opening
            val introQueue = start.intro
            val learnQueue = start.learn
            val plan = start.plan
            s.copy(
                introQueue = introQueue,
                introTotal = introQueue.size,
                allCards = cards,
                languages = scopeCards.languages,
                newCount = scopeCards.newCount,
                cards = opening,
                total = opening.size,
                index = 0,
                isStarted = true,
                isLoading = false,
                islandIds = opening.mapTo(HashSet()) { it.card.islandId },
                learnQueue = learnQueue,
                learnTotal = learnQueue.size,
                plan = plan
            )
        } else {
            // Keep the session order, but use the saved cards and drop those deleted from the database.
            val byId = scopeCards.byId
            val kept = s.cards.mapNotNull { byId[it.card.cardId] }
            val intro = s.introQueue.mapNotNull { byId[it.card.cardId] }
            s.copy(
                allCards = cards, languages = scopeCards.languages, newCount = scopeCards.newCount,
                cards = kept, total = s.total - (s.cards.size - kept.size), introQueue = intro, isLoading = false
            )
        }
    }

    /** Reads the current card's translation aloud. */
    fun speakAnswer() {
        uiState.value.currentCard?.let { speak(it.targetText) }
    }

    /** Reads [text] (e.g. one of the current card's alternatives) aloud in the coast's language. */
    fun speak(text: String) {
        val state = uiState.value
        if (state.canSpeak) speaker.speak(text, state.targetLanguage)
    }

    /**
     * Makes [alternative] the current card's translation. The previous translation takes its place
     * among the alternatives, so the user can switch back.
     */
    fun makeMainTranslation(alternative: String) {
        val card = uiState.value.currentCard ?: return
        if (alternative !in card.alternatives) return
        val alternatives = card.alternatives.map { if (it == alternative) card.targetText else it }
        // The session's cards re-emit with the updated card, which replaces it in the session.
        viewModelScope.launch { flashcards.updateTranslation(card.cardId, alternative, alternatives) }
    }

    /**
     * Saves [edit] to card [cardId]. A card moved to another island leaves an island session;
     * otherwise the session's cards re-emit it with the changes in place.
     */
    fun editCard(cardId: Int, edit: CardEdit) {
        viewModelScope.launch { flashcards.editCard(cardId, edit) }
    }

    /**
     * Grades the current card, saves its new schedule and moves on.
     *
     * @param cardId The card the grade was given for. A tap that arrives once another card is current (a quick
     *     second tap on a button that was just used) is ignored, instead of grading the card after it. Null
     *     grades whatever card is current.
     */
    fun onGrade(grade: Grade, cardId: Int? = null) {
        val placed = session.value.let { it.cards.getOrNull(it.index) } ?: return
        if (cardId != null && placed.card.cardId != cardId) return
        // Don't keep reading the old answer over the next card.
        speaker.stop()
        dismissExplanation()
        val reviewed = reviewOutcomes(placed.card, clock.now(), timeZone).getValue(grade).card
        updateSession { s ->
            val rest = s.cards.filterNot { it.card.cardId == placed.card.cardId }
            if (grade == Grade.Again) s.copy(cards = rest + placed.copy(card = reviewed), againCount = s.againCount + 1) else s.copy(cards = rest)
        }
        viewModelScope.launch { flashcards.saveReview(reviewed) }
    }

    /**
     * Keeps the new sentence being offered: it becomes a card on the session's coast (and leaves the pool),
     * to be practiced once the last sentence is decided.
     *
     * @param suggestionId The sentence the tap was for; a late second tap, once the next one is offered, is
     *     ignored. Null keeps whichever sentence is offered.
     */
    fun keepSuggestion(suggestionId: Int? = null) {
        val suggestion = session.value.learning ?: return
        if (suggestionId != null && suggestion.suggestionId != suggestionId) return
        speaker.stop()
        // Take it off the queue right away, so a second tap can't keep it twice.
        updateSession { s -> s.copy(learnQueue = s.learnQueue.drop(1), keptCount = s.keptCount + 1, pendingKeeps = s.pendingKeeps + 1) }
        viewModelScope.launch {
            var placed: PlacedCard? = null
            var islandId: Int? = null
            try {
                val added = flashcards.addFlashcard(
                    coastId, suggestion.nativeText, suggestion.targetText, suggestion.category, suggestion.emoji, suggestion.alternatives, suggestion.note
                )
                flashcards.removeSuggestion(suggestion.suggestionId)
                val island = added.createdIsland ?: flashcards.observeIslands(coastId).first().firstOrNull { it.islandId == added.card.islandId }
                if (island != null) {
                    placed = PlacedCard(added.card, island.name, island.emoji, coastId, dailyLanguage)
                    islandId = island.islandId
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.andreaserick.languagecoast.data.logError("StudyViewModel", "Failed to keep suggested sentence", e)
            } finally {
                updateSession { s ->
                    s.copy(
                        kept = if (placed != null) s.kept + placed else s.kept,
                        islandIds = if (islandId != null) s.islandIds + islandId else s.islandIds,
                        pendingKeeps = (s.pendingKeeps - 1).coerceAtLeast(0)
                    )
                }
            }
        }
    }

    /**
     * Takes on the card being introduced: it is practiced once the last new card and sentence are decided.
     *
     * @param cardId The card the tap was for; a late second tap, once the next card is introduced, is ignored.
     */
    fun learnIntroduced(cardId: Int? = null) {
        val placed = session.value.introducing ?: return
        if (cardId != null && placed.card.cardId != cardId) return
        speaker.stop()
        updateSession { s ->
            s.copy(introQueue = s.introQueue.drop(1), kept = s.kept + placed, islandIds = s.islandIds + placed.card.islandId, learnedCount = s.learnedCount + 1)
        }
    }

    /**
     * Says the card being introduced is known already: it is scheduled as an easy first review, days away,
     * and isn't practiced now. A speedrun shouldn't spend today on what the user can already say.
     *
     * @param cardId The card the tap was for; a late second tap, once the next card is introduced, is ignored.
     * @param onKnown Receives the card as it was, so [undoKnowIntroduced] can put it back.
     */
    fun knowIntroduced(cardId: Int? = null, onKnown: (PlacedCard) -> Unit = {}) {
        val placed = session.value.introducing ?: return
        if (cardId != null && placed.card.cardId != cardId) return
        speaker.stop()
        val reviewed = reviewOutcomes(placed.card, clock.now(), timeZone).getValue(Grade.Easy).card
        updateSession { s -> s.copy(introQueue = s.introQueue.drop(1), islandIds = s.islandIds + placed.card.islandId) }
        viewModelScope.launch { flashcards.saveReview(reviewed) }
        onKnown(placed)
    }

    /**
     * Takes back [knowIntroduced]: the card is never studied again, as it was, and is introduced next. Not
     * tied to this ViewModel's scope, so undo works after leaving the screen.
     */
    suspend fun undoKnowIntroduced(placed: PlacedCard) {
        updateSession { s ->
            if (s.introQueue.any { it.card.cardId == placed.card.cardId }) s else s.copy(introQueue = listOf(placed) + s.introQueue)
        }
        // Writes back the schedule it had: none.
        flashcards.saveReview(placed.card)
    }

    /**
     * Passes on the new sentence being offered; it isn't suggested again.
     *
     * @param suggestionId The sentence the tap was for; a late second tap, once the next one is offered, is ignored.
     * @param onSkipped Receives the sentence, so [undoSkipSuggestion] can offer it again.
     */
    fun skipSuggestion(suggestionId: Int? = null, onSkipped: (SuggestedSentence) -> Unit = {}) {
        val suggestion = session.value.learning ?: return
        if (suggestionId != null && suggestion.suggestionId != suggestionId) return
        speaker.stop()
        updateSession { s -> s.copy(learnQueue = s.learnQueue.drop(1)) }
        viewModelScope.launch { flashcards.skipSuggestion(suggestion.suggestionId) }
        onSkipped(suggestion)
    }

    /**
     * Takes back [skipSuggestion]: the sentence is back in the pool and offered next. Not tied to this
     * ViewModel's scope, so undo works after leaving the screen.
     */
    suspend fun undoSkipSuggestion(suggestion: SuggestedSentence) {
        updateSession { s ->
            if (s.learnQueue.any { it.suggestionId == suggestion.suggestionId }) s else s.copy(learnQueue = listOf(suggestion) + s.learnQueue)
        }
        // The pool can't clear a skip, so the sentence goes back in as it was before, under its own ID.
        flashcards.removeSuggestion(suggestion.suggestionId)
        flashcards.addSuggestions(listOf(suggestion.copy(skipped = false)))
    }

    /** Moves to the next card without grading the current one. */
    fun next() = updateSession { it.copy(index = it.index + 1) }

    /** Moves back to the previous card. */
    fun previous() = updateSession { it.copy(index = it.index - 1) }

    /**
     * Starts a session with every card of the scope, due or not (for [StudyScope.Leaky], every leaky card).
     * Grades still reschedule the cards.
     */
    fun practiceAll() = updateSession { s ->
        val all = practiceAllOrder(scope, s.allCards)
        s.copy(cards = all, total = all.size, index = 0, againCount = 0, islandIds = all.mapTo(HashSet()) { it.card.islandId })
    }

    /**
     * Switches between studying from the native language (recall) and from the coast's language (recognition).
     * Both directions share each card's schedule. Remembered for later sessions.
     */
    fun setReversed(reversed: Boolean) {
        viewModelScope.launch { settings.setStudyReversed(reversed) }
    }

    /** Stores [pace] for the sessions to come; this one keeps the size it started with. */
    fun setPace(pace: Pace) {
        viewModelScope.launch { settings.setPace(pace) }
    }

    /** Switches between revealing the answer and typing it. */
    fun setTypingMode(enabled: Boolean) = setMode(if (enabled) StudyMode.Type else StudyMode.Flip)

    /** Switches how cards are answered. */
    fun setMode(mode: StudyMode) = updateSession { it.copy(mode = mode) }

    /**
     * Asks the AI provider picked in Settings to explain [word] as used on the current card. The answer
     * (or why there is none) arrives in [StudyUiState.explanation].
     */
    fun explainWord(word: String) {
        val state = uiState.value
        val card = state.currentCard ?: return
        explainJob?.cancel()
        explainJob = viewModelScope.launch {
            val connection = ai.connect()
            explanation.value = WordExplanation(word, card.targetText, connection.provider.label, targetLanguage = state.targetLanguage)
            val reply: AiReply<String> = when (connection) {
                is AiConnection.Unavailable -> {
                    explanation.value = explanation.value?.copy(unavailable = connection.message)
                    return@launch
                }
                is AiConnection.Ready -> connection.ask(buildExplainPrompt(word, card.targetText, state.targetLanguage, state.nativeLanguage)) { it }
            }
            explanation.value = explanation.value?.takeIf { it.word == word }?.copy(text = reply.value, error = reply.error)
        }
    }

    /** Closes the word explanation. */
    fun dismissExplanation() {
        explainJob?.cancel()
        explanation.value = null
    }

    /**
     * Asks the AI provider picked in Settings to check the current card: first to read the translation back
     * word for word, then, as a native speaker would, whether it means what the card says and is what people
     * say. The reading and the verdict (or why there is none) arrive in [StudyUiState.cardCheck]; nothing
     * changes on the card until [applyCardCheck].
     */
    fun checkCard() {
        val state = uiState.value
        val placed = state.currentPlaced ?: return
        val card = placed.card
        checkJob?.cancel()
        alternativeJob?.cancel()
        checkJob = viewModelScope.launch {
            val connection = ai.connect()
            cardCheck.value = CardCheck(
                card.cardId, card.nativeText, card.targetText, connection.provider.label,
                targetLanguage = placed.language,
                canAskAlternative = connection is AiConnection.Ready
            )
            val reply: AiReply<CardVerdict> = when (connection) {
                is AiConnection.Unavailable -> {
                    cardCheck.value = cardCheck.value?.copy(unavailable = connection.message)
                    return@launch
                }
                is AiConnection.Ready -> {
                    // Read back before the model is told what the card should say; shown as soon as it is there.
                    val reading = connection.ask(buildCardReadingPrompt(card.targetText, placed.language, state.nativeLanguage)) {
                        parseCardReading(it, card.targetText)
                    }.value
                    cardCheck.value = cardCheck.value?.takeIf { it.cardId == card.cardId }?.copy(readsAs = reading)
                    val region = flashcards.observeCoast(placed.coastId).first()?.region
                    connection.ask(buildCardCheckPrompt(card.nativeText, card.targetText, state.nativeLanguage, placed.language, region, reading)) {
                        parseCardCheck(it, card.targetText)
                    }
                }
            }
            cardCheck.value = cardCheck.value?.takeIf { it.cardId == card.cardId }?.copy(verdict = reply.value, error = reply.error)
        }
    }

    /**
     * Makes the checked card's translation what the check suggested. A translation that was correct but not
     * what people say stays as an alternative, with the reason as the card's note; a wrong one is dropped,
     * so it is no longer accepted as an answer.
     *
     * @param onApplied Receives the card's ID and what it said before, so [restoreCard] can undo the change.
     */
    fun applyCardCheck(onApplied: (cardId: Int, previous: CardEdit) -> Unit = { _, _ -> }) {
        val check = cardCheck.value ?: return
        val verdict = check.verdict as? CardVerdict.Better ?: return
        val card = session.value.allCards.firstOrNull { it.card.cardId == check.cardId }?.card ?: return
        dismissCardCheck()
        onApplied(card.cardId, CardEdit(card.nativeText, card.targetText, card.alternatives, card.note, card.islandId))
        val previous = if (verdict.currentIsWrong) emptyList() else listOf(card.targetText)
        val alternatives = (previous + card.alternatives).filterNot { isSameSentence(it, verdict.better) }
        val note = listOfNotNull(verdict.reason.takeIf { it.isNotBlank() }, card.note).joinToString(" ").ifBlank { null }
        // The session's cards re-emit with the updated card, which replaces it in the session.
        viewModelScope.launch {
            flashcards.editCard(card.cardId, CardEdit(card.nativeText, verdict.better, alternatives, note, card.islandId))
        }
    }

    /**
     * Asks the AI provider whether [text], the user's own way of saying it, is a correct translation of the
     * checked card as well. The answer arrives in [CardCheck.alternative]; nothing changes on the card until
     * [saveAlternative]. A sentence the card already has is answered without asking.
     */
    fun askAlternative(text: String) {
        val check = cardCheck.value ?: return
        val proposed = text.trim()
        if (proposed.isEmpty() || !check.canAskAlternative) return
        val placed = session.value.allCards.firstOrNull { it.card.cardId == check.cardId } ?: return
        val card = placed.card
        alternativeJob?.cancel()
        if ((listOf(card.targetText) + card.alternatives).any { isSameSentence(it, proposed) }) {
            updateAlternative(check.cardId) { AlternativeCheck(proposed, verdict = AlternativeVerdict.OnTheCard) }
            return
        }
        updateAlternative(check.cardId) { AlternativeCheck(proposed) }
        val nativeLanguage = uiState.value.nativeLanguage
        alternativeJob = viewModelScope.launch {
            val region = flashcards.observeCoast(placed.coastId).first()?.region
            val reply = ai.ask(buildAlternativeCheckPrompt(card.nativeText, card.targetText, proposed, nativeLanguage, placed.language, region)) {
                parseAlternativeCheck(it, proposed)
            }
            updateAlternative(check.cardId) { asked -> if (asked?.text == proposed) asked.copy(verdict = reply.value, error = reply.error) else asked }
        }
    }

    /**
     * Adds the sentence the user asked about to the checked card's alternatives, so it is shown on the back
     * and counts as correct when typed: their own if the provider found it right, else the provider's
     * correction of it. What the provider said about how it differs joins the card's note, if it kept it
     * short: a small model's paragraph on the matter isn't a note.
     */
    fun saveAlternative() {
        val check = cardCheck.value ?: return
        val asked = check.alternative ?: return
        val sentence = asked.savable ?: return
        if (asked.saved != null) return
        val card = session.value.allCards.firstOrNull { it.card.cardId == check.cardId }?.card ?: return
        updateAlternative(check.cardId) { it?.copy(saved = sentence) }
        if ((listOf(card.targetText) + card.alternatives).any { isSameSentence(it, sentence) }) return
        val difference = (asked.verdict as? AlternativeVerdict.Correct)?.note?.takeIf { it.isNotBlank() && it.length <= MAX_SAVED_NOTE }
        val note = listOfNotNull(card.note, difference).joinToString(" ").ifBlank { null }
        // The session's cards re-emit with the updated card, which replaces it in the session.
        viewModelScope.launch {
            flashcards.editCard(card.cardId, CardEdit(card.nativeText, card.targetText, card.alternatives + sentence, note, card.islandId))
        }
    }

    /** Changes what was asked about another translation, if the check of card [cardId] is still open. */
    private fun updateAlternative(cardId: Int, transform: (AlternativeCheck?) -> AlternativeCheck?) {
        cardCheck.update { check -> if (check?.cardId == cardId) check.copy(alternative = transform(check.alternative)) else check }
    }

    /** Closes the card check, leaving the card as it is. */
    fun dismissCardCheck() {
        checkJob?.cancel()
        alternativeJob?.cancel()
        cardCheck.value = null
    }

    /**
     * Opens the questions about the current card, with none asked yet; see [askAboutCard]. Says right away
     * if the provider picked in Settings can't answer any.
     */
    fun openCardQuestions() {
        val placed = uiState.value.currentPlaced ?: return
        val card = placed.card
        questionJob?.cancel()
        questionJob = viewModelScope.launch {
            val connection = ai.connect()
            cardQuestions.value = CardQuestions(
                card.cardId, card.nativeText, card.targetText, connection.provider.label,
                (connection as? AiConnection.Unavailable)?.message, targetLanguage = placed.language
            )
        }
    }

    /**
     * Asks the AI provider picked in Settings [text], a question of the user's about the card whose questions
     * are open ("why 'dem' and not 'den'?"). The provider gets the card and what was asked about it before,
     * so a question can follow up on an answer. The answer (or why there is none) arrives in
     * [StudyUiState.cardQuestions]; one question is asked at a time.
     */
    fun askAboutCard(text: String) {
        val open = cardQuestions.value ?: return
        val question = text.trim()
        if (question.isEmpty() || open.unavailable != null || open.isAsking) return
        val placed = session.value.allCards.firstOrNull { it.card.cardId == open.cardId } ?: return
        val earlier = open.asked.mapNotNull { asked -> asked.answer?.let { CardExchange(asked.question, it) } }
        cardQuestions.value = open.copy(asked = open.asked + AskedQuestion(question))
        val nativeLanguage = uiState.value.nativeLanguage
        questionJob?.cancel()
        questionJob = viewModelScope.launch {
            val region = flashcards.observeCoast(placed.coastId).first()?.region
            val reply = ai.ask(buildCardQuestionPrompt(placed.card, nativeLanguage, placed.language, region, earlier, question), ::parseCardAnswer)
            cardQuestions.update { current ->
                val last = current?.asked?.lastOrNull()
                if (current == null || current.cardId != open.cardId || last?.question != question || !last.isLoading) current
                else current.copy(asked = current.asked.dropLast(1) + last.copy(answer = reply.value, error = reply.error))
            }
        }
    }

    /** Closes the questions about a card; what was asked isn't kept. */
    fun dismissCardQuestions() {
        questionJob?.cancel()
        cardQuestions.value = null
    }

    /** Deletes the current card; [onDeleted] receives it so the delete can be undone. */
    fun deleteCurrentCard(onDeleted: (DeletedContent) -> Unit) {
        val card = uiState.value.currentCard ?: return
        // The session's cards re-emit without the card, which removes it from the session.
        viewModelScope.launch { onDeleted(flashcards.deleteFlashcard(card)) }
    }

    /** Puts back a deleted card. Not tied to this ViewModel's scope, so undo works after leaving the screen. */
    suspend fun restore(content: DeletedContent) = flashcards.restore(content)

    /**
     * Puts card [cardId] back to [previous], e.g. what it said before [applyCardCheck]. Not tied to this
     * ViewModel's scope, so undo works after leaving the screen.
     */
    suspend fun restoreCard(cardId: Int, previous: CardEdit) = flashcards.editCard(cardId, previous)

    /**
     * Applies [transform] to the session, keeping the index in range.
     * When the last card of a session is graded, records the study session and marks its islands studied.
     */
    private fun updateSession(transform: (Session) -> Session) {
        val before = session.value
        val after = transform(before)
            .let { s ->
                // Once every new card and sentence is decided (and saved), the ones taken on are practiced.
                if (s.cards.isEmpty() && s.introQueue.isEmpty() && s.learnQueue.isEmpty() && s.pendingKeeps == 0 && s.kept.isNotEmpty()) {
                    s.copy(cards = s.kept, total = s.total + s.kept.size, kept = emptyList(), index = 0)
                } else s
            }
            .let { it.copy(index = it.index.coerceIn(0, maxOf(0, it.cards.lastIndex))) }
        session.value = after

        // Skipping every offered sentence ends the session too, but isn't a day studied.
        val justCompleted = !before.isComplete && after.isComplete && (after.total > 0 || after.keptCount > 0 || after.introTotal > 0)
        if (justCompleted) {
            viewModelScope.launch {
                val bestBefore = settings.bestStreak.first()
                settings.recordStudySession()
                Rank.reachedBetween(bestBefore, settings.bestStreak.first())?.let { _rankUp.value = it }
                val now = clock.now().toEpochMilliseconds()
                after.islandIds.forEach { flashcards.markIslandStudied(it, now) }
            }
        }
    }

    /** Stops reading aloud when the screen is left. */
    override fun onCleared() {
        speaker.stop()
    }

    private companion object {
        /** A provider's remark on an alternative becomes part of the card's note only up to this length. */
        const val MAX_SAVED_NOTE = 160

        /** From this many cards in the scope, each read of them is looked through off the screen's thread. */
        const val OFF_MAIN_FROM = 200
    }

    /** Days from [now] until the earliest card that isn't due yet becomes due, or null if there is none. */
    private fun daysUntilNextDue(cards: List<Flashcard>, now: Instant): Int? {
        val nextDue = cards.mapNotNull { it.due }.filter { it > now.toEpochMilliseconds() }.minOrNull() ?: return null
        val today = now.toLocalDateTime(timeZone).date
        return today.daysUntil(Instant.fromEpochMilliseconds(nextDue).toLocalDateTime(timeZone).date)
    }
}
