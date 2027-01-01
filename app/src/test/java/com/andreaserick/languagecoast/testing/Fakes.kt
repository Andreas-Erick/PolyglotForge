package com.andreaserick.languagecoast.testing

import com.andreaserick.languagecoast.data.CLOUD_PROVIDERS
import com.andreaserick.languagecoast.data.AddedCard
import com.andreaserick.languagecoast.data.BackupSettings
import com.andreaserick.languagecoast.data.CardEdit
import com.andreaserick.languagecoast.data.Coast
import com.andreaserick.languagecoast.data.CoastContent
import com.andreaserick.languagecoast.data.CoastSummary
import com.andreaserick.languagecoast.data.DeletedContent
import com.andreaserick.languagecoast.data.DueCounts
import com.andreaserick.languagecoast.data.Flashcard
import com.andreaserick.languagecoast.data.FlashcardRepository
import com.andreaserick.languagecoast.data.IslandSummary
import com.andreaserick.languagecoast.data.LanguageIsland
import com.andreaserick.languagecoast.data.PlacedCard
import com.andreaserick.languagecoast.data.Profile
import com.andreaserick.languagecoast.data.RecentCard
import com.andreaserick.languagecoast.data.ReminderSettings
import com.andreaserick.languagecoast.data.SettingsDefaults
import com.andreaserick.languagecoast.data.SettingsRepository
import com.andreaserick.languagecoast.data.StudioIsland
import com.andreaserick.languagecoast.data.JournalDao
import com.andreaserick.languagecoast.data.JournalEntry
import com.andreaserick.languagecoast.data.SuggestedSentence
import com.andreaserick.languagecoast.data.SunLocation
import com.andreaserick.languagecoast.data.TranslationProvider
import com.andreaserick.languagecoast.data.TranslationRequest
import com.andreaserick.languagecoast.data.TranslationResult
import com.andreaserick.languagecoast.data.Completion
import com.andreaserick.languagecoast.data.TranslationEngine
import com.andreaserick.languagecoast.data.Translator
import com.andreaserick.languagecoast.data.Worksheet
import com.andreaserick.languagecoast.data.WorksheetHistory
import com.andreaserick.languagecoast.data.rememberBrief
import com.andreaserick.languagecoast.data.BriefTasks
import com.andreaserick.languagecoast.data.WorksheetOptions
import com.andreaserick.languagecoast.data.recentCustomTasks
import com.andreaserick.languagecoast.data.rememberCustomTasks
import com.andreaserick.languagecoast.data.WorksheetPdf
import com.andreaserick.languagecoast.data.WorksheetPrinter
import com.andreaserick.languagecoast.data.WorksheetSourceCard
import com.andreaserick.languagecoast.data.emojiForCategory
import com.andreaserick.languagecoast.data.Level
import com.andreaserick.languagecoast.data.Pace
import com.andreaserick.languagecoast.data.levelKey
import com.andreaserick.languagecoast.data.Wording
import com.andreaserick.languagecoast.data.personalIslandKey
import com.andreaserick.languagecoast.data.starterTopicKey
import com.andreaserick.languagecoast.data.isDue
import com.andreaserick.languagecoast.notifications.ReminderScheduler
import com.andreaserick.languagecoast.speech.Speaker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Instant

/** A clock fixed at noon UTC on 2026-10-09 (a Friday). */
val TEST_CLOCK: Clock = object : Clock {
    override fun now() = Instant.parse("2026-10-09T12:00:00Z")
}

/** The time zone days are counted in for [TEST_CLOCK]. */
val TEST_TIME_ZONE = TimeZone.UTC

/** In-memory [FlashcardRepository]. */
class FakeFlashcardRepository : FlashcardRepository {
    val coasts = MutableStateFlow<List<Coast>>(emptyList())
    val islands = MutableStateFlow<List<LanguageIsland>>(emptyList())
    val cards = MutableStateFlow<List<Flashcard>>(emptyList())
    val suggestions = MutableStateFlow<List<SuggestedSentence>>(emptyList())

    override fun observeCoastSummaries(studiedSince: Long, now: Long): Flow<List<CoastSummary>> =
        combine(coasts, islands, cards) { coasts, islands, cards ->
            coasts.map { coast ->
                val coastIslands = islands.filter { it.coastId == coast.coastId }
                val islandIds = coastIslands.mapTo(HashSet()) { it.islandId }
                CoastSummary(
                    coast = coast,
                    islandCount = islandIds.size,
                    cardCount = cards.count { it.islandId in islandIds },
                    dueCount = cards.count { it.islandId in islandIds && isDue(it, now) },
                    newCount = cards.count { it.islandId in islandIds && it.due == null },
                    lastStudied = coastIslands.mapNotNull { it.lastStudied }.maxOrNull(),
                    islandsStudiedRecently = coastIslands.count { (it.lastStudied ?: Long.MIN_VALUE) >= studiedSince }
                )
            }
        }

    override fun observeCoasts(): Flow<List<Coast>> = coasts

    override fun observeCoast(coastId: Int): Flow<Coast?> =
        coasts.map { all -> all.firstOrNull { it.coastId == coastId } }

    override fun observeCoastForIsland(islandId: Int): Flow<Coast?> =
        combine(coasts, islands) { coasts, islands ->
            val island = islands.firstOrNull { it.islandId == islandId }
            coasts.firstOrNull { it.coastId == island?.coastId }
        }

    override suspend fun addCoast(language: String): Int =
        coasts.value.firstOrNull { it.language == language }?.coastId
            ?: seedCoast(nextId(coasts.value.map { it.coastId }), language).coastId

    override suspend fun deleteCoast(coast: Coast): DeletedContent {
        val coastIslands = islands.value.filter { it.coastId == coast.coastId }
        val ids = coastIslands.mapTo(HashSet()) { it.islandId }
        val content = DeletedContent(listOf(coast), coastIslands, cards.value.filter { it.islandId in ids })
        coasts.update { it - coast }
        islands.update { all -> all.filterNot { it.islandId in ids } }
        cards.update { all -> all.filterNot { it.islandId in ids } }
        return content
    }

    override suspend fun setCoastGoal(coastId: Int, goal: String?, region: String?) {
        coasts.update { all -> all.map { if (it.coastId == coastId) it.copy(goal = goal?.trim()?.ifBlank { null }, region = region?.trim()?.ifBlank { null }) else it } }
    }

    override suspend fun recordBankOffered(coastId: Int, count: Int) {
        coasts.update { all -> all.map { if (it.coastId == coastId) it.copy(bankOffered = it.bankOffered + count) else it } }
    }

    override fun observeSuggestions(coastId: Int): Flow<List<SuggestedSentence>> =
        suggestions.map { all -> all.filter { it.coastId == coastId && !it.skipped } }

    override suspend fun getAllSuggestions(coastId: Int): List<SuggestedSentence> = suggestions.value.filter { it.coastId == coastId }

    override suspend fun addSuggestions(suggestions: List<SuggestedSentence>) {
        this.suggestions.update { existing ->
            var nextId = nextId(existing.map { it.suggestionId })
            existing + suggestions.map { it.copy(suggestionId = nextId++) }
        }
    }

    override suspend fun skipSuggestion(suggestionId: Int) {
        suggestions.update { all -> all.map { if (it.suggestionId == suggestionId) it.copy(skipped = true) else it } }
    }

    override suspend fun removeSuggestion(suggestionId: Int) {
        suggestions.update { all -> all.filterNot { it.suggestionId == suggestionId } }
    }

    override suspend fun clearPendingSuggestions(coastId: Int, keep: List<String>) {
        suggestions.update { all -> all.filterNot { it.coastId == coastId && !it.skipped && it.nativeText !in keep } }
    }

    override fun observeIslands(coastId: Int): Flow<List<LanguageIsland>> =
        islands.map { all -> all.filter { it.coastId == coastId } }

    override fun observeIslandSummaries(coastId: Int, now: Long): Flow<List<IslandSummary>> =
        combine(islands, cards) { islands, cards ->
            islands.filter { it.coastId == coastId }.map { island ->
                val islandCards = cards.filter { it.islandId == island.islandId }
                IslandSummary(island, cardCount = islandCards.size, dueCount = islandCards.count { isDue(it, now) }, newCount = islandCards.count { it.due == null })
            }
        }

    override fun observeIsland(islandId: Int): Flow<LanguageIsland?> =
        islands.map { all -> all.firstOrNull { it.islandId == islandId } }

    override fun observeCards(islandId: Int): Flow<List<Flashcard>> =
        cards.map { all -> all.filter { it.islandId == islandId } }

    override suspend fun addFlashcard(
        coastId: Int,
        nativeText: String,
        targetText: String,
        category: String,
        emoji: String?,
        alternatives: List<String>,
        note: String?
    ): AddedCard {
        val existing = islands.value.firstOrNull { it.coastId == coastId && it.name == category }
        val island = existing ?: LanguageIsland(
            islandId = nextId(islands.value.map { it.islandId }),
            coastId = coastId,
            name = category,
            emoji = emoji ?: emojiForCategory(category)
        ).also { new -> islands.update { it + new } }
        val card = Flashcard(
            cardId = nextId(cards.value.map { it.cardId }),
            islandId = island.islandId,
            nativeText = nativeText,
            targetText = targetText,
            alternatives = alternatives,
            note = note
        )
        cards.update { it + card }
        return AddedCard(card, createdIsland = island.takeIf { existing == null })
    }

    override suspend fun undoAdd(added: AddedCard) {
        cards.update { it - added.card }
        val island = added.createdIsland ?: return
        if (cards.value.none { it.islandId == island.islandId }) islands.update { all -> all.filterNot { it.islandId == island.islandId } }
    }

    override suspend fun deleteIsland(island: LanguageIsland): DeletedContent {
        val content = DeletedContent(islands = listOf(island), cards = cards.value.filter { it.islandId == island.islandId })
        islands.update { all -> all.filterNot { it.islandId == island.islandId } }
        cards.update { all -> all.filterNot { it.islandId == island.islandId } }
        return content
    }

    override suspend fun deleteFlashcard(card: Flashcard): DeletedContent {
        cards.update { it - card }
        return DeletedContent(cards = listOf(card))
    }

    override suspend fun saveReview(card: Flashcard) {
        // Like the database: only the scheduling fields are written, so the card's texts stay as they are stored.
        cards.update { all ->
            all.map {
                if (it.cardId != card.cardId) it
                else it.copy(stability = card.stability, difficulty = card.difficulty, lastReviewed = card.lastReviewed, due = card.due, lapses = card.lapses)
            }
        }
    }

    override suspend fun updateTranslation(cardId: Int, targetText: String, alternatives: List<String>) {
        cards.update { all -> all.map { if (it.cardId == cardId) it.copy(targetText = targetText, alternatives = alternatives) else it } }
    }

    override suspend fun editCard(cardId: Int, edit: CardEdit) {
        cards.update { all ->
            all.map {
                if (it.cardId != cardId) it
                else it.copy(
                    nativeText = edit.nativeText,
                    targetText = edit.targetText,
                    alternatives = edit.alternatives,
                    note = edit.note,
                    islandId = edit.islandId
                )
            }
        }
    }

    override suspend fun countDue(now: Long): DueCounts =
        DueCounts(reviews = cards.value.count { it.due != null && isDue(it, now) }, newCards = cards.value.count { it.due == null })

    override suspend fun restore(content: DeletedContent) {
        coasts.update { (it + content.coasts).sortedBy { coast -> coast.coastId } }
        islands.update { (it + content.islands).sortedBy { island -> island.islandId } }
        cards.update { (it + content.cards).sortedBy { card -> card.cardId } }
    }

    override suspend fun markIslandStudied(islandId: Int, time: Long) {
        islands.update { all -> all.map { if (it.islandId == islandId) it.copy(lastStudied = time) else it } }
    }

    override suspend fun getAllContent(): List<CoastContent> = coasts.value.map { coast ->
        val coastIslands = islands.value.filter { it.coastId == coast.coastId }
        val ids = coastIslands.mapTo(HashSet()) { it.islandId }
        CoastContent(coast, coastIslands, cards.value.filter { it.islandId in ids })
    }

    override fun observeRecentCards(coastId: Int, limit: Int): Flow<List<RecentCard>> =
        combine(islands, cards) { islands, cards ->
            val coastIslands = islands.filter { it.coastId == coastId }.associateBy { it.islandId }
            cards.filter { it.islandId in coastIslands }.sortedByDescending { it.cardId }.take(limit).map { card ->
                val island = coastIslands.getValue(card.islandId)
                RecentCard(card, island.name, island.emoji)
            }
        }

    override fun observeAllCards(): Flow<List<PlacedCard>> =
        combine(coasts, islands, cards) { coasts, islands, cards ->
            val islandsById = islands.associateBy { it.islandId }
            val coastsById = coasts.associateBy { it.coastId }
            cards.mapNotNull { card ->
                val island = islandsById[card.islandId] ?: return@mapNotNull null
                val coast = coastsById[island.coastId] ?: return@mapNotNull null
                PlacedCard(card, island.name, island.emoji, coast.coastId, coast.language)
            }.sortedWith(compareBy({ it.coastId }, { it.islandName }, { it.card.cardId }))
        }

    override fun getPlacedCardsForCoast(coastId: Int): Flow<List<PlacedCard>> =
        observeAllCards().map { all -> all.filter { it.coastId == coastId } }

    override fun getPlacedCardsForIsland(islandId: Int): Flow<List<PlacedCard>> =
        observeAllCards().map { all -> all.filter { it.card.islandId == islandId } }

    override suspend fun getWorksheetCards(coastId: Int): List<WorksheetSourceCard> {
        val names = islands.value.filter { it.coastId == coastId }.associate { it.islandId to it.name }
        return cards.value
            .filter { it.islandId in names }
            .sortedWith(compareBy({ names.getValue(it.islandId) }, { it.cardId }))
            .map {
                WorksheetSourceCard(
                    it.islandId, names.getValue(it.islandId), it.targetText, it.nativeText, it.alternatives,
                    it.stability, it.difficulty, it.lastReviewed, it.lapses,
                    note = it.notes?.trim()?.takeIf(String::isNotEmpty) ?: it.note?.trim()?.takeIf(String::isNotEmpty)
                )
            }
    }

    override fun observeAllIslands(): Flow<List<LanguageIsland>> = islands

    override suspend fun replaceAll(coasts: List<Coast>, islands: List<LanguageIsland>, cards: List<Flashcard>) {
        this.coasts.value = coasts
        this.islands.value = islands
        this.cards.value = cards
    }

    /** Adds a coast with an explicit ID. */
    fun seedCoast(coastId: Int, language: String): Coast =
        Coast(coastId = coastId, language = language).also { new -> coasts.update { it + new } }

    /**
     * Seeds an island with cards whose native/target texts are "n<i>"/"t<i>".
     * The island goes on coast [coastId], which is created as a Spanish coast if it doesn't exist.
     * The cards are new (never studied) unless [studied], which makes them reviewed long ago and due.
     */
    fun seed(islandId: Int, cardCount: Int, coastId: Int = 1, studied: Boolean = false) {
        if (coasts.value.none { it.coastId == coastId }) seedCoast(coastId, "Spanish")
        islands.update { it + LanguageIsland(islandId = islandId, coastId = coastId, name = "Island $islandId") }
        cards.update { existing ->
            val firstId = nextId(existing.map { it.cardId })
            existing + (1..cardCount).map { i ->
                Flashcard(
                    cardId = firstId + i - 1, islandId = islandId, nativeText = "n$i", targetText = "t$i",
                    due = if (studied) 0L else null, lastReviewed = if (studied) 0L else null
                )
            }
        }
    }

    private fun nextId(ids: List<Int>) = (ids.maxOrNull() ?: 0) + 1
}

/** In-memory [SettingsRepository] that counts streak updates. */
class FakeSettingsRepository : SettingsRepository {
    override val nativeLanguage = MutableStateFlow(SettingsDefaults.NATIVE_LANGUAGE)
    override val activeCoastId = MutableStateFlow<Int?>(null)
    override val translationProvider = MutableStateFlow(TranslationProvider.Gemini)
    override val localAiModel = MutableStateFlow(SettingsDefaults.LOCAL_AI_MODEL)

    /** Each cloud provider's key and model. */
    val keys: Map<TranslationProvider, MutableStateFlow<String>> = CLOUD_PROVIDERS.keys.associateWith { MutableStateFlow("") }
    val models: Map<TranslationProvider, MutableStateFlow<String>> = CLOUD_PROVIDERS.values.associate { it.provider to MutableStateFlow(it.defaultModel) }
    override fun key(provider: TranslationProvider): Flow<String> = keys[provider] ?: flowOf("")
    override fun model(provider: TranslationProvider): Flow<String> = models[provider] ?: flowOf("")
    override suspend fun setKey(provider: TranslationProvider, key: String) { keys[provider]?.value = key }
    override suspend fun setModel(provider: TranslationProvider, model: String) { models[provider]?.value = model }

    // Short names for the tests.
    val apiKey get() = keys.getValue(TranslationProvider.Gemini)
    val geminiModel get() = models.getValue(TranslationProvider.Gemini)
    val openRouterKey get() = keys.getValue(TranslationProvider.OpenRouter)
    val openRouterModel get() = models.getValue(TranslationProvider.OpenRouter)
    val openAiKey get() = keys.getValue(TranslationProvider.OpenAI)
    val openAiModel get() = models.getValue(TranslationProvider.OpenAI)
    val deepSeekModel get() = models.getValue(TranslationProvider.DeepSeek)
    val claudeKey get() = keys.getValue(TranslationProvider.Claude)
    val claudeModel get() = models.getValue(TranslationProvider.Claude)
    val groqKey get() = keys.getValue(TranslationProvider.Groq)
    val groqModel get() = models.getValue(TranslationProvider.Groq)
    val deepSeekKey get() = keys.getValue(TranslationProvider.DeepSeek)
    override val streakCount = MutableStateFlow(0)
    override val studyDays = MutableStateFlow<Set<LocalDate>>(emptySet())
    override val lastStudyDate = MutableStateFlow<LocalDate?>(null)
    override val starterTopicsAdded = MutableStateFlow<Set<String>>(emptySet())
    override val profile = MutableStateFlow(Profile())
    override val personalAnswers = MutableStateFlow<Map<String, String>>(emptyMap())
    override val personalIslandsBuilt = MutableStateFlow<Map<String, String>>(emptyMap())
    override val wording = MutableStateFlow(Wording.Unspecified)
    override val pace = MutableStateFlow(Pace.Steady)
    override val aboutYouInviteDismissed = MutableStateFlow(false)
    override val levelsCelebrated = MutableStateFlow<Set<String>>(emptySet())
    override suspend fun markLevelCelebrated(coastId: Int, level: Level) { levelsCelebrated.update { it + levelKey(coastId, level) } }
    override suspend fun setWording(wording: Wording) { this.wording.value = wording }
    override suspend fun setPace(pace: Pace) { this.pace.value = pace }
    override suspend fun dismissAboutYouInvite() { aboutYouInviteDismissed.value = true }
    override val gettingStartedDismissed = MutableStateFlow(false)
    override suspend fun dismissGettingStarted() { gettingStartedDismissed.value = true }
    override val hasBackedUp = MutableStateFlow(false)
    override suspend fun recordBackup() { hasBackedUp.value = true }
    override val reminderSettings = MutableStateFlow(ReminderSettings())
    override val studyReversed = MutableStateFlow(false)
    override val weeklyGoal = MutableStateFlow(SettingsDefaults.WEEKLY_GOAL)
    override val freezeUsedOn = MutableStateFlow<LocalDate?>(null)
    override val themeMode = MutableStateFlow(SettingsDefaults.THEME_MODE)
    override val sunUsesLocation = MutableStateFlow(false)
    override val sunLocation = MutableStateFlow<SunLocation?>(null)
    override val huggingFaceToken = MutableStateFlow("")
    override val legacyDesign = MutableStateFlow(false)
    override val hapticsEnabled = MutableStateFlow(true)
    override val soundsEnabled = MutableStateFlow(true)

    /**
     * The cloud providers the user allowed sending text to. All of them to begin with, so a test that sets a
     * key gets a ready engine; a test about the permission itself sets this to `emptySet()` first.
     */
    override val aiSharingAllowed = MutableStateFlow<Set<String>>(TranslationProvider.entries.filter { it.isCloud }.map { it.name }.toSet())

    /** What [isEmpty] answers: true acts as a fresh install, or a phone restored without its settings. */
    var empty = false

    var studySessionsRecorded = 0
        private set
    var streakRefreshes = 0
        private set

    override suspend fun setNativeLanguage(language: String) { nativeLanguage.value = language }
    override suspend fun setActiveCoastId(coastId: Int) { activeCoastId.value = coastId }
    override suspend fun setTranslationProvider(provider: TranslationProvider) { translationProvider.value = provider }
    override suspend fun setLocalAiModel(modelId: String) { localAiModel.value = modelId }

    override suspend fun allowAiSharing(provider: TranslationProvider) {
        if (provider.isCloud) aiSharingAllowed.update { it + provider.name }
    }

    override suspend fun removeApiKey(provider: TranslationProvider) {
        val key = keys[provider] ?: return
        key.value = ""
        aiSharingAllowed.update { it - provider.name }
    }

    override suspend fun isEmpty(): Boolean = empty

    /** The model lists a check for new models stored; a provider without one has the app's own list. */
    val storedModelOptions = MutableStateFlow<Map<TranslationProvider, List<String>>>(emptyMap())
    override fun modelOptions(provider: TranslationProvider): Flow<List<String>> =
        storedModelOptions.map { it[provider] ?: SettingsDefaults.models(provider) }
    override suspend fun setModelOptions(provider: TranslationProvider, models: List<String>) {
        storedModelOptions.update { it + (provider to models) }
    }

    val storedWorksheetBriefs = MutableStateFlow<Map<Int, List<String>>>(emptyMap())
    override fun worksheetBriefs(coastId: Int): Flow<List<String>> = storedWorksheetBriefs.map { it[coastId].orEmpty() }
    override suspend fun recordWorksheetBrief(coastId: Int, brief: String) {
        storedWorksheetBriefs.update { all -> all + (coastId to rememberBrief(all[coastId].orEmpty(), brief)) }
    }

    val storedStudioIslands = MutableStateFlow<Map<Pair<Int, StudioIsland>, Int>>(emptyMap())
    override fun studioIslandId(coastId: Int, studio: StudioIsland): Flow<Int?> = storedStudioIslands.map { it[coastId to studio] }
    override suspend fun setStudioIslandId(coastId: Int, studio: StudioIsland, islandId: Int) {
        storedStudioIslands.update { it + ((coastId to studio) to islandId) }
    }

    val storedJournalDrafts = MutableStateFlow<Map<Int, String>>(emptyMap())
    override fun journalDraft(coastId: Int): Flow<String> = storedJournalDrafts.map { it[coastId].orEmpty() }
    override suspend fun setJournalDraft(coastId: Int, text: String) {
        storedJournalDrafts.update { if (text.isBlank()) it - coastId else it + (coastId to text) }
    }

    val storedCustomTasks = MutableStateFlow<Map<Int, List<BriefTasks>>>(emptyMap())
    override fun customSheetTasks(coastId: Int, brief: String): Flow<List<String>> =
        storedCustomTasks.map { recentCustomTasks(it[coastId].orEmpty(), brief) }
    override suspend fun recordCustomSheetTasks(coastId: Int, brief: String, tasks: List<String>) {
        storedCustomTasks.update { all -> all + (coastId to rememberCustomTasks(all[coastId].orEmpty(), brief, tasks)) }
    }

    val storedWorksheetOptions = MutableStateFlow<Map<Int, WorksheetOptions>>(emptyMap())
    override fun worksheetOptions(coastId: Int): Flow<WorksheetOptions?> = storedWorksheetOptions.map { it[coastId] }
    override suspend fun setWorksheetOptions(coastId: Int, options: WorksheetOptions) {
        storedWorksheetOptions.update { it + (coastId to options) }
    }

    val storedWorksheetHistory = MutableStateFlow<Map<Int, WorksheetHistory>>(emptyMap())
    override fun worksheetHistory(coastId: Int): Flow<WorksheetHistory> =
        storedWorksheetHistory.map { it[coastId] ?: WorksheetHistory() }
    override suspend fun recordWorksheet(coastId: Int, anchoredCards: List<String>, targetSentences: List<String>) {
        storedWorksheetHistory.update { all ->
            val current = all[coastId] ?: WorksheetHistory()
            val cleanAnchors = anchoredCards.map { it.replace('\n', ' ').replace('\r', ' ').trim() }.filter { it.isNotEmpty() }
            val cleanSentences = targetSentences.map { it.replace('\n', ' ').replace('\r', ' ').trim() }.filter { it.isNotEmpty() }
            val anchorSet = cleanAnchors.toHashSet()
            val sentenceSet = cleanSentences.toHashSet()
            all + (coastId to WorksheetHistory(
                anchoredCards = (current.anchoredCards.filterNot { it in anchorSet } + cleanAnchors.distinct()).takeLast(80),
                targetSentences = (current.targetSentences.filterNot { it in sentenceSet } + cleanSentences.distinct()).takeLast(60)
            ))
        }
    }
    override suspend fun setReminderSettings(reminder: ReminderSettings) { reminderSettings.value = reminder }
    override suspend fun setStudyReversed(reversed: Boolean) { studyReversed.value = reversed }
    override suspend fun setWeeklyGoal(islands: Int) { weeklyGoal.value = islands }
    override suspend fun setThemeMode(mode: String) { themeMode.value = mode }
    override suspend fun setSunUsesLocation(enabled: Boolean) {
        sunUsesLocation.value = enabled
        if (!enabled) sunLocation.value = null
    }
    override suspend fun setSunLocation(location: SunLocation) {
        if (sunUsesLocation.value) sunLocation.value = location
    }
    override suspend fun setHuggingFaceToken(token: String) { huggingFaceToken.value = token }
    override suspend fun migrateLegacySecrets() = Unit
    override suspend fun setLegacyDesign(enabled: Boolean) { legacyDesign.value = enabled }
    override suspend fun setHapticsEnabled(enabled: Boolean) { hapticsEnabled.value = enabled }
    override suspend fun setSoundsEnabled(enabled: Boolean) { soundsEnabled.value = enabled }

    override suspend fun markStarterTopicAdded(coastId: Int, topic: String) {
        starterTopicsAdded.update { it + starterTopicKey(coastId, topic) }
    }

    override suspend fun setProfile(profile: Profile) {
        this.profile.value = profile
    }

    override suspend fun setProfileField(placeholder: String, value: String) {
        profile.update { it.with(placeholder, value) }
    }

    override suspend fun setPersonalAnswer(key: String, value: String) {
        personalAnswers.update { if (value.isBlank()) it - key else it + (key to value) }
    }

    override suspend fun markPersonalIslandBuilt(coastId: Int, islandId: String, fingerprint: String) {
        personalIslandsBuilt.update { it + (personalIslandKey(coastId, islandId) to fingerprint) }
    }

    /** What the streak becomes when a session is recorded; null leaves it as it is. */
    var streakAfterSession: Int? = null

    override suspend fun recordStudySession() {
        studySessionsRecorded++
        streakAfterSession?.let { streakCount.value = it }
    }

    override suspend fun refreshStreak() {
        streakRefreshes++
    }

    override suspend fun backupSettings() = BackupSettings(
        nativeLanguage = nativeLanguage.value,
        activeCoastId = activeCoastId.value,
        translationProvider = translationProvider.value.name,
        geminiModel = geminiModel.value,
        openRouterModel = openRouterModel.value,
        localAiModel = localAiModel.value,
        openAiModel = openAiModel.value,
        claudeModel = claudeModel.value,
        groqModel = groqModel.value,
        deepSeekModel = deepSeekModel.value,
        streakCount = streakCount.value,
        studyDays = studyDays.value.map { it.toString() }.sorted(),
        reminderEnabled = reminderSettings.value.enabled,
        studyReversed = studyReversed.value
    )

    override suspend fun restoreSettings(backup: BackupSettings) {
        nativeLanguage.value = backup.nativeLanguage
        activeCoastId.value = backup.activeCoastId
        backup.translationProvider?.let { name -> translationProvider.value = TranslationProvider.valueOf(name) }
        backup.geminiModel?.let { geminiModel.value = it }
        backup.openRouterModel?.let { openRouterModel.value = it }
        backup.localAiModel?.let { localAiModel.value = it }
        backup.openAiModel?.let { openAiModel.value = it }
        backup.claudeModel?.let { claudeModel.value = it }
        backup.groqModel?.let { groqModel.value = it }
        backup.deepSeekModel?.let { deepSeekModel.value = it }
        streakCount.value = backup.streakCount
        studyDays.value = backup.studyDays.mapTo(HashSet()) { LocalDate.parse(it) }
        reminderSettings.value = ReminderSettings(enabled = backup.reminderEnabled)
        studyReversed.value = backup.studyReversed
    }
}

/** [ReminderScheduler] that only counts calls. */
class FakeReminderScheduler : ReminderScheduler {
    var reschedules = 0
        private set

    override suspend fun ensureScheduled() = Unit

    override suspend fun reschedule() {
        reschedules++
    }
}

/** [Translator] that returns a canned result and remembers the last request. */
class FakeTranslator(
    var result: TranslationResult = TranslationResult("Hola", "Greetings", isSuccess = true)
) : Translator {
    var lastRequest: TranslationRequest? = null
        private set
    var requests = 0
        private set

    override suspend fun translateAndCategorize(request: TranslationRequest): TranslationResult {
        lastRequest = request
        requests++
        return result
    }

    var completion: Completion = Completion("A short explanation.")
    /** Answers by prompt, when a test needs different replies to different prompts; null uses [completion]. */
    var completionFor: ((String) -> Completion)? = null
    /** When true, delivers [Completion.text] line by line through `onPartialText` before returning. */
    var streamLines: Boolean = false
    val prompts = mutableListOf<String>()
    val prepared = mutableListOf<TranslationEngine>()

    override suspend fun complete(engine: TranslationEngine, prompt: String): Completion {
        prompts += prompt
        return completionFor?.invoke(prompt) ?: completion
    }

    override suspend fun complete(engine: TranslationEngine, prompt: String, onPartialText: ((String) -> Unit)?): Completion {
        val result = complete(engine, prompt)
        val text = result.text
        if (streamLines && onPartialText != null && text != null) {
            val acc = StringBuilder()
            for (line in text.lines()) {
                acc.append(line).append('\n')
                onPartialText(acc.toString())
            }
        }
        return result
    }

    override suspend fun prepare(engine: TranslationEngine) { prepared += engine }
}

/** [WorksheetPrinter] that keeps the sheets it was given instead of drawing them; with [fails] it makes no file. */
class FakeWorksheetPrinter(override var isAvailable: Boolean = true, var fails: Boolean = false) : WorksheetPrinter {
    val printed = mutableListOf<Worksheet>()

    override suspend fun print(worksheet: Worksheet): WorksheetPdf? {
        printed += worksheet
        return if (fails) null else WorksheetPdf("/cache/shared/${worksheet.fileName}", worksheet.fileName, pageCount = 2)
    }
}

/** [Speaker] that records what it was asked to read; [available] says which languages have a voice. */
class FakeSpeaker(var available: Set<String> = setOf("Spanish")) : Speaker {
    val spoken = mutableListOf<Pair<String, String>>()
    var stops = 0
        private set

    override fun canSpeak(language: String): Flow<Boolean> = flowOf(language in available)

    override fun speak(text: String, language: String) {
        spoken += text to language
    }

    override fun stop() {
        stops++
    }
}

/** In-memory [JournalDao], newest first like the database. */
class FakeJournalDao : JournalDao {
    val entries = MutableStateFlow<List<JournalEntry>>(emptyList())

    override fun observeEntries(coastId: Int): Flow<List<JournalEntry>> =
        entries.map { all -> all.filter { it.coastId == coastId }.sortedWith(compareByDescending<JournalEntry> { it.creationDate }.thenByDescending { it.entryId }) }

    override suspend fun getAll(): List<JournalEntry> = entries.value.sortedBy { it.entryId }

    override suspend fun upsert(entry: JournalEntry): Long {
        val id = if (entry.entryId != 0) entry.entryId else (entries.value.maxOfOrNull { it.entryId } ?: 0) + 1
        entries.update { all -> all.filterNot { it.entryId == id } + entry.copy(entryId = id) }
        return id.toLong()
    }

    override suspend fun insertAll(entries: List<JournalEntry>) { entries.forEach { upsert(it) } }

    override suspend fun delete(entryId: Int) { entries.update { all -> all.filterNot { it.entryId == entryId } } }

    override suspend fun setReview(entryId: Int, review: String?): Int {
        if (entries.value.none { it.entryId == entryId }) return 0
        entries.update { all -> all.map { if (it.entryId == entryId) it.copy(review = review) else it } }
        return 1
    }

    override suspend fun deleteAll() { entries.value = emptyList() }
}
