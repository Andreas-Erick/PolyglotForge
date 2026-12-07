package com.andreaserick.languagecoast.ui

import androidx.lifecycle.SavedStateHandle
import com.andreaserick.languagecoast.data.Coast
import com.andreaserick.languagecoast.data.Completion
import com.andreaserick.languagecoast.data.DeletedContent
import com.andreaserick.languagecoast.data.LiveModel
import com.andreaserick.languagecoast.data.LocalAiCatalog
import com.andreaserick.languagecoast.data.LocalModelController
import com.andreaserick.languagecoast.data.ModelLister
import com.andreaserick.languagecoast.data.ModelListing
import com.andreaserick.languagecoast.data.NoOpLocalModelController
import com.andreaserick.languagecoast.data.Pace
import com.andreaserick.languagecoast.data.PersonalIslandBuilder
import com.andreaserick.languagecoast.data.PhraseBank
import com.andreaserick.languagecoast.data.ReminderSettings
import com.andreaserick.languagecoast.data.StarterImporter
import com.andreaserick.languagecoast.data.StarterTranslator
import com.andreaserick.languagecoast.data.SettingsDefaults
import com.andreaserick.languagecoast.data.TranslationProvider
import com.andreaserick.languagecoast.data.SheetKind
import com.andreaserick.languagecoast.data.WorksheetDifficulty
import com.andreaserick.languagecoast.data.WorksheetDirection
import com.andreaserick.languagecoast.data.WorksheetGenerator
import com.andreaserick.languagecoast.data.WorksheetOptions
import com.andreaserick.languagecoast.data.sharingNotAllowedMessage
import com.andreaserick.languagecoast.testing.FakeFlashcardRepository
import com.andreaserick.languagecoast.testing.FakeReminderScheduler
import com.andreaserick.languagecoast.testing.FakeSettingsRepository
import com.andreaserick.languagecoast.testing.FakeSpeaker
import com.andreaserick.languagecoast.testing.FakeTranslator
import com.andreaserick.languagecoast.testing.FakeWorksheetPrinter
import com.andreaserick.languagecoast.testing.MainDispatcherRule
import com.andreaserick.languagecoast.testing.TEST_CLOCK
import com.andreaserick.languagecoast.testing.TEST_TIME_ZONE
import com.andreaserick.languagecoast.ui.coast.CoastViewModel
import com.andreaserick.languagecoast.ui.mycoast.MyCoastViewModel
import com.andreaserick.languagecoast.ui.settings.AiSharingPromptViewModel
import com.andreaserick.languagecoast.ui.settings.KeyCheckState
import com.andreaserick.languagecoast.ui.settings.ModelCheckState
import com.andreaserick.languagecoast.ui.settings.SettingsViewModel
import com.andreaserick.languagecoast.ui.theme.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.days

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsAndMyCoastViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val flashcards = FakeFlashcardRepository()
    private val settings = FakeSettingsRepository()
    private val scheduler = FakeReminderScheduler()
    private val translator = FakeTranslator()
    private val printer = FakeWorksheetPrinter()
    private val importer by lazy { StarterImporter(flashcards, settings, StarterTranslator(translator), CoroutineScope(Job())) }

    private val builder by lazy { PersonalIslandBuilder(flashcards, settings, translator, StarterTranslator(translator), CoroutineScope(Job())) }

    private fun coastViewModel(coastId: Int) =
        CoastViewModel(
            SavedStateHandle(mapOf("coastId" to coastId, "coastName" to "")), flashcards, settings, TEST_CLOCK, TEST_TIME_ZONE, importer, builder,
            // The generator sorts through the cards on a background thread; here it stays on the test's.
            WorksheetGenerator(translator, settings, flashcards, TEST_CLOCK, TEST_TIME_ZONE, background = UnconfinedTestDispatcher()), printer, translator, FakeSpeaker()
        )

    @Test
    fun paceIsUnknownUntilReadThenPickedPaceIsStored() = runTest {
        settings.pace.value = Pace.Sprint
        val viewModel = SettingsViewModel(settings, flashcards, scheduler)
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.pace.collect {} }

        assertEquals(Pace.Sprint, viewModel.pace.value)
        viewModel.setPace(Pace.Fast)
        assertEquals(Pace.Fast, settings.pace.value)
        assertEquals(Pace.Fast, viewModel.pace.value)
        collector.cancel()
    }

    @Test
    fun sharingPromptAsksForKeyedProviderWithoutPermissionAndClosesOnceAllowed() = runTest {
        settings.translationProvider.value = TranslationProvider.Claude
        settings.claudeKey.value = "sk-ant-test"
        settings.aiSharingAllowed.value = emptySet()
        val viewModel = AiSharingPromptViewModel(settings)
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.awaiting.collect {} }

        assertEquals(TranslationProvider.Claude, viewModel.awaiting.value)
        viewModel.allow(TranslationProvider.Claude)
        assertEquals(null, viewModel.awaiting.value)
        assertTrue(TranslationProvider.Claude.name in settings.aiSharingAllowed.value)
        collector.cancel()
    }

    @Test
    fun sharingPromptStaysAwayWithoutAKey() = runTest {
        settings.translationProvider.value = TranslationProvider.Claude
        settings.aiSharingAllowed.value = emptySet()
        val viewModel = AiSharingPromptViewModel(settings)
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.awaiting.collect {} }

        assertEquals(null, viewModel.awaiting.value)
        collector.cancel()
    }

    @Test
    fun savingApiKeyTrimsItAndShowsConfirmationUntilEdited() = runTest {
        val viewModel = SettingsViewModel(settings, flashcards, scheduler)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.saveKey(TranslationProvider.Gemini, "  my-key  ")

        assertEquals("my-key", settings.apiKey.value)
        assertEquals("my-key", viewModel.uiState.value.savedKey(TranslationProvider.Gemini))
        assertTrue(viewModel.uiState.value.keyJustSaved(TranslationProvider.Gemini))

        viewModel.onKeyEdited(TranslationProvider.Gemini)
        assertFalse(viewModel.uiState.value.keyJustSaved(TranslationProvider.Gemini))
    }

    @Test
    fun providerAndOpenRouterSettingsArePersistedSeparatelyFromGemini() = runTest {
        val viewModel = SettingsViewModel(settings, flashcards, scheduler)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.setTranslationProvider(TranslationProvider.OpenRouter)
        viewModel.setModel(TranslationProvider.OpenRouter, "anthropic/claude-haiku")
        viewModel.saveKey(TranslationProvider.OpenRouter, " sk-or-key ")

        val state = viewModel.uiState.value
        assertEquals(TranslationProvider.OpenRouter, state.translationProvider)
        assertEquals("anthropic/claude-haiku", state.model(TranslationProvider.OpenRouter))
        assertEquals("sk-or-key", state.savedKey(TranslationProvider.OpenRouter))
        assertTrue(state.keyJustSaved(TranslationProvider.OpenRouter))
        assertFalse(state.keyJustSaved(TranslationProvider.Gemini))
        assertEquals("", settings.apiKey.value)

        viewModel.onKeyEdited(TranslationProvider.OpenRouter)
        assertFalse(viewModel.uiState.value.keyJustSaved(TranslationProvider.OpenRouter))
    }

    @Test
    fun savingAKeyWithThePermissionAllowsTheProviderAndRemovingItTakesBothBack() = runTest {
        settings.aiSharingAllowed.value = emptySet()
        val viewModel = SettingsViewModel(settings, flashcards, scheduler)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertFalse(viewModel.uiState.value.sharingAllowed(TranslationProvider.Claude))
        // What runs on the phone sends nothing, so it needs no permission.
        assertTrue(viewModel.uiState.value.sharingAllowed(TranslationProvider.OnDevice))

        // A key pasted from a web page can bring a line break and spaces along.
        viewModel.saveKey(TranslationProvider.Claude, " sk-ant\n-key ", allowSharing = true)

        assertEquals("sk-ant-key", settings.claudeKey.value)
        assertEquals(setOf("Claude"), settings.aiSharingAllowed.value)
        val saved = viewModel.uiState.value
        assertEquals("sk-ant-key", saved.savedKey(TranslationProvider.Claude))
        assertTrue(saved.keyJustSaved(TranslationProvider.Claude))
        assertTrue(saved.sharingAllowed(TranslationProvider.Claude))
        assertFalse(saved.sharingAllowed(TranslationProvider.Gemini))

        viewModel.removeKey(TranslationProvider.Claude)

        assertEquals("", settings.claudeKey.value)
        assertTrue(settings.aiSharingAllowed.value.isEmpty())
        assertEquals("", viewModel.uiState.value.savedKey(TranslationProvider.Claude))
        assertFalse(viewModel.uiState.value.keyJustSaved(TranslationProvider.Claude))
        assertFalse(viewModel.uiState.value.sharingAllowed(TranslationProvider.Claude))
    }

    @Test
    fun aKeySavedBeforeThePermissionExistedIsAllowedOnItsOwn() = runTest {
        settings.aiSharingAllowed.value = emptySet()
        settings.groqKey.value = "gsk-old"
        val asked = mutableListOf<Pair<TranslationProvider, String>>()
        val lister = ModelLister { provider, key ->
            asked += provider to key
            ModelListing.Found(listOf(LiveModel(SettingsDefaults.GROQ_MODEL)))
        }
        val viewModel = SettingsViewModel(settings, flashcards, scheduler, modelLister = lister)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        // Saving a key without the permission stores the key and nothing else: asking Groq whether it works would send the key.
        viewModel.saveKey(TranslationProvider.Groq, "gsk-new")
        assertEquals("gsk-new", settings.groqKey.value)
        assertFalse(viewModel.uiState.value.sharingAllowed(TranslationProvider.Groq))
        assertTrue(asked.isEmpty())
        assertEquals(KeyCheckState(), viewModel.uiState.value.keyCheck)

        viewModel.allowSharing(TranslationProvider.Groq)
        assertEquals(setOf("Groq"), settings.aiSharingAllowed.value)
        assertTrue(viewModel.uiState.value.sharingAllowed(TranslationProvider.Groq))
    }

    @Test
    fun checkingForNewModelsAsksOnlyAProviderTheUserAllowed() = runTest {
        settings.translationProvider.value = TranslationProvider.Claude
        settings.aiSharingAllowed.value = emptySet()
        val asked = mutableListOf<Pair<TranslationProvider, String>>()
        val lister = ModelLister { provider, key ->
            asked += provider to key
            if (key.isBlank()) ModelListing.Failed("Save your key first.")
            else ModelListing.Found(SettingsDefaults.models(provider).map { LiveModel(it) })
        }
        val viewModel = SettingsViewModel(settings, flashcards, scheduler, modelLister = lister)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        // Without a key the check itself says to save one first: saving is the step that asks for the permission.
        viewModel.checkForNewModels()
        assertEquals(
            ModelCheckState(provider = TranslationProvider.Claude, message = "Save your key first.", failed = true),
            viewModel.uiState.value.modelCheck
        )

        // A key from before the app asked for permission: Claude gets nothing, not even the key.
        settings.claudeKey.value = "sk-ant-old"
        asked.clear()
        viewModel.checkForNewModels()
        assertTrue(asked.isEmpty())
        assertEquals(
            ModelCheckState(
                provider = TranslationProvider.Claude,
                message = sharingNotAllowedMessage(TranslationProvider.Claude),
                failed = true,
                needsPermission = true
            ),
            viewModel.uiState.value.modelCheck
        )

        // Allowing it takes that message away, and the next check asks Claude.
        viewModel.allowSharing(TranslationProvider.Claude)
        assertEquals(ModelCheckState(), viewModel.uiState.value.modelCheck)
        viewModel.checkForNewModels()
        assertEquals(listOf(TranslationProvider.Claude to "sk-ant-old"), asked)
        val checked = viewModel.uiState.value.modelCheck
        assertEquals(TranslationProvider.Claude, checked.provider)
        assertFalse(checked.failed)
        assertFalse(checked.needsPermission)
    }

    @Test
    fun aKeyCheckThatFailedCanBeRunAgainWithTheSameKey() = runTest {
        var listing: ModelListing = ModelListing.Failed("Couldn't reach Gemini.")
        var asked = 0
        val lister = ModelLister { _, _ ->
            asked++
            listing
        }
        val viewModel = SettingsViewModel(settings, flashcards, scheduler, modelLister = lister)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.saveKey(TranslationProvider.Gemini, "good-key")
        assertEquals(
            KeyCheckState(provider = TranslationProvider.Gemini, message = "Couldn't reach Gemini.", failed = true),
            viewModel.uiState.value.keyCheck
        )

        // "Check again" saves the same key once more: Gemini is asked again and the old answer goes.
        listing = ModelListing.Found(listOf(LiveModel("gemini-3.5-flash-lite")))
        viewModel.saveKey(TranslationProvider.Gemini, "good-key")
        assertEquals(2, asked)
        assertEquals("good-key", settings.apiKey.value)
        assertEquals(
            KeyCheckState(provider = TranslationProvider.Gemini, message = "Gemini accepted the key."),
            viewModel.uiState.value.keyCheck
        )
    }

    @Test
    fun aSavedKeyIsCheckedWithTheProvider() = runTest {
        var listing: ModelListing = ModelListing.Found(listOf(LiveModel("gemini-3.5-flash-lite")))
        val asked = mutableListOf<Pair<TranslationProvider, String>>()
        val lister = ModelLister { provider, key ->
            asked += provider to key
            listing
        }
        val viewModel = SettingsViewModel(settings, flashcards, scheduler, modelLister = lister)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.saveKey(TranslationProvider.Gemini, "good-key")
        assertEquals(listOf(TranslationProvider.Gemini to "good-key"), asked)
        assertEquals(
            KeyCheckState(provider = TranslationProvider.Gemini, message = "Gemini accepted the key."),
            viewModel.uiState.value.keyCheck
        )

        listing = ModelListing.Failed("Gemini didn't accept the API key.")
        viewModel.saveKey(TranslationProvider.Gemini, "bad-key")
        // The key is kept all the same: the check may only have failed for the connection.
        assertEquals("bad-key", settings.apiKey.value)
        assertEquals(
            KeyCheckState(provider = TranslationProvider.Gemini, message = "Gemini didn't accept the API key.", failed = true),
            viewModel.uiState.value.keyCheck
        )

        // Editing the key again clears what was said about the one before.
        viewModel.onKeyEdited(TranslationProvider.Gemini)
        assertEquals(KeyCheckState(), viewModel.uiState.value.keyCheck)

        // OpenRouter has no list of models to ask for, so its key isn't checked.
        viewModel.saveKey(TranslationProvider.OpenRouter, "sk-or-key")
        assertEquals(2, asked.size)
        assertEquals(KeyCheckState(), viewModel.uiState.value.keyCheck)
    }

    /** Local models that only record what Settings asks to be downloaded, on a connection that is [metered] or not. */
    private class RecordingModelController(var metered: Boolean) : LocalModelController by NoOpLocalModelController() {
        /** The model of each download asked for, with whether it may use mobile data. */
        val installs = mutableListOf<Pair<String, Boolean>>()

        override fun installModel(modelId: String, accessToken: String?, allowMetered: Boolean) {
            installs += modelId to allowMetered
        }

        override fun isOnMeteredNetwork(): Boolean = metered
    }

    @Test
    fun aModelDownloadUsesMobileDataOnlyWhenTheUserAgreed() = runTest {
        val models = RecordingModelController(metered = true)
        val viewModel = SettingsViewModel(settings, flashcards, scheduler, models)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val modelId = LocalAiCatalog.DEFAULT_MODEL_ID

        // On mobile data a large download asks first, and nothing starts.
        viewModel.installLocalModel(modelId)
        assertEquals(modelId, viewModel.uiState.value.meteredWarningModelId)
        assertTrue(models.installs.isEmpty())

        viewModel.installLocalModel(modelId, allowMetered = true)
        assertEquals(null, viewModel.uiState.value.meteredWarningModelId)
        assertEquals(listOf(modelId to true), models.installs)

        // One started on Wi-Fi may not carry on over mobile data when Wi-Fi drops.
        models.metered = false
        viewModel.installLocalModel(modelId)
        assertEquals(listOf(modelId to true, modelId to false), models.installs)
        assertEquals(modelId, settings.localAiModel.value)
    }

    @Test
    fun languageAndModelSelectionsArePersisted() = runTest {
        val viewModel = SettingsViewModel(settings, flashcards, scheduler)

        viewModel.setNativeLanguage("German")
        viewModel.setModel(TranslationProvider.Gemini, "gemini-3.5-flash")

        assertEquals("German", settings.nativeLanguage.value)
        assertEquals("gemini-3.5-flash", settings.geminiModel.value)
    }

    @Test
    fun nativeLanguageOptionsExcludeCoastLanguages() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        val viewModel = SettingsViewModel(settings, flashcards, scheduler)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val options = viewModel.uiState.value.nativeLanguageOptions.map { it.name }
        assertFalse("German" in options)
        assertTrue("English" in options)
    }

    @Test
    fun nativeLanguageCannotBeSetToACoastLanguage() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        val viewModel = SettingsViewModel(settings, flashcards, scheduler)

        viewModel.setNativeLanguage("German")

        assertEquals(SettingsDefaults.NATIVE_LANGUAGE, settings.nativeLanguage.value)
    }

    @Test
    fun myCoastRefreshesStreakAndListsCoastsWithCounts() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        flashcards.seed(islandId = 1, cardCount = 2, coastId = 1)
        flashcards.seed(islandId = 2, cardCount = 3, coastId = 1)
        flashcards.seedCoast(coastId = 2, language = "Icelandic")
        settings.streakCount.value = 3

        val viewModel = MyCoastViewModel(flashcards, settings, TEST_CLOCK, TEST_TIME_ZONE)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val state = viewModel.uiState.value
        assertEquals(1, settings.streakRefreshes)
        assertEquals(listOf("German", "Icelandic"), state.coasts.map { it.coast.displayName })
        assertEquals(listOf(2, 0), state.coasts.map { it.islandCount })
        assertEquals(listOf(5, 0), state.coasts.map { it.cardCount })
        assertEquals(3, state.streakCount)
        assertFalse(state.isLoading)
    }

    @Test
    fun coastSummaryCountsIslandsStudiedThisWeek() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        flashcards.seed(islandId = 1, cardCount = 1, coastId = 1)
        flashcards.seed(islandId = 2, cardCount = 1, coastId = 1)
        flashcards.seed(islandId = 3, cardCount = 1, coastId = 1)
        flashcards.markIslandStudied(1, TEST_CLOCK.now().toEpochMilliseconds())
        flashcards.markIslandStudied(2, (TEST_CLOCK.now() - 10.days).toEpochMilliseconds())

        val viewModel = MyCoastViewModel(flashcards, settings, TEST_CLOCK, TEST_TIME_ZONE)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val summary = viewModel.uiState.value.coasts.single()
        assertEquals(1, summary.islandsStudiedRecently)
        assertEquals(TEST_CLOCK.now().toEpochMilliseconds(), summary.lastStudied)
        assertEquals(LocalDate(2026, 10, 9), viewModel.uiState.value.today)
    }

    @Test
    fun deletedCoastCanBeRestoredWithItsIslandsAndCards() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        flashcards.seed(islandId = 1, cardCount = 2, coastId = 1)
        val viewModel = MyCoastViewModel(flashcards, settings, TEST_CLOCK, TEST_TIME_ZONE)
        var deleted: DeletedContent? = null

        viewModel.deleteCoast(flashcards.coasts.value.single()) { deleted = it }
        assertTrue(flashcards.coasts.value.isEmpty())
        assertTrue(flashcards.cards.value.isEmpty())

        viewModel.restore(deleted!!)
        assertEquals(listOf("German"), flashcards.coasts.value.map { it.language })
        assertEquals(listOf("Island 1"), flashcards.islands.value.map { it.name })
        assertEquals(2, flashcards.cards.value.size)
    }

    @Test
    fun changingReminderSettingsReschedules() = runTest {
        val viewModel = SettingsViewModel(settings, flashcards, scheduler)

        viewModel.setReminderTime(LocalTime(7, 30))
        assertEquals(ReminderSettings(enabled = true, time = LocalTime(7, 30)), settings.reminderSettings.value)

        viewModel.setRemindersEnabled(false)
        assertEquals(ReminderSettings(enabled = false, time = LocalTime(7, 30)), settings.reminderSettings.value)
        assertEquals(2, scheduler.reschedules)
    }

    @Test
    fun newCoastLanguagesExcludeNativeLanguageAndExistingCoasts() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        val viewModel = MyCoastViewModel(flashcards, settings, TEST_CLOCK, TEST_TIME_ZONE)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val available = viewModel.uiState.value.availableLanguages.map { it.name }
        assertFalse(SettingsDefaults.NATIVE_LANGUAGE in available)
        assertFalse("German" in available)
        assertTrue("Icelandic" in available)
    }

    @Test
    fun addingCoastMakesItActive() = runTest {
        val viewModel = MyCoastViewModel(flashcards, settings, TEST_CLOCK, TEST_TIME_ZONE)

        viewModel.addCoast("Norwegian")

        val coast = flashcards.coasts.value.single()
        assertEquals("Norwegian", coast.language)
        assertEquals(coast.coastId, settings.activeCoastId.value)
    }

    @Test
    fun deletingCoastRemovesItsIslandsAndCardsOnly() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        flashcards.seed(islandId = 1, cardCount = 2, coastId = 1)
        flashcards.seedCoast(coastId = 2, language = "Icelandic")
        flashcards.seed(islandId = 2, cardCount = 1, coastId = 2)
        val viewModel = MyCoastViewModel(flashcards, settings, TEST_CLOCK, TEST_TIME_ZONE)

        viewModel.deleteCoast(flashcards.coasts.value.first()) {}

        assertEquals(listOf("Icelandic"), flashcards.coasts.value.map { it.language })
        assertEquals(listOf(2), flashcards.islands.value.map { it.islandId })
        assertEquals(1, flashcards.cards.value.size)
    }

    @Test
    fun coastShowsOnlyItsOwnIslandsAndBecomesActive() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        flashcards.seed(islandId = 1, cardCount = 1, coastId = 1)
        flashcards.seedCoast(coastId = 2, language = "Icelandic")
        flashcards.seed(islandId = 2, cardCount = 1, coastId = 2)

        val viewModel = coastViewModel(coastId = 2)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        assertEquals("Icelandic", viewModel.uiState.value.coastName)
        assertEquals(listOf("Island 2"), viewModel.uiState.value.islands.map { it.island.name })
        assertEquals(2, settings.activeCoastId.value)
    }

    @Test
    fun coastOffersEveryStarterTopicItDoesNotHaveYet() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        settings.markStarterTopicAdded(1, "Numbers")
        flashcards.addFlashcard(1, "one", "eins", "Numbers")
        settings.markStarterTopicAdded(1, "Colours") // Its island was deleted since, so it can be added again.
        settings.markStarterTopicAdded(2, "Greetings") // Another coast's topics don't count.
        val viewModel = coastViewModel(coastId = 1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val topics = viewModel.uiState.value.starterTopics
        assertEquals(PhraseBank.THEMES.size - 1, topics.size)
        assertTrue(topics.none { it.theme.category == "Numbers" })
        val aboutMe = topics.single { it.theme.category == "About Me" }
        assertEquals(listOf("name", "city", "country", "home country", "hometown", "job"), aboutMe.profileBlanks)
        // "I'm [number] years old." and the like need a value per sentence, so a whole-topic import leaves them out.
        assertTrue(aboutMe.sentenceCount < aboutMe.theme.sentences.size)
        assertTrue(aboutMe.sentenceCount >= 10)
        assertEquals("German", viewModel.uiState.value.coastLanguage)
    }

    @Test
    fun addingAStarterTopicMakesAnIslandWithEverySentenceTranslated() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        settings.translationProvider.value = TranslationProvider.OnDevice
        val greetings = PhraseBank.theme("Greetings")!!

        importer.run(1, listOf("Greetings"), emptyMap())

        val island = flashcards.islands.value.single()
        assertEquals("Greetings", island.name)
        assertEquals("👋", island.emoji)
        assertEquals(greetings.sentences, flashcards.cards.value.map { it.nativeText })
        assertTrue(flashcards.cards.value.all { it.targetText == "Hola" })
        assertEquals(setOf("1:Greetings"), settings.starterTopicsAdded.value)
        val progress = importer.progress.value!!
        assertTrue(progress.isFinished)
        assertEquals(greetings.sentences.size, progress.added)
        assertEquals(0, progress.failed)
        assertTrue(translator.lastRequest?.context!!.startsWith("A phrasebook entry from the topic \"Greetings\""))
        assertEquals("Greetings", translator.lastRequest?.userCategory)
    }

    @Test
    fun addingAStarterTopicFillsInTheProfileAndSkipsWhatItCannot() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        settings.translationProvider.value = TranslationProvider.OnDevice
        flashcards.seed(islandId = 1, cardCount = 1, coastId = 1)
        flashcards.cards.value = flashcards.cards.value.map { it.copy(nativeText = "I'm here on holiday.") }

        importer.run(1, listOf("About Me"), mapOf("name" to "Anna", "city" to "Oslo"))

        val added = flashcards.cards.value.map { it.nativeText }
        assertTrue("My name is Anna." in added)
        assertTrue("I live in Oslo." in added)
        assertTrue(added.none { "[" in it }) // No blank left unfilled.
        assertTrue(added.none { it.startsWith("I'm from") }) // [home country] wasn't given.
        assertTrue(added.none { it.startsWith("I work as") })
        assertEquals(1, added.count { it == "I'm here on holiday." }) // Already on the coast: not added twice.
    }

    @Test
    fun addingStarterTopicsWithTheModelTranslatesInBatches() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        settings.apiKey.value = "key"
        val colours = PhraseBank.theme("Colours")!!
        translator.completion = Completion(colours.sentences.mapIndexed { i, _ -> "${i + 1} || Farbe ${i + 1}" }.joinToString("\n"))

        importer.run(1, listOf("Colours"), emptyMap())

        assertEquals(colours.sentences.size, flashcards.cards.value.size)
        assertEquals("Farbe 1", flashcards.cards.value.first().targetText)
        // One translation prompt and one natural-speech check per batch.
        assertEquals(2 * (colours.sentences.size / StarterTranslator.BATCH_SIZE + 1), translator.prompts.size)
        assertTrue(translator.prompts.first().contains("dictionary form"))
        assertTrue(translator.prompts[1].contains("native speaker of German"))
        assertEquals(0, translator.requests) // Nothing fell back to one-by-one translation.
    }

    @Test
    fun theNaturalCheckRewritesWhatANativeWouldSayDifferently() = runTest {
        flashcards.coasts.value = listOf(Coast(coastId = 1, language = "Spanish", region = "Mexico"))
        settings.apiKey.value = "key"
        val greetings = PhraseBank.theme("Greetings")!!
        translator.completionFor = { prompt ->
            if ("native speaker of Spanish from Mexico" in prompt) Completion("1 || ¿Qué tal? || In Mexico people greet more casually.")
            else Completion(greetings.sentences.mapIndexed { i, _ -> "${i + 1} || Traducción ${i + 1}" }.joinToString("\n"))
        }

        importer.run(1, listOf("Greetings"), emptyMap())

        val first = flashcards.cards.value.first()
        assertEquals("¿Qué tal?", first.targetText)
        assertEquals(listOf("Traducción 1"), first.alternatives)
        assertEquals("In Mexico people greet more casually.", first.note)
        val second = flashcards.cards.value[1]
        assertEquals("Traducción 2", second.targetText)
        assertTrue(second.alternatives.isEmpty())
        assertTrue(translator.prompts.first().contains("Spanish as spoken in Mexico"))
    }

    @Test
    fun addingStarterTopicsWithoutAProviderReportsTheProblem() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        settings.translationProvider.value = TranslationProvider.Gemini
        settings.apiKey.value = ""

        importer.run(1, listOf("Greetings"), emptyMap())

        val progress = importer.progress.value!!
        assertTrue(progress.isFinished)
        assertTrue(progress.error!!.contains("Gemini"))
        assertTrue(flashcards.cards.value.isEmpty())
        assertTrue(settings.starterTopicsAdded.value.isEmpty())
    }

    /** A German coast with [cardCount] cards, a Gemini key, and a model that answers with three sentences. */
    private fun coastForWorksheets(cardCount: Int = 6) {
        flashcards.seedCoast(coastId = 1, language = "German")
        flashcards.seed(islandId = 1, cardCount = cardCount, coastId = 1)
        settings.apiKey.value = "key"
        translator.completion = Completion("t1 t2 || n1 n2\nt3 t4 || n3 n4\nt5 t6 || n5 n6")
    }

    @Test
    fun aSheetIsRememberedForTheNextOnlyOnceItsPdfWasMadeAndItsOptionsOutliveThePage() = runTest {
        coastForWorksheets()
        printer.fails = true
        val viewModel = coastViewModel(coastId = 1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        val options = WorksheetOptions(count = 3, difficulty = WorksheetDifficulty.Hard, islandIds = setOf(1))

        viewModel.setWorksheetOptions(options)
        viewModel.createWorksheet()
        // No PDF, so nothing to steer the next sheet away from.
        assertTrue(viewModel.uiState.value.worksheet.error.orEmpty().contains("PDF couldn't be made"))
        assertTrue(settings.storedWorksheetHistory.value.isEmpty())

        printer.fails = false
        viewModel.createWorksheet()
        assertEquals(listOf("t1 t2", "t3 t4", "t5 t6"), settings.storedWorksheetHistory.value.getValue(1).targetSentences)

        // Going back from the page clears its view model; the next visit finds the form as it was left.
        val again = coastViewModel(coastId = 1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { again.uiState.collect {} }
        assertEquals(options, again.uiState.value.worksheet.options)
    }

    @Test
    fun aWaitForABusyProviderShowsWhileTheSheetIsWritten() = runTest {
        coastForWorksheets()
        var busy = true
        translator.completionFor = {
            if (busy) {
                busy = false
                Completion.busy("Gemini is busy.", retryAfterSeconds = 30)
            } else {
                Completion("t1 t2 || n1 n2\nt3 t4 || n3 n4\nt5 t6 || n5 n6")
            }
        }
        val viewModel = coastViewModel(coastId = 1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        viewModel.setWorksheetOptions(WorksheetOptions(count = 3))

        viewModel.createWorksheet()
        testScheduler.advanceTimeBy(10_500)
        assertEquals(20, viewModel.uiState.value.worksheet.waitSeconds)
        assertTrue(viewModel.uiState.value.worksheet.isCreating)

        testScheduler.advanceUntilIdle()
        assertEquals(0, viewModel.uiState.value.worksheet.waitSeconds)
        assertEquals(3, viewModel.uiState.value.worksheet.sentenceCount)
    }

    @Test
    fun coastMakesAPracticeSheetFromItsCardsAsThePickedOptionsAsk() = runTest {
        coastForWorksheets()
        val viewModel = coastViewModel(coastId = 1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        assertTrue(viewModel.uiState.value.canPrintWorksheets)
        assertEquals(6, viewModel.uiState.value.cardCount)
        assertEquals(WorksheetOptions(count = 10, difficulty = WorksheetDifficulty.Medium), viewModel.uiState.value.worksheet.options)

        viewModel.setWorksheetOptions(WorksheetOptions(count = 3, difficulty = WorksheetDifficulty.Hard, direction = WorksheetDirection.ToNative))
        viewModel.createWorksheet()

        val worksheet = viewModel.uiState.value.worksheet
        assertFalse(worksheet.isCreating)
        assertEquals("german-practice-2026-10-09.pdf", worksheet.pdf?.fileName)
        assertEquals(3, worksheet.sentenceCount)
        val sheet = printer.printed.single()
        assertEquals("German", sheet.coastName)
        assertEquals("German" to "English", sheet.fromLanguage to sheet.toLanguage)
        assertEquals(listOf("t1 t2", "t3 t4", "t5 t6"), sheet.sentences.map { it.targetText })
        assertEquals(6 to 1, sheet.cardCount to sheet.islandCount)
        // The picked difficulty reaches the request: a hard sheet's sentences are longer and have two parts.
        assertTrue("a longer sentence of 9 to 16 words in two parts that belong together" in translator.prompts.first())

        viewModel.startNewWorksheet()
        assertEquals(null, viewModel.uiState.value.worksheet.pdf)
        // What was picked stays for the next sheet.
        assertEquals(WorksheetDifficulty.Hard, viewModel.uiState.value.worksheet.options.difficulty)
    }

    @Test
    fun coastMakesACustomSheetFromABriefAndCountsItsExercises() = runTest {
        coastForWorksheets()
        translator.completion = Completion("short || Write the plural. || der Hund || die Hunde\nshort || Write the plural. || die Maus || die Mäuse")
        val viewModel = coastViewModel(coastId = 1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.setWorksheetOptions(WorksheetOptions(count = 3, kind = SheetKind.Custom, brief = "Plural from the singular"))
        viewModel.createWorksheet()

        val worksheet = viewModel.uiState.value.worksheet
        assertEquals("german-custom-practice-2026-10-09.pdf", worksheet.pdf?.fileName)
        // Two of the three asked for came back: the ready sheet says so.
        assertEquals(2, worksheet.sentenceCount)
        assertEquals(listOf("der Hund", "die Maus"), printer.printed.single().exercises.map { it.task })
    }

    @Test
    fun aCustomSheetsBriefIsRememberedForItsCoastAndFilledInWhenTheCustomSheetIsOpenedAgain() = runTest {
        coastForWorksheets()
        flashcards.seedCoast(coastId = 2, language = "Spanish")
        flashcards.seed(islandId = 2, cardCount = 6, coastId = 2)
        settings.recordWorksheetBrief(1, "Past tense")
        settings.recordWorksheetBrief(2, "Ser or estar")
        translator.completion = Completion("short || Write the plural. || der Hund || die Hunde\nshort || Write the plural. || die Maus || die Mäuse")
        val first = coastViewModel(coastId = 1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { first.uiState.collect {} }

        first.setWorksheetOptions(WorksheetOptions(count = 3, kind = SheetKind.Custom, brief = "Plural from the singular"))
        first.createWorksheet()
        // The brief just used leads the recent ones; the other coast's brief is not among them.
        assertEquals(listOf("Plural from the singular", "Past tense"), first.uiState.value.worksheet.recentBriefs)

        // Coming back to the coast later: the form is as it was left.
        val again = coastViewModel(coastId = 1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { again.uiState.collect {} }
        assertEquals(WorksheetOptions(count = 3, kind = SheetKind.Custom, brief = "Plural from the singular"), again.uiState.value.worksheet.options)
        // Switching to a custom sheet with no brief fills in the last one.
        again.setWorksheetOptions(again.uiState.value.worksheet.options.copy(kind = SheetKind.Translation, brief = ""))
        again.setWorksheetOptions(again.uiState.value.worksheet.options.copy(kind = SheetKind.Custom))
        assertEquals("Plural from the singular", again.uiState.value.worksheet.options.brief)
        assertEquals(listOf("Plural from the singular", "Past tense"), again.uiState.value.worksheet.recentBriefs)
        // A brief the learner cleared on purpose stays cleared while the sheet stays custom.
        again.setWorksheetOptions(again.uiState.value.worksheet.options.copy(brief = ""))
        assertEquals("", again.uiState.value.worksheet.options.brief)

        // A translation sheet leaves the briefs alone, even with an old brief still in its options.
        again.setWorksheetOptions(again.uiState.value.worksheet.options.copy(kind = SheetKind.Translation, brief = "Leftover"))
        translator.completion = Completion("t1 t2 || n1 n2\nt3 t4 || n3 n4\nt5 t6 || n5 n6")
        again.createWorksheet()
        assertEquals(listOf("Plural from the singular", "Past tense"), settings.worksheetBriefs(1).first())
        assertEquals(listOf("Ser or estar"), settings.worksheetBriefs(2).first())
    }

    @Test
    fun aPracticeSheetThatCannotBeMadeSaysWhy() = runTest {
        coastForWorksheets()
        settings.apiKey.value = ""
        val viewModel = coastViewModel(coastId = 1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.createWorksheet()
        assertTrue(viewModel.uiState.value.worksheet.error.orEmpty().contains("API key"))
        assertEquals(null, viewModel.uiState.value.worksheet.pdf)
        assertTrue(printer.printed.isEmpty())

        // Changing an option clears the message; a PDF that can't be written is reported too.
        settings.apiKey.value = "key"
        printer.fails = true
        viewModel.setWorksheetOptions(WorksheetOptions(count = 3))
        assertEquals(null, viewModel.uiState.value.worksheet.error)
        viewModel.createWorksheet()
        assertTrue(viewModel.uiState.value.worksheet.error.orEmpty().contains("PDF couldn't be made"))
        assertFalse(viewModel.uiState.value.worksheet.isCreating)
    }

    @Test
    fun theNumberOfSentencesStaysWithinItsLimits() = runTest {
        coastForWorksheets()
        val viewModel = coastViewModel(coastId = 1)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        viewModel.setWorksheetOptions(WorksheetOptions(count = 0))
        assertEquals(3, viewModel.uiState.value.worksheet.options.count)
        viewModel.setWorksheetOptions(WorksheetOptions(count = 500))
        assertEquals(500, viewModel.uiState.value.worksheet.options.count)
        viewModel.setWorksheetOptions(WorksheetOptions(count = 501))
        assertEquals(500, viewModel.uiState.value.worksheet.options.count)
    }

    @Test
    fun deletingIslandRemovesItAndItsCards() = runTest {
        flashcards.seed(islandId = 1, cardCount = 2)
        val viewModel = coastViewModel(coastId = 1)

        viewModel.deleteIsland(flashcards.islands.value.single()) {}

        assertTrue(flashcards.islands.value.isEmpty())
        assertTrue(flashcards.cards.value.isEmpty())
    }

    @Test
    fun myCoastCountsTheWeeklyGoalFreezeAndLeakyWords() = runTest {
        flashcards.seedCoast(coastId = 1, language = "German")
        flashcards.seed(islandId = 1, cardCount = 2, coastId = 1)
        flashcards.seed(islandId = 2, cardCount = 1, coastId = 1)
        // TEST_CLOCK is Friday 2026-10-09; Monday the 5th starts the week.
        flashcards.markIslandStudied(1, TEST_CLOCK.now().toEpochMilliseconds())
        flashcards.markIslandStudied(2, (TEST_CLOCK.now() - 6.days).toEpochMilliseconds())
        flashcards.cards.update { all -> all.map { if (it.islandId == 1 && it.nativeText == "n1") it.copy(lapses = 3) else it } }
        settings.weeklyGoal.value = 3
        settings.freezeUsedOn.value = LocalDate(2026, 10, 7)

        val viewModel = MyCoastViewModel(flashcards, settings, TEST_CLOCK, TEST_TIME_ZONE)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

        val state = viewModel.uiState.value
        assertEquals(3, state.weeklyGoal)
        assertEquals(1, state.islandsThisWeek)
        assertEquals(LocalDate(2026, 10, 7), state.freezeUsedOn)
        assertEquals(1, state.leakyCount)
    }

    @Test
    fun lookAndFeelAndGoalSettingsAreSaved() = runTest {
        val viewModel = SettingsViewModel(settings, flashcards, scheduler)

        viewModel.setThemeMode(ThemeMode.Light)
        viewModel.setHapticsEnabled(false)
        viewModel.setSoundsEnabled(false)
        viewModel.setWeeklyGoal(7)

        assertEquals("light", settings.themeMode.value)
        assertFalse(settings.hapticsEnabled.value)
        assertFalse(settings.soundsEnabled.value)
        assertEquals(7, settings.weeklyGoal.value)
    }
}
