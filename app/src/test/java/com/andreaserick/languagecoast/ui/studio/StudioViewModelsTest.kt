package com.andreaserick.languagecoast.ui.studio

import androidx.lifecycle.SavedStateHandle
import com.andreaserick.languagecoast.data.Completion
import com.andreaserick.languagecoast.data.Flashcard
import com.andreaserick.languagecoast.data.JOURNAL_ENTRY_LIMIT_ON_PHONE
import com.andreaserick.languagecoast.data.JournalEntry
import com.andreaserick.languagecoast.data.JournalRepository
import com.andreaserick.languagecoast.data.LanguageIsland
import com.andreaserick.languagecoast.data.Level
import com.andreaserick.languagecoast.data.SCENARIOS
import com.andreaserick.languagecoast.data.Speaker
import com.andreaserick.languagecoast.data.StoryLength
import com.andreaserick.languagecoast.data.StudioIsland
import com.andreaserick.languagecoast.data.TranslationEngine
import com.andreaserick.languagecoast.data.TranslationProvider
import com.andreaserick.languagecoast.data.TranslationRequest
import com.andreaserick.languagecoast.data.TranslationResult
import com.andreaserick.languagecoast.data.Translator
import com.andreaserick.languagecoast.data.cutShort
import com.andreaserick.languagecoast.testing.FakeFlashcardRepository
import com.andreaserick.languagecoast.testing.FakeJournalDao
import com.andreaserick.languagecoast.testing.FakeSettingsRepository
import com.andreaserick.languagecoast.testing.FakeWorksheetPrinter
import com.andreaserick.languagecoast.testing.MainDispatcherRule
import com.andreaserick.languagecoast.testing.TEST_CLOCK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** A [Translator] that answers by prompt, and holds the prompts [holds] picks until [release]. */
private class GatedTranslator(var answer: (String) -> Completion) : Translator {
    val prompts = mutableListOf<String>()
    var holds: (String) -> Boolean = { false }
    private var gate = CompletableDeferred<Unit>()

    /** Lets the held prompts be answered; prompts after this are held again. */
    fun release() {
        val held = gate
        gate = CompletableDeferred()
        held.complete(Unit)
    }

    override suspend fun translateAndCategorize(request: TranslationRequest) = TranslationResult("", "", isSuccess = false)

    override suspend fun complete(engine: TranslationEngine, prompt: String): Completion {
        prompts += prompt
        if (holds(prompt)) gate.await()
        return answer(prompt)
    }

    override suspend fun complete(engine: TranslationEngine, prompt: String, onPartialText: ((String) -> Unit)?) = complete(engine, prompt)
}

private fun String.isConversation() = startsWith("You are role-playing")
private fun String.isIdeas() = "Suggest three different things" in this
private fun String.isJournal() = startsWith("You are a kind, precise teacher")
private fun String.isStory() = startsWith("Write a short story")

private const val REVIEW = "CORRECTED: Gestern bin ich ins Kino gegangen.\nMEANING: Yesterday I went to the cinema.\n" +
    "MISTAKE: ich bin || bin ich || I went || The verb comes second.\nPRAISE: Good."
private const val GREETING = "REPLY: ¡Hola! ¿Qué desea?\nMEANING: Hi! What would you like?"

@OptIn(ExperimentalCoroutinesApi::class)
class StudioViewModelsTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val flashcards = FakeFlashcardRepository().apply { seedCoast(1, "German") }
    private val settings = FakeSettingsRepository().apply { apiKey.value = "key" }
    private val journalDao = FakeJournalDao()
    private val journal = JournalRepository(journalDao)
    private val handle get() = SavedStateHandle(mapOf("coastId" to 1, "level" to Level.A2.name))

    private fun writing(translator: Translator) = WritingViewModel(handle, flashcards, journal, settings, translator)
    private fun conversation(translator: Translator) = ConversationViewModel(handle, flashcards, settings, translator)
    private fun reading(translator: Translator) = ReadingViewModel(handle, flashcards, settings, translator)

    // --- Writing ---

    @Test
    fun aDoubleTapOnCheckSavesTheEntryOnce() = runTest {
        val translator = GatedTranslator { Completion(REVIEW) }.apply { holds = { it.isJournal() } }
        val viewModel = writing(translator)
        viewModel.onDraftChange("Gestern ich bin ins Kino gegangen.")
        viewModel.submit()
        viewModel.submit()
        assertEquals("", viewModel.draft)
        translator.release()
        advanceUntilIdle()
        assertEquals(1, journalDao.entries.value.size)
        assertNotNull(journalDao.entries.value.single().review)
    }

    @Test
    fun anEntryDeletedWhileItIsCheckedStaysDeleted() = runTest {
        val translator = GatedTranslator { Completion(REVIEW) }.apply { holds = { it.isJournal() } }
        val viewModel = writing(translator)
        viewModel.onDraftChange("Gestern ich bin ins Kino gegangen.")
        viewModel.submit()
        val entry = viewModel.uiState.entries.single()
        assertEquals(entry.entryId, viewModel.uiState.checkingEntryId)
        var deleted = false
        viewModel.delete(entry) { deleted = true }
        translator.release()
        advanceUntilIdle()
        assertTrue(deleted)
        assertTrue(journalDao.entries.value.isEmpty())
        assertNull(viewModel.uiState.checkingEntryId)
        // The review isn't written back over a deleted entry even when it arrives anyway.
        assertFalse(journal.saveReview(entry.entryId, REVIEW))
        assertTrue(journalDao.entries.value.isEmpty())
    }

    @Test
    fun aFailedRecheckSaysSoOverTheEarlierCorrection() = runTest {
        journalDao.upsert(JournalEntry(coastId = 1, prompt = null, text = "Gestern ich bin ins Kino gegangen.", review = REVIEW))
        val translator = GatedTranslator { Completion.failure("Gemini is busy.") }
        val viewModel = writing(translator)
        val entry = viewModel.uiState.entries.single()
        viewModel.open(entry)
        viewModel.recheck(entry)
        assertEquals("Gemini is busy.", viewModel.uiState.error)
        assertEquals(REVIEW, journalDao.entries.value.single().review)
    }

    @Test
    fun aCorrectionCutShortIsNotSavedAsWhole() = runTest {
        val translator = GatedTranslator { Completion(REVIEW, isCut = true) }
        val viewModel = writing(translator)
        viewModel.onDraftChange("Gestern ich bin ins Kino gegangen.")
        viewModel.submit()
        assertEquals(cutShort(TranslationProvider.Gemini), viewModel.uiState.error)
        assertNull(journalDao.entries.value.single().review)
    }

    @Test
    fun onLocalAiACorrectionWithoutItsLastLineIsCutShort() = runTest {
        settings.translationProvider.value = TranslationProvider.LocalAi
        val translator = GatedTranslator { Completion("CORRECTED: Gestern bin ich ins Kino gegangen.\nMISTAKE: ich bin || bin ich || I went || The") }
        val viewModel = writing(translator)
        assertEquals(JOURNAL_ENTRY_LIMIT_ON_PHONE, viewModel.uiState.entryLimit)
        viewModel.onDraftChange("Gestern ich bin ins Kino gegangen.")
        viewModel.submit()
        assertEquals(cutShort(TranslationProvider.LocalAi), viewModel.uiState.error)
        assertNull(journalDao.entries.value.single().review)
        // Local AI isn't asked for a translation of the whole entry: that is what overflowed its answer.
        assertFalse("MEANING:" in translator.prompts.single())
    }

    @Test
    fun onLocalAiALongEntryIsNotSentToBeCut() = runTest {
        settings.translationProvider.value = TranslationProvider.LocalAi
        journalDao.upsert(JournalEntry(coastId = 1, prompt = null, text = "Hallo. ".repeat(200).trim()))
        val translator = GatedTranslator { Completion(REVIEW) }
        val viewModel = writing(translator)
        viewModel.recheck(viewModel.uiState.entries.single())
        assertTrue(viewModel.uiState.error!!.contains("$JOURNAL_ENTRY_LIMIT_ON_PHONE characters"))
        assertTrue(translator.prompts.isEmpty())
    }

    @Test
    fun aMistakeSavedBeforeShowsAsSavedAndIsNotSavedTwice() = runTest {
        val translator = GatedTranslator { Completion(REVIEW) }
        val first = writing(translator)
        first.onDraftChange("Gestern ich bin ins Kino gegangen.")
        first.submit()
        val mistake = first.uiState.openEntry!!.parsedReview!!.mistakes.single()
        first.saveMistake(mistake) {}
        assertEquals(1, flashcards.cards.value.size)

        // Coming back another day, the same mistake is a card already.
        val again = writing(translator)
        assertTrue(again.uiState.isSaved(mistake))
        again.saveMistake(mistake) {}
        again.saveAllMistakes(listOf(mistake)) { _, _ -> }
        advanceUntilIdle()
        assertEquals(1, flashcards.cards.value.size)
    }

    @Test
    fun theJournalDraftIsKeptWhenTheLearnerLeaves() = runTest {
        val translator = GatedTranslator { Completion(REVIEW) }
        val first = writing(translator)
        first.onDraftChange("Heute ist")
        first.onDraftChange("Heute ist Montag.")
        advanceUntilIdle()
        assertEquals("Heute ist Montag.", writing(translator).draft)
        // Sent to be checked, it is no longer a draft.
        first.submit()
        advanceUntilIdle()
        assertEquals("", writing(translator).draft)
    }

    // --- Conversation ---

    @Test
    fun failedIdeasDoNotMakeThePartnerGreetAgain() = runTest {
        val translator = GatedTranslator { prompt -> if (prompt.isIdeas()) Completion.failure("No ideas.") else Completion(GREETING) }
        val viewModel = conversation(translator)
        viewModel.start(SCENARIOS.first())
        assertEquals(1, viewModel.uiState.turns.size)
        viewModel.askForIdeas()
        assertEquals("No ideas.", viewModel.uiState.ideasError)
        assertNull(viewModel.uiState.error)
        viewModel.retry()
        assertEquals(1, translator.prompts.count { it.isConversation() })
        assertEquals(1, viewModel.uiState.turns.size)
    }

    @Test
    fun leavingOnlyLosesSomethingOnceTheLearnerHasSpoken() = runTest {
        val viewModel = conversation(GatedTranslator { Completion(GREETING) })
        viewModel.start(SCENARIOS.first())
        assertFalse(viewModel.uiState.hasLearnerSpoken)
        viewModel.send("Hallo!")
        assertTrue(viewModel.uiState.hasLearnerSpoken)
        viewModel.leaveScene()
        assertFalse(viewModel.uiState.hasLearnerSpoken)
    }

    @Test
    fun aFailedGreetingIsAskedForAgain() = runTest {
        val translator = GatedTranslator { Completion.failure("Busy.") }
        val viewModel = conversation(translator)
        viewModel.start(SCENARIOS.first())
        assertEquals("Busy.", viewModel.uiState.error)
        translator.answer = { Completion(GREETING) }
        viewModel.retry()
        assertNull(viewModel.uiState.error)
        assertEquals(1, viewModel.uiState.turns.size)
    }

    @Test
    fun ideasWaitForThePartnerAndAreDroppedOnceTheLearnerSpeaks() = runTest {
        val translator = GatedTranslator { prompt -> if (prompt.isIdeas()) Completion("IDEA: Un café. || A coffee.") else Completion(GREETING) }
        translator.holds = { it.isConversation() }
        val viewModel = conversation(translator)
        viewModel.start(SCENARIOS.first())
        assertTrue(viewModel.uiState.isThinking)
        viewModel.askForIdeas()
        assertFalse(translator.prompts.any { it.isIdeas() })
        translator.release()
        advanceUntilIdle()

        translator.holds = { it.isIdeas() }
        viewModel.askForIdeas()
        assertTrue(viewModel.uiState.ideasLoading)
        viewModel.send("Un café, por favor.")
        assertFalse(viewModel.uiState.ideasLoading)
        advanceUntilIdle()
        assertNull(viewModel.uiState.ideas)
    }

    @Test
    fun aLearnersLineCantBeSavedBeforeItIsChecked() = runTest {
        val translator = GatedTranslator { Completion(GREETING) }
        val viewModel = conversation(translator)
        viewModel.start(SCENARIOS.first())
        translator.answer = { Completion.failure("Busy.") }
        viewModel.send("Yo quiero un cafe")
        val index = viewModel.uiState.turns.lastIndex
        assertFalse(viewModel.uiState.canSave(index))
        viewModel.saveTurn(index) {}
        assertTrue(flashcards.cards.value.isEmpty())
        assertTrue(viewModel.uiState.canSave(0))
    }

    @Test
    fun aCorrectionSayingTheMessageIsRightIsNoCorrection() = runTest {
        val translator = GatedTranslator { Completion(GREETING) }
        val viewModel = conversation(translator)
        viewModel.start(SCENARIOS.first())
        translator.answer = { Completion("CORRECTED: NONE – your message is correct\nNOTE: None needed.\nREPLY: ¡Claro!\nMEANING: Sure!") }
        viewModel.send("Quiero un café, por favor.")
        val learner = viewModel.uiState.turns.first { it.speaker == Speaker.Learner }
        assertNull(learner.corrected)
        assertEquals("Quiero un café, por favor.", learner.spoken)
    }

    @Test
    fun aTopicOfTheLearnersCalledReadingIsStillATopic() = runTest {
        flashcards.islands.update {
            it + LanguageIsland(islandId = 5, coastId = 1, name = "Reading", emoji = "📚") +
                LanguageIsland(islandId = 6, coastId = 1, name = "Reading (Studio)", emoji = "📖")
        }
        settings.setStudioIslandId(1, StudioIsland.Reading, 6)
        val viewModel = conversation(GatedTranslator { Completion(GREETING) })
        assertEquals(listOf("Reading"), viewModel.uiState.topics.map { it.name })
    }

    // --- Reading ---

    @Test
    fun aLateStoryDoesNotReplaceAPastedText() = runTest {
        val translator = GatedTranslator { Completion("TITLE: Der Hund\nTEXT: Max ist ein Hund.") }.apply { holds = { it.isStory() } }
        val viewModel = reading(translator)
        viewModel.writeStory(StoryLength.Short, "")
        viewModel.readPasted("Mein Text", "Ich lese gern.")
        assertFalse(viewModel.uiState.isWriting)
        translator.release()
        advanceUntilIdle()
        assertEquals("Mein Text", viewModel.uiState.text?.title)
    }

    @Test
    fun aWordWhoseExplanationFailedCanBeTappedAgain() = runTest {
        val translator = GatedTranslator { Completion.failure("Busy.") }
        val viewModel = reading(translator)
        viewModel.readPasted("", "Ich lese gern.")
        viewModel.tap(5)
        assertEquals("Busy.", viewModel.uiState.tapped?.error)
        translator.answer = { Completion("To read.") }
        viewModel.tap(5)
        assertEquals(2, translator.prompts.size)
        assertNotNull(viewModel.uiState.tapped?.explanation)
        // Once explained, tapping it again asks nothing.
        viewModel.tap(5)
        assertEquals(2, translator.prompts.size)
    }

    @Test
    fun onLocalAiTheLongStoryIsNotOffered() = runTest {
        settings.translationProvider.value = TranslationProvider.LocalAi
        val translator = GatedTranslator { Completion("TITLE: Der Hund\nTEXT: Max ist ein Hund, und er") }
        val viewModel = reading(translator)
        assertFalse(StoryLength.Long in viewModel.uiState.storyLengths)
        viewModel.writeStory(StoryLength.Long, "")
        assertTrue("180 to 250 words" in translator.prompts.single())
        // Half a story is turned down, not shown as a whole one.
        assertEquals(cutShort(TranslationProvider.LocalAi), viewModel.uiState.error)
        assertNull(viewModel.uiState.text)
    }

    @Test
    fun aStoryNamesStudiedCardsApartFromNewOnes() = runTest {
        flashcards.islands.update { it + LanguageIsland(islandId = 1, coastId = 1, name = "Pets") }
        flashcards.cards.update {
            it + Flashcard(cardId = 1, islandId = 1, nativeText = "The dog sleeps.", targetText = "Der Hund schläft.", lastReviewed = 0L) +
                Flashcard(cardId = 2, islandId = 1, nativeText = "The cat plays.", targetText = "Die Katze spielt.")
        }
        val translator = GatedTranslator { Completion("TITLE: Der Hund\nTEXT: Max ist ein Hund.") }
        val viewModel = reading(translator)
        viewModel.writeStory(StoryLength.Short, "")
        val prompt = translator.prompts.single()
        assertTrue(prompt.indexOf("Der Hund schläft.") < prompt.indexOf("not studied yet"))
        assertTrue(prompt.indexOf("Die Katze spielt.") > prompt.indexOf("not studied yet"))
    }

    // --- Studio tab ---

    @Test
    fun cardsOnlyLookedAtDoNotRaiseTheLevel() = runTest {
        flashcards.islands.update { it + LanguageIsland(islandId = 1, coastId = 1, name = "Imported") }
        flashcards.cards.update { cards ->
            cards + (1..3_000).map { Flashcard(cardId = it, islandId = 1, nativeText = "n$it", targetText = "t$it", stability = 1.0, lastReviewed = 0L, due = 0L) }
        }
        val viewModel = StudioViewModel(flashcards, settings, GatedTranslator { Completion("") }, TEST_CLOCK, FakeWorksheetPrinter())
        assertEquals(Level.A1, viewModel.uiState.level)
        flashcards.cards.update { cards -> cards.map { if (it.cardId <= 500) it.copy(stability = 30.0) else it } }
        viewModel.refreshAi()
        assertEquals(Level.B1, viewModel.uiState.level)
    }
}
