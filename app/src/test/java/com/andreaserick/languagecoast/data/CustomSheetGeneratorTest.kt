package com.andreaserick.languagecoast.data

import com.andreaserick.languagecoast.testing.FakeFlashcardRepository
import com.andreaserick.languagecoast.testing.FakeSettingsRepository
import com.andreaserick.languagecoast.testing.FakeTranslator
import com.andreaserick.languagecoast.testing.TEST_CLOCK
import com.andreaserick.languagecoast.testing.TEST_TIME_ZONE
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.random.Random

/** Custom sheets through [WorksheetGenerator]: the same coast as in [WorksheetGeneratorTest], a brief in place of the translation task. */
@OptIn(ExperimentalCoroutinesApi::class)
class CustomSheetGeneratorTest {

    private val flashcards = FakeFlashcardRepository()
    private val settings = FakeSettingsRepository()
    private val translator = FakeTranslator()
    private val generator = WorksheetGenerator(translator, settings, flashcards, TEST_CLOCK, TEST_TIME_ZONE, Random(1))

    private val plural = WorksheetOptions(count = 3, kind = SheetKind.Custom, brief = "Plural from the singular", forms = setOf(ExerciseForm.ShortAnswer))

    @Before
    fun setUp() {
        flashcards.coasts.value = listOf(Coast(coastId = 1, language = "German", region = "Austria"), Coast(coastId = 2, language = "Spanish"))
        flashcards.islands.value = listOf(
            LanguageIsland(islandId = 1, coastId = 1, name = "Travel"),
            LanguageIsland(islandId = 2, coastId = 1, name = "Food"),
            LanguageIsland(islandId = 3, coastId = 2, name = "Saludos")
        )
        flashcards.cards.value = listOf(
            Flashcard(cardId = 1, islandId = 1, nativeText = "the station", targetText = "der Bahnhof"),
            Flashcard(cardId = 2, islandId = 1, nativeText = "the beach", targetText = "der Strand"),
            Flashcard(cardId = 3, islandId = 1, nativeText = "the train", targetText = "der Zug"),
            Flashcard(cardId = 4, islandId = 2, nativeText = "the apple", targetText = "der Apfel"),
            Flashcard(cardId = 5, islandId = 2, nativeText = "the coffee", targetText = "der Kaffee"),
            Flashcard(cardId = 6, islandId = 2, nativeText = "the bread", targetText = "das Brot"),
            Flashcard(cardId = 7, islandId = 3, nativeText = "Good morning", targetText = "Buenos días")
        )
        settings.apiKey.value = "key"
    }

    /** A reply of short-answer exercises, one line each, all with the same instruction. */
    private fun shortAnswers(vararg pairs: Pair<String, String>) =
        Completion(pairs.joinToString("\n") { "short || Write the plural. || ${it.first} || ${it.second} || -" })

    /** How many exercises [prompt] asks for. */
    private fun asked(prompt: String): Int = Regex("Write (\\d+) exercises?").find(prompt)!!.groupValues[1].toInt()

    @Test
    fun aCustomSheetIsWrittenFromTheBriefWithTheCoastsCardsAsItsWords() = runTest {
        settings.wording.value = Wording.Feminine
        translator.completion = shortAnswers("der Bahnhof" to "die Bahnhöfe", "der Zug" to "die Züge", "der Apfel" to "die Äpfel", "das Brot" to "die Brote")

        val sheet = (generator.generate(1, plural) as WorksheetResult.Ready).worksheet

        assertTrue(sheet.isCustom)
        assertEquals(listOf("der Bahnhof", "der Zug", "der Apfel"), sheet.exercises.map { it.task })
        assertEquals("die Bahnhöfe", sheet.exercises.first().answer)
        assertTrue(sheet.sentences.isEmpty())
        assertEquals(3, sheet.exerciseCount)
        assertEquals(6 to 2, sheet.cardCount to sheet.islandCount)
        assertEquals("german-custom-practice-2026-10-09.pdf", sheet.fileName)

        // One request, for a few to spare, with the brief, the coast's cards as words, the region and the wording.
        val prompt = translator.prompts.single()
        assertEquals(5, asked(prompt))
        assertTrue("\"Plural from the singular\"" in prompt)
        assertTrue("der Zug = the train" in prompt)
        assertFalse("Buenos días" in prompt)
        assertTrue(prompt.startsWith("You are a native German speaker from Austria"))
        assertTrue(speakerRule(Wording.Feminine, "German") in prompt)
        assertTrue(prompt.endsWith("short || [instruction in English] || [task in German] || [answer in German] || " +
            "[the German words of the task that are not on the flashcards, each with its English meaning, as \"word = meaning; word = meaning\", or - if there are none]"))
        // A custom sheet's tasks stay out of the translation sheets' history: they aren't sentences to avoid there.
        assertTrue(settings.storedWorksheetHistory.value.isEmpty())
    }

    @Test
    fun aMixedSheetHasMultipleChoiceWithThreeOptionsAndDropsTheOnesWithout() = runTest {
        translator.completion = Completion(
            """
            choice || Pick the right article. || Ich fahre mit ___ Zug. || b || a) den; b) dem; c) der
            choice || Pick the right article. || Ich esse ___ Apfel. || den || a) den; b) dem
            choice || Pick the right article. || Ich gehe zu ___ Bahnhof. || zum || a) zum; b) zur; c) zu
            short || Write the plural. || das Brot || die Brote || -
            choice || Pick the right article. || Wir sitzen an ___ Strand. || das || a) dem; b) den; c) der
            """.trimIndent()
        )

        val sheet = (generator.generate(1, plural.copy(brief = "Articles after prepositions", forms = emptySet())) as WorksheetResult.Ready).worksheet

        // Two options, or an answer that isn't one of them, and the exercise is gone; the letter is read as its option.
        assertEquals(listOf("Ich fahre mit ___ Zug.", "Ich gehe zu ___ Bahnhof.", "das Brot"), sheet.exercises.map { it.task })
        val first = sheet.exercises.first()
        assertEquals(Exercise(ExerciseForm.MultipleChoice, "Pick the right article.", "Ich fahre mit ___ Zug.", "dem", first.options), first)
        assertEquals(setOf("den", "dem", "der"), first.options.toSet())
        // Left to the model, the prompt offers multiple choice and asks for its options.
        val prompt = translator.prompts.single()
        assertTrue("- A \"choice\" exercise" in prompt)
        assertTrue("[the three options, as \"a) option; b) option; c) option\", or - if it is not multiple choice]" in prompt)
    }

    @Test
    fun aModelThatSendsTooFewExercisesIsAskedForTheRestAndRepeatsDontCount() = runTest {
        val answers = ArrayDeque(
            listOf(
                shortAnswers("der Zug" to "die Züge", "der Apfel" to "die Äpfel"),
                shortAnswers("Der Zug" to "die Züge", "das Brot" to "die Brote"),
                shortAnswers("der Strand" to "die Strände")
            )
        )
        translator.completionFor = { answers.removeFirstOrNull() ?: Completion("Nothing more.") }
        val progress = mutableListOf<Int>()

        val sheet = (generator.generate(1, plural.copy(count = 4)) { progress += it } as WorksheetResult.Ready).worksheet

        assertEquals(listOf("der Zug", "der Apfel", "das Brot", "der Strand"), sheet.exercises.map { it.task })
        assertEquals(listOf(2, 3, 4), progress)
        assertEquals(listOf(6, 4, 3), translator.prompts.map(::asked))
        assertTrue("- Do not repeat any of these, which are already in the exercise: der Zug | der Apfel" in translator.prompts[1])
        assertFalse("Do not repeat any of these" in translator.prompts[0])
    }

    @Test
    fun aRequestThatIsTooMuchIsMadeAgainWithHalfAsManyAndABusyProviderIsWaitedFor() = runTest {
        val tooSlow = Completion.tooLarge("Gemini took too long to answer. Try again or pick a faster model.")
        var answered = 0
        var busy = true
        translator.completionFor = { prompt ->
            val size = asked(prompt)
            when {
                size > 6 -> tooSlow
                busy -> { busy = false; Completion.busy("Claude is busy or rate-limited. Wait a moment and try again.", retryAfterSeconds = 20) }
                else -> {
                    answered++
                    Completion((1..size).joinToString("\n") { "short || Write the plural. || Wort $answered $it || Wörter $answered $it" })
                }
            }
        }

        val sheet = (generator.generate(1, plural.copy(count = 10)) as WorksheetResult.Ready).worksheet

        assertEquals(10, sheet.exercises.size)
        assertEquals(listOf(12, 6, 6, 6), translator.prompts.map(::asked))
        assertEquals(20_000L, testScheduler.currentTime)
    }

    @Test
    fun aReplyWithNoUsableExerciseFailsWithAMessageThatSaysWhatToTry() = runTest {
        // Every exercise shows its answer, or isn't an exercise at all.
        translator.completion = Completion(
            "Sure! Here is some grammar.\nshort || Write the plural. || die Züge (der Zug) || die Züge\nthe plural || der Zug || die Züge"
        )
        assertEquals(WorksheetResult.Failed(CUSTOM_SHEET_UNUSABLE), generator.generate(1, plural))
        assertEquals("Couldn't make exercises from that brief. Try saying which grammar to practise.", CUSTOM_SHEET_UNUSABLE)

        // A provider that can't be reached says so, and isn't asked again.
        translator.prompts.clear()
        translator.completion = Completion.failure("No internet connection.")
        assertEquals(WorksheetResult.Failed("No internet connection."), generator.generate(1, plural))
        assertEquals(1, translator.prompts.size)
    }

    @Test
    fun aCustomSheetNeedsOnlyOneCardToTakeItsWordsFrom() = runTest {
        // The Spanish coast has a single card: enough for a custom sheet, whose cards are only words to reach for.
        translator.completion = Completion("short || Write the plural. || el perro || los perros\nshort || Write the plural. || la casa || las casas")
        val sheet = (generator.generate(2, plural) as WorksheetResult.Ready).worksheet
        assertEquals(listOf("el perro", "la casa"), sheet.exercises.map { it.task })
        assertTrue("Buenos días = Good morning" in translator.prompts.first())

        // A translation sheet still needs five, and a custom sheet of topics without cards has none to go on.
        assertTrue((generator.generate(2, WorksheetOptions(count = 3)) as WorksheetResult.Failed).message.contains("at least 5 cards"))
        val none = generator.generate(1, plural.copy(islandIds = setOf(99))) as WorksheetResult.Failed
        assertEquals("A custom sheet needs a card to take its words from. Pick more topics.", none.message)
    }

    @Test
    fun aLocalModelIsAskedForAFewExercisesAtATimeWithoutWordHelp() = runTest {
        settings.translationProvider.value = TranslationProvider.LocalAi
        var round = 0
        translator.completionFor = {
            round++
            Completion((1..5).joinToString("\n") { "short || Write the plural. || Wort $round $it || Wörter $round $it" })
        }

        val sheet = (generator.generate(1, plural.copy(count = 10)) as WorksheetResult.Ready).worksheet

        assertEquals(10, sheet.exercises.size)
        assertEquals(listOf(5, 5), translator.prompts.map(::asked))
        assertTrue(translator.prompts.all { it.endsWith("short || [instruction in English] || [task in German] || [answer in German]") })
    }

    @Test
    fun aGapFillSheetKeepsOnlyGapFillsWithOneGapThatDontGiveTheirAnswerAway() = runTest {
        translator.completion = Completion(
            """
            gap || Put it in the dative. || Ich fahre mit ___ (der Zug). || dem Zug || fahre = go
            gap || Put it in the dative. || Ich gebe ___ (der Bahnhof) ___ (der Apfel). || dem Bahnhof, den Apfel
            gap || Put it in the dative. || Ich esse dem Apfel. || dem Apfel
            gap || Put it in the dative. || Mit dem Kaffee? Ich warte mit ___ (der Kaffee). || dem Kaffee
            short || Write the plural. || der Strand || die Strände
            gap || Put it in the dative. || Ich gehe zu ____ (der Strand). || dem Strand || Strand = beach; gehe = walk
            gap || Put it in the dative. || Er hilft ___ (die Frau). || der Frau || hilft = helps; Frau = woman
            """.trimIndent()
        )
        val dative = WorksheetOptions(count = 3, kind = SheetKind.Custom, brief = "Nominative → dative", forms = setOf(ExerciseForm.GapFill))

        val sheet = (generator.generate(1, dative) as WorksheetResult.Ready).worksheet

        // No gap, two gaps, an answer in plain view and a form that wasn't ticked are all left out.
        assertEquals(listOf("Ich fahre mit ___ (der Zug).", "Ich gehe zu ___ (der Strand).", "Er hilft ___ (die Frau)."), sheet.exercises.map { it.task })
        assertTrue(sheet.exercises.all { it.form == ExerciseForm.GapFill })
        assertEquals("dem Zug", sheet.exercises.first().answer)
        // Word help keeps the task's words that are on no card, and never the answer's.
        assertEquals(listOf(listOf("fahre"), listOf("gehe"), listOf("hilft")), sheet.exercises.map { e -> e.wordHelp.map { it.word } })

        val prompt = translator.prompts.single()
        assertTrue("A \"gap\" exercise is a sentence with exactly one gap, written as ___" in prompt)
        assertFalse("A \"short\" exercise" in prompt)
        assertTrue(prompt.substringAfter("in this format:\n").startsWith("gap || [instruction in English] || [task in German] || [answer in German] || "))
    }

    @Test
    fun aSheetWithNoFormTickedMixesEveryForm() = runTest {
        translator.completion = Completion(
            """
            gap || Put it in the dative. || Ich fahre mit ___ (der Zug). || dem Zug
            gap || Put it in the dative. || Ich gehe zu ___ (der Strand). || dem Strand
            gap || Put it in the dative. || Er hilft ___ (die Frau). || der Frau
            short || Write the plural. || der Strand || die Strände
            short || Write the plural. || der Apfel || die Äpfel
            """.trimIndent()
        )

        val sheet = (generator.generate(1, plural.copy(count = 4, forms = emptySet())) as WorksheetResult.Ready).worksheet

        // A model that writes no multiple choice still fills the sheet, shared between the forms it did write.
        assertEquals(listOf(ExerciseForm.GapFill, ExerciseForm.GapFill, ExerciseForm.ShortAnswer, ExerciseForm.ShortAnswer), sheet.exercises.map { it.form })
        assertTrue(translator.prompts.single().substringAfter("in this format:\n").startsWith("[form: gap, choice, short] || "))
    }

    @Test
    fun onlyTheTickedFormsAreAskedForAndKeptAndTheSparesAreTrimmedWithTheFormsInBalance() = runTest {
        translator.completion = Completion(
            """
            gap || Put it in the dative. || Ich fahre mit ___ (der Zug). || dem Zug
            gap || Put it in the dative. || Ich gehe zu ___ (der Strand). || dem Strand
            gap || Put it in the dative. || Er hilft ___ (die Frau). || der Frau
            short || Write the plural. || der Apfel || die Äpfel
            gap || Put it in the dative. || Wir danken ___ (der Lehrer). || dem Lehrer
            choice || Pick the right article. || Ich sitze in ___ Zug. || dem || a) dem; b) den; c) der
            choice || Pick the right article. || Ich esse mit ___ Kind. || dem || a) dem; b) das; c) der
            """.trimIndent()
        )

        val options = plural.copy(count = 4, brief = "Dative after prepositions", forms = setOf(ExerciseForm.GapFill, ExerciseForm.MultipleChoice))
        val sheet = (generator.generate(1, options) as WorksheetResult.Ready).worksheet

        // The short answer wasn't ticked, so it's gone; of the spares, two gap fills wait so both forms get two.
        assertEquals(
            listOf("Ich fahre mit ___ (der Zug).", "Ich gehe zu ___ (der Strand).", "Ich sitze in ___ Zug.", "Ich esse mit ___ Kind."),
            sheet.exercises.map { it.task }
        )
        // The prompt names the two ticked forms and nothing about the third.
        val prompt = translator.prompts.single()
        assertEquals(6, asked(prompt))
        assertTrue(prompt.substringAfter("in this format:\n").startsWith("[form: gap, choice] || "))
        assertTrue("- A \"gap\" exercise" in prompt && "- A \"choice\" exercise" in prompt)
        assertFalse("\"short\"" in prompt)
    }

    @Test
    fun theThreeOptionsOfEachMultipleChoiceAreShuffledSoTheRightOneIsntAlwaysInTheSameSlot() = runTest {
        val written = listOf(
            Triple("Ich fahre mit ___ Zug.", "dem", listOf("dem", "den", "der")),
            Triple("Ich esse ___ Apfel.", "den", listOf("den", "dem", "der")),
            Triple("Ich gehe in ___ Bahnhof.", "den", listOf("den", "dem", "des")),
            Triple("Er hilft ___ Frau.", "der", listOf("der", "die", "den")),
            Triple("Ich kaufe ___ Brot.", "das", listOf("das", "der", "die")),
            Triple("Wir sitzen an ___ Strand.", "dem", listOf("dem", "den", "der"))
        )
        // A model that puts the right option first every time, as models tend to.
        translator.completion = Completion(written.joinToString("\n") { (task, answer, options) ->
            "choice || Pick the right article. || $task || a) $answer || a) ${options[0]}; b) ${options[1]}; c) ${options[2]}"
        })
        val options = plural.copy(count = 6, brief = "Articles", forms = setOf(ExerciseForm.MultipleChoice))

        val sheet = (generator.generate(1, options) as WorksheetResult.Ready).worksheet

        sheet.exercises.zip(written).forEach { (exercise, model) ->
            // The same three options and the same right one, in an order of the sheet's own; the key's letter follows it.
            assertEquals(model.third.toSet(), exercise.options.toSet())
            assertEquals(model.second, exercise.answer)
            assertEquals("${'a' + exercise.options.indexOf(exercise.answer)}) ${exercise.answer}", keyAnswer(exercise))
        }
        assertTrue(sheet.exercises.map { it.options.indexOf(it.answer) }.distinct().size > 1)
        // The order comes from the generator's random, so the same seed prints the same sheet.
        val again = WorksheetGenerator(translator, settings, flashcards, TEST_CLOCK, TEST_TIME_ZONE, Random(1))
        assertEquals(sheet.exercises, (again.generate(1, options) as WorksheetResult.Ready).worksheet.exercises)
    }

    @Test
    fun theSameTaskWithAnotherInstructionIsAnotherExercise() = runTest {
        val answers = ArrayDeque(
            listOf(
                Completion("short || Write the accusative. || der Mann || den Mann || -"),
                Completion("short || Write the dative. || der Mann || dem Mann || -\nshort || Write the accusative. || Der Mann! || den Mann || -")
            )
        )
        translator.completionFor = { answers.removeFirstOrNull() ?: Completion("Nothing more.") }

        val sheet = (generator.generate(1, plural.copy(count = 2, brief = "Cases")) as WorksheetResult.Ready).worksheet

        // "der Mann" into the accusative and into the dative are two drills; the accusative asked again is a repeat.
        assertEquals(listOf("den Mann", "dem Mann"), sheet.exercises.map { it.answer })
    }

    @Test
    fun aProviderThatFailsAfterAnUnusableReplySaysWhyRatherThanBlamingTheBrief() = runTest {
        val answers = ArrayDeque(listOf(Completion("Sure! Here is some grammar."), Completion.failure("No internet connection.")))
        translator.completionFor = { answers.removeFirstOrNull() ?: Completion("Nothing more.") }

        // The brief may be fine: the last word from the provider was that it couldn't be reached.
        assertEquals(WorksheetResult.Failed("No internet connection."), generator.generate(1, plural))
        assertEquals(2, translator.prompts.size)
    }

    @Test
    fun aRequestThatFailedIsMadeAgainWithTheSameCards() = runTest {
        // A coast too big to show whole: every prompt shows a few of its islands, and the islands take turns.
        flashcards.islands.value = (1..30).map { LanguageIsland(islandId = 100 + it, coastId = 1, name = "Island $it") }
        flashcards.cards.value = (1..30).flatMap { island ->
            (1..20).map { Flashcard(cardId = island * 100 + it, islandId = 100 + island, nativeText = "word $island $it", targetText = "Wort $island $it") }
        }
        var answered = 0
        translator.completionFor = { prompt ->
            answered++
            if (answered == 2) Completion.failure("No internet connection.")
            else Completion((1..asked(prompt)).joinToString("\n") { "short || Write the plural. || Wort $answered $it || Wörter $answered $it" })
        }

        generator.generate(1, plural.copy(count = 30)) as WorksheetResult.Ready

        // The cards a prompt shows are its "Wort = word" lines.
        fun cards(prompt: String) = prompt.lines().filter { " = word " in it }
        assertTrue(translator.prompts.size >= 3)
        assertTrue(cards(translator.prompts[0]) != cards(translator.prompts[1]))
        assertEquals(cards(translator.prompts[1]), cards(translator.prompts[2]))
    }

    @Test
    fun aReplyThatRanOutOfTimeKeepsItsWholeExercisesAndTheNextRequestIsHalved() = runTest {
        translator.streamLines = true
        var round = 0
        translator.completionFor = { prompt ->
            round++
            val size = if (round == 1) 3 else asked(prompt)
            val text = (1..size).joinToString("\n") { "short || Write the plural. || Wort $round $it || Wörter $round $it" }
            if (round == 1) Completion.tooLarge("Gemini took too long to answer.").copy(text = text, isCut = true) else Completion(text)
        }
        val progress = mutableListOf<Int>()

        val sheet = (generator.generate(1, plural.copy(count = 10)) { progress += it } as WorksheetResult.Ready).worksheet

        assertEquals(10, sheet.exercises.size)
        assertEquals(listOf("Wort 1 1", "Wort 1 2", "Wort 1 3"), sheet.exercises.take(3).map { it.task })
        // Twelve asked for, three came before the time ran out; then half of twelve, and the three still wanted.
        assertEquals(listOf(12, 6, 3), translator.prompts.map(::asked))
        assertEquals((1..10).toList(), progress)
    }

    @Test
    fun theNextSheetOfABriefSteersClearOfTheLastOnesOnceItWasPrinted() = runTest {
        translator.completion = shortAnswers("der Bahnhof" to "die Bahnhöfe", "der Zug" to "die Züge", "der Apfel" to "die Äpfel")
        val first = (generator.generate(1, plural) as WorksheetResult.Ready).worksheet

        // Nothing is remembered of a sheet until it is printed: one that never came out shouldn't push the next away.
        assertTrue(settings.storedCustomTasks.value.isEmpty())
        assertTrue(settings.storedWorksheetBriefs.value.isEmpty())
        generator.recordPrinted(1, first)
        assertEquals(listOf("Plural from the singular"), settings.worksheetBriefs(1).first())
        assertTrue(settings.storedWorksheetHistory.value.isEmpty())

        translator.prompts.clear()
        translator.completion = shortAnswers("der Bahnhof" to "die Bahnhöfe", "das Brot" to "die Brote", "der Kaffee" to "die Kaffees", "der Strand" to "die Strände")
        val second = (generator.generate(1, plural.copy(brief = "plural from the singular ")) as WorksheetResult.Ready).worksheet

        assertTrue("- Do not repeat any of these, which are already in the exercise: der Bahnhof | der Zug | der Apfel" in translator.prompts.single())
        // A task the last sheet had waits behind the new ones.
        assertEquals(listOf("das Brot", "der Kaffee", "der Strand"), second.exercises.map { it.task })

        // Another brief starts afresh.
        translator.prompts.clear()
        generator.generate(1, plural.copy(brief = "Dative after prepositions"))
        assertFalse("Do not repeat any of these" in translator.prompts.single())
    }

    @Test
    fun aShortSheetCountsTheLinesTheChecksLeftOutApartFromTheOnesNeverWritten() = runTest {
        val answers = ArrayDeque(
            listOf(
                Completion(
                    """
                    short || Write the plural. || der Zug || die Züge
                    short || Write the plural. || das Auto (die Autos) || die Autos
                    short || Write the plural. || die Hunde || die Hunde
                    short || Write the plural. || der Apfel || die Äpfel
                    """.trimIndent()
                )
            )
        )
        translator.completionFor = { answers.removeFirstOrNull() ?: Completion("Nothing more.") }

        val sheet = (generator.generate(1, plural) as WorksheetResult.Ready).worksheet

        assertEquals(2, sheet.exerciseCount)
        assertEquals(4, sheet.linesWritten)
        assertEquals(
            "Made 2 of 3: some of the exercises Gemini wrote didn't pass the checks.",
            shortSheetNote(sheet.exerciseCount, 3, sheet.linesWritten, sheet.providerLabel, sheet.isCustom)
        )
    }

    @Test
    fun aWaitForABusyProviderIsCountedDownToTheScreen() = runTest {
        var busy = true
        translator.completionFor = {
            if (busy) {
                busy = false
                Completion.busy("Gemini is busy.", retryAfterSeconds = 3)
            } else {
                shortAnswers("der Zug" to "die Züge", "der Apfel" to "die Äpfel", "das Brot" to "die Brote")
            }
        }
        val waits = mutableListOf<Int>()

        generator.generate(1, plural, onWaiting = { waits += it }) as WorksheetResult.Ready

        assertEquals(listOf(3, 2, 1, 0), waits)
    }
}
