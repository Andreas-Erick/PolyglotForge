package com.andreaserick.languagecoast.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Everything removed by one delete, so it can be put back with [FlashcardRepository.restore]. */
data class DeletedContent(
    val coasts: List<Coast> = emptyList(),
    val islands: List<LanguageIsland> = emptyList(),
    val cards: List<Flashcard> = emptyList()
)

/**
 * A card just saved by [FlashcardRepository.addFlashcard]; [createdIsland] is the island made for it, if any.
 * [islandName] is the name of the island it went on, where the caller knows it.
 */
data class AddedCard(
    val card: Flashcard,
    val createdIsland: LanguageIsland?,
    val islandName: String? = null
)

/**
 * The parts of a card the user can change with Edit card. [islandId] moves the card to another
 * island on the same coast. [note] describes [alternatives], so it should be null when there are none.
 */
data class CardEdit(
    val nativeText: String,
    val targetText: String,
    val alternatives: List<String>,
    val note: String?,
    val islandId: Int
)

/** Source of truth for coasts, islands and flashcards. */
interface FlashcardRepository {
    /**
     * @param studiedSince Islands that finished a session at or after this time count as studied recently.
     * @param now The time due cards are counted at.
     */
    fun observeCoastSummaries(studiedSince: Long, now: Long): Flow<List<CoastSummary>>
    /** Every coast, oldest first. */
    fun observeCoasts(): Flow<List<Coast>>
    /** The coast with ID [coastId], or null once it is deleted. */
    fun observeCoast(coastId: Int): Flow<Coast?>
    /** The coast that island [islandId] belongs to. */
    fun observeCoastForIsland(islandId: Int): Flow<Coast?>

    /** Creates the coast for [language], or returns the existing one's ID. */
    suspend fun addCoast(language: String): Int

    /** Deletes [coast] with its islands and cards, returning them for [restore]. */
    suspend fun deleteCoast(coast: Coast): DeletedContent

    /** Stores why the user learns the language of coast [coastId] and where they will use it; blank or null clears either. */
    suspend fun setCoastGoal(coastId: Int, goal: String?, region: String?)

    /** Records that [count] more starter sentences were offered on coast [coastId] (see [Coast.bankOffered]). */
    suspend fun recordBankOffered(coastId: Int, count: Int)

    /** The sentences suggested for coast [coastId] that the user hasn't skipped, oldest first. */
    fun observeSuggestions(coastId: Int): Flow<List<SuggestedSentence>>

    /** Every suggestion ever made for coast [coastId], skipped or not, so new ones can avoid repeats. */
    suspend fun getAllSuggestions(coastId: Int): List<SuggestedSentence>

    /** Adds [suggestions] to the pool. */
    suspend fun addSuggestions(suggestions: List<SuggestedSentence>)

    /** Marks a suggestion skipped: it is kept so it isn't suggested again, but no longer offered. */
    suspend fun skipSuggestion(suggestionId: Int)

    /** Removes a suggestion, e.g. once it became a card. */
    suspend fun removeSuggestion(suggestionId: Int)

    /** Drops the pending suggestions of coast [coastId], so fresh ones are made (e.g. for a new goal). */
    suspend fun clearPendingSuggestions(coastId: Int, keep: List<String> = emptyList())

    /** The islands on coast [coastId], newest first. */
    fun observeIslands(coastId: Int): Flow<List<LanguageIsland>>
    /** @param now The time due cards are counted at. */
    fun observeIslandSummaries(coastId: Int, now: Long): Flow<List<IslandSummary>>
    /** The island with ID [islandId], or null once it is deleted. */
    fun observeIsland(islandId: Int): Flow<LanguageIsland?>
    /** The cards on island [islandId]. */
    fun observeCards(islandId: Int): Flow<List<Flashcard>>

    /**
     * Saves a card into the island named [category] on coast [coastId], creating the island
     * (with [emoji], or one guessed from the name) if needed. [alternatives] and [note] are stored with the card.
     */
    suspend fun addFlashcard(
        coastId: Int,
        nativeText: String,
        targetText: String,
        category: String,
        emoji: String? = null,
        alternatives: List<String> = emptyList(),
        note: String? = null
    ): AddedCard

    /** Removes a card added by [addFlashcard], and its island if that was created for it and is now empty. */
    suspend fun undoAdd(added: AddedCard)

    /**
     * Saves [cards] on coast [coastId] in one go, each on the island it names (or [defaultIsland]), creating
     * the islands that don't exist yet. For an import of many cards: the database saves them all or none, and
     * tells its observers once instead of once per card.
     */
    suspend fun addFlashcards(coastId: Int, cards: List<ImportedCard>, defaultIsland: String): List<AddedCard> =
        cards.map { addFlashcard(coastId, it.nativeText, it.targetText, it.island ?: defaultIsland, alternatives = it.alternatives, note = it.note) }

    /** Removes the cards [added] by [addFlashcards] in one go, and the islands created for them that are empty afterwards. */
    suspend fun undoAddAll(added: List<AddedCard>) {
        // Newest first, so each island created with them is empty (and removed) when its first card is undone.
        added.asReversed().forEach { undoAdd(it) }
    }

    /** Deletes [island] with its cards, returning them for [restore]. */
    suspend fun deleteIsland(island: LanguageIsland): DeletedContent
    /** Deletes [card], returning it for [restore]. */
    suspend fun deleteFlashcard(card: Flashcard): DeletedContent

    /**
     * Replaces [replaced] on the island named [category] (with [emoji]) of coast [coastId] with [sentences] in
     * one atomic database transaction, returning the new cards' IDs.
     */
    suspend fun replaceIslandCards(
        coastId: Int,
        category: String,
        emoji: String,
        replaced: List<Flashcard>,
        sentences: List<ProposedSentence>
    ): List<Int> {
        replaced.forEach { deleteFlashcard(it) }
        return sentences.map { sentence ->
            addFlashcard(coastId, sentence.nativeText, sentence.targetText, category, emoji, sentence.alternatives, sentence.note).card.cardId
        }
    }

    /** Reads a single card by [cardId], or null if not found. */
    suspend fun getCardById(cardId: Int): Flashcard? =
        observeAllCards().first().firstOrNull { it.card.cardId == cardId }?.card

    /** Saves [card]'s new scheduling fields after it was graded. */
    suspend fun saveReview(card: Flashcard)

    /** Replaces the translation of card [cardId] with [targetText], and its alternatives with [alternatives]. */
    suspend fun updateTranslation(cardId: Int, targetText: String, alternatives: List<String>)

    /** Saves [edit] to card [cardId], keeping its review progress. */
    suspend fun editCard(cardId: Int, edit: CardEdit)

    /**
     * Studied cards due at [now] and cards never studied, on all coasts. [DueCounts.forToday] turns them into
     * what today holds at the user's pace.
     */
    suspend fun countDue(now: Long): DueCounts

    /** Puts back what a delete removed, with the original IDs. */
    suspend fun restore(content: DeletedContent)

    /** Records that a study session on [islandId] was completed at [time] (epoch millis). */
    suspend fun markIslandStudied(islandId: Int, time: Long)

    /** Every coast with its islands and cards, oldest coast first, for exporting. */
    suspend fun getAllContent(): List<CoastContent>

    /** The cards of coast [coastId], read once; unlike [getAllContent], the other coasts' cards aren't read. */
    suspend fun getCardsForCoast(coastId: Int): List<Flashcard> =
        getAllContent().firstOrNull { it.coast.coastId == coastId }?.cards.orEmpty()

    /** The [limit] cards most recently added to coast [coastId], newest first. */
    fun observeRecentCards(coastId: Int, limit: Int): Flow<List<RecentCard>>

    /** Every card with its island and coast, by coast (oldest first), then island name. */
    fun observeAllCards(): Flow<List<PlacedCard>>

    /**
     * [CardStats] over every card: graded since [reviewedSince], and due at or after [settledAt]. For screens that
     * only show counts; the database counts, so they don't read every card again whenever one is graded.
     */
    fun observeCardStats(reviewedSince: Long, settledAt: Long): Flow<CardStats> =
        observeAllCards().map { cards ->
            CardStats(
                total = cards.size,
                leaky = cards.count { isLeaky(it.card) },
                reviewedSince = cards.count { (it.card.lastReviewed ?: return@count false) >= reviewedSince },
                settled = cards.count { (it.card.due ?: return@count false) >= settledAt }
            )
        }

    /** How many cards of each coast were graded since [since], most first. */
    fun observeReviewedByLanguage(since: Long): Flow<List<LanguageReviewCount>> =
        observeAllCards().map { cards ->
            cards.filter { (it.card.lastReviewed ?: return@filter false) >= since }
                .groupingBy { it.language }.eachCount()
                .map { (language, n) -> LanguageReviewCount(language, n) }
                .sortedByDescending { it.reviewed }
        }

    /**
     * The cards of coast [coastId] with their island and coast, by island name. What a screen about one coast
     * observes: [observeAllCards] reads every card of every coast again whenever one of them changes.
     */
    fun getPlacedCardsForCoast(coastId: Int): Flow<List<PlacedCard>> =
        observeAllCards().map { cards -> cards.filter { it.coastId == coastId } }

    /** The cards of island [islandId] with their island and coast, in the order they were added. */
    fun getPlacedCardsForIsland(islandId: Int): Flow<List<PlacedCard>> =
        observeAllCards().map { cards -> cards.filter { it.card.islandId == islandId } }

    /** The cards of coast [coastId] as a practice sheet needs them, by island name, then the order cards were added. */
    suspend fun getWorksheetCards(coastId: Int): List<WorksheetSourceCard>

    /** Every island on every coast, newest first. */
    fun observeAllIslands(): Flow<List<LanguageIsland>>

    /** Replaces every coast, island and card with these, keeping their IDs (for restoring a backup). */
    suspend fun replaceAll(coasts: List<Coast>, islands: List<LanguageIsland>, cards: List<Flashcard>)
}

/** [FlashcardRepository] backed by the Room database. */
class OfflineFlashcardRepository(
    private val dao: LanguageCoastDao
) : FlashcardRepository {

    override fun observeCoastSummaries(studiedSince: Long, now: Long): Flow<List<CoastSummary>> =
        dao.getCoastSummaries(studiedSince, now)

    override fun observeCoasts(): Flow<List<Coast>> = dao.getAllCoasts()

    override fun observeCoast(coastId: Int): Flow<Coast?> = dao.getCoast(coastId)

    override fun observeCoastForIsland(islandId: Int): Flow<Coast?> = dao.getCoastForIsland(islandId)

    override suspend fun addCoast(language: String): Int =
        dao.getCoastByLanguage(language)?.coastId
            ?: dao.insertCoast(Coast(language = language)).toInt()

    override suspend fun deleteCoast(coast: Coast): DeletedContent {
        val islands = dao.getIslandsForCoastOnce(coast.coastId)
        val content = DeletedContent(listOf(coast), islands, dao.getCardsForIslandsOnce(islands.map { it.islandId }))
        dao.deleteCoast(coast) // Cascades to islands and cards.
        return content
    }

    override suspend fun setCoastGoal(coastId: Int, goal: String?, region: String?) =
        dao.setCoastGoal(coastId, goal?.trim()?.ifBlank { null }, region?.trim()?.ifBlank { null })

    override suspend fun recordBankOffered(coastId: Int, count: Int) = dao.addBankOffered(coastId, count)

    override fun observeSuggestions(coastId: Int): Flow<List<SuggestedSentence>> = dao.getSuggestions(coastId)

    override suspend fun getAllSuggestions(coastId: Int): List<SuggestedSentence> = dao.getSuggestionsOnce(coastId)

    override suspend fun addSuggestions(suggestions: List<SuggestedSentence>) = dao.insertSuggestions(suggestions)

    override suspend fun skipSuggestion(suggestionId: Int) = dao.skipSuggestion(suggestionId)

    override suspend fun removeSuggestion(suggestionId: Int) = dao.deleteSuggestion(suggestionId)

    override suspend fun clearPendingSuggestions(coastId: Int, keep: List<String>) = dao.clearPendingSuggestions(coastId, keep)

    override fun observeIslands(coastId: Int): Flow<List<LanguageIsland>> = dao.getIslandsForCoast(coastId)

    override fun observeIslandSummaries(coastId: Int, now: Long): Flow<List<IslandSummary>> =
        dao.getIslandSummaries(coastId, now)

    override fun observeIsland(islandId: Int): Flow<LanguageIsland?> = dao.observeIsland(islandId)

    override fun observeCards(islandId: Int): Flow<List<Flashcard>> = dao.getCardsForIsland(islandId)

    override suspend fun addFlashcard(
        coastId: Int,
        nativeText: String,
        targetText: String,
        category: String,
        emoji: String?,
        alternatives: List<String>,
        note: String?
    ): AddedCard {
        val existing = dao.getIslandByName(coastId, category)
        val island = existing ?: LanguageIsland(coastId = coastId, name = category, emoji = emoji ?: emojiForCategory(category))
            .let { it.copy(islandId = dao.insertIsland(it).toInt()) }
        val card = Flashcard(
            islandId = island.islandId,
            nativeText = nativeText,
            targetText = targetText,
            alternatives = alternatives,
            note = note
        )
        return AddedCard(
            card = card.copy(cardId = dao.insertFlashcard(card).toInt()),
            createdIsland = island.takeIf { existing == null }
        )
    }

    override suspend fun undoAdd(added: AddedCard) {
        dao.deleteFlashcard(added.card)
        val island = added.createdIsland ?: return
        if (dao.countCardsInIsland(island.islandId) == 0) dao.deleteIsland(island)
    }

    override suspend fun addFlashcards(coastId: Int, cards: List<ImportedCard>, defaultIsland: String): List<AddedCard> =
        if (cards.isEmpty()) emptyList() else dao.insertImportedCards(coastId, cards, defaultIsland)

    override suspend fun undoAddAll(added: List<AddedCard>) {
        if (added.isEmpty()) return
        dao.deleteImportedCards(added.map { it.card.cardId }, added.mapNotNull { it.createdIsland?.islandId })
    }

    override suspend fun deleteIsland(island: LanguageIsland): DeletedContent {
        val content = DeletedContent(islands = listOf(island), cards = dao.getCardsForIslandsOnce(listOf(island.islandId)))
        dao.deleteIsland(island) // Cascades to cards.
        return content
    }

    override suspend fun deleteFlashcard(card: Flashcard): DeletedContent {
        dao.deleteFlashcard(card)
        return DeletedContent(cards = listOf(card))
    }

    override suspend fun replaceIslandCards(
        coastId: Int,
        category: String,
        emoji: String,
        replaced: List<Flashcard>,
        sentences: List<ProposedSentence>
    ): List<Int> = dao.replaceIslandCards(coastId, category, emoji, replaced.map { it.cardId }, sentences)

    override suspend fun getCardById(cardId: Int): Flashcard? = dao.getCardById(cardId)

    override suspend fun saveReview(card: Flashcard) =
        dao.setReview(card.cardId, card.stability, card.difficulty, card.lastReviewed, card.due, card.lapses)

    override suspend fun updateTranslation(cardId: Int, targetText: String, alternatives: List<String>) =
        dao.setTranslation(cardId, targetText, alternatives)

    override suspend fun editCard(cardId: Int, edit: CardEdit) =
        dao.editCard(cardId, edit.nativeText, edit.targetText, edit.alternatives, edit.note, edit.islandId)

    override suspend fun countDue(now: Long): DueCounts = dao.countDue(now)

    override suspend fun restore(content: DeletedContent) = dao.restore(content)

    override suspend fun markIslandStudied(islandId: Int, time: Long) = dao.setIslandLastStudied(islandId, time)

    override suspend fun getAllContent(): List<CoastContent> =
        dao.getAllCoasts().first().map { coast ->
            val islands = dao.getIslandsForCoastOnce(coast.coastId)
            CoastContent(coast, islands, dao.getCardsForIslandsOnce(islands.map { it.islandId }))
        }

    override suspend fun getCardsForCoast(coastId: Int): List<Flashcard> =
        dao.getCardsForIslandsOnce(dao.getIslandsForCoastOnce(coastId).map { it.islandId })

    override fun observeRecentCards(coastId: Int, limit: Int): Flow<List<RecentCard>> = dao.getRecentCards(coastId, limit)

    override fun observeAllCards(): Flow<List<PlacedCard>> = dao.getAllPlacedCards()

    override fun observeCardStats(reviewedSince: Long, settledAt: Long): Flow<CardStats> =
        dao.observeCardStats(reviewedSince, settledAt)

    override fun observeReviewedByLanguage(since: Long): Flow<List<LanguageReviewCount>> =
        dao.observeReviewedByLanguage(since)

    override fun getPlacedCardsForCoast(coastId: Int): Flow<List<PlacedCard>> = dao.getPlacedCardsForCoast(coastId)

    override fun getPlacedCardsForIsland(islandId: Int): Flow<List<PlacedCard>> = dao.getPlacedCardsForIsland(islandId)

    override suspend fun getWorksheetCards(coastId: Int): List<WorksheetSourceCard> = dao.getWorksheetCards(coastId)

    override fun observeAllIslands(): Flow<List<LanguageIsland>> = dao.getAllIslands()

    override suspend fun replaceAll(coasts: List<Coast>, islands: List<LanguageIsland>, cards: List<Flashcard>) =
        dao.replaceAll(coasts, islands, cards)
}
