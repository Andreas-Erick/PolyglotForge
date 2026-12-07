package com.andreaserick.languagecoast.data

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CustomSheetTest {

    private val cards = listOf(
        WorksheetCard("Animals", "der Hund", "the dog"),
        WorksheetCard("Animals", "die Katze", "the cat"),
        WorksheetCard("Food", "Ich kaufe einen Apfel.", "I am buying an apple.")
    )

    private fun prompt(
        brief: String = "Plural from the singular",
        targetLanguage: String = "German",
        region: String? = null,
        level: Level? = null,
        wording: Wording = Wording.Unspecified,
        wordHelp: Boolean = true,
        avoid: List<String> = emptyList()
    ) = buildCustomSheetPrompt(
        brief = brief, forms = listOf(ExerciseForm.ShortAnswer), cards = cards, targetLanguage = targetLanguage,
        nativeLanguage = "English", count = 4, difficulty = WorksheetDifficulty.Medium, region = region, avoid = avoid,
        level = level, wording = wording, wordHelp = wordHelp
    )

    @Test
    fun theCustomPromptCarriesTheBriefTheCardsAndWhichLanguageGoesWhere() {
        val prompt = prompt(region = "Austria", level = Level.A2, wording = Wording.Feminine, avoid = listOf("die Maus"))
        assertTrue("\"Plural from the singular\"" in prompt)
        assertTrue("der Hund = the dog\ndie Katze = the cat\nIch kaufe einen Apfel. = I am buying an apple." in prompt)
        assertTrue("Write 4 exercises" in prompt)
        // Instructions in the learner's language, everything they work on in the coast's.
        assertTrue("The instruction is in English" in prompt)
        assertTrue("The task, its hints and the answer are in German" in prompt)
        assertTrue("from Austria" in prompt)
        assertTrue("level A2" in prompt)
        assertTrue(speakerRule(Wording.Feminine, "German") in prompt)
        assertTrue("die Maus" in prompt.substringAfter("Do not repeat"))
        // Words to drill come from the cards first.
        assertTrue("take it from the flashcards first" in prompt)
    }

    @Test
    fun correctnessAndASingleRightAnswerComeBeforeTheLearnersWords() {
        val prompt = prompt()
        val rules = prompt.substringAfter("What matters, most important first:\n").lines()
        assertTrue(rules[0].startsWith("1. ") && "correct" in rules[0])
        assertTrue(rules[1].startsWith("2. ") && "single right answer" in rules[1] && "never visible in the task" in rules[1])
        assertTrue(rules[3].startsWith("4. ") && "flashcards" in rules[3])
    }

    @Test
    fun norwegianIsWrittenInBokmalUnlessTheCoastsRegionSaysNynorsk() {
        assertTrue("native Norwegian Bokmål speaker" in prompt(targetLanguage = "Norwegian"))
        assertTrue("are in Norwegian Bokmål" in prompt(targetLanguage = "Norwegian", region = "Oslo"))
        val nynorsk = prompt(targetLanguage = "Norwegian", region = "Vestland, nynorsk")
        assertTrue("native Norwegian Nynorsk speaker" in nynorsk)
        assertFalse("Bokmål" in nynorsk)
        assertFalse("Bokmål" in prompt(targetLanguage = "Swedish"))
    }

    @Test
    fun aShortAnswerSheetAsksForOneLinePerExerciseWithWordHelpOnlyWhereItIsPrinted() {
        val format = prompt().substringAfter("in this format:\n")
        assertEquals("short || [instruction in English] || [task in German] || [answer in German] || " +
            "[the German words of the task that are not on the flashcards, each with its English meaning, as \"word = meaning; word = meaning\", or - if there are none]", format)
        assertEquals("short || [instruction in English] || [task in German] || [answer in German]", prompt(wordHelp = false).substringAfter("in this format:\n"))
    }

    @Test
    fun aSheetThatMayHaveMultipleChoiceSaysWhatAGoodOneIsAndAsksForItsThreeOptions() {
        val prompt = buildCustomSheetPrompt(
            brief = "Dative articles", forms = customSheetForms(emptySet()), cards = cards, targetLanguage = "German",
            nativeLanguage = "English", count = 4, difficulty = WorksheetDifficulty.Medium
        )
        // Left to the model, a sheet may have multiple choice among its forms.
        assertTrue("\"choice\"" in prompt.substringAfter("Each exercise is one of these forms:").substringBefore("\n"))
        val rule = prompt.lines().single { it.startsWith("- A \"choice\" exercise") }
        assertTrue("three options" in rule && "exactly one of them is right" in rule && "not in the task" in rule, rule)
        assertTrue("|| [the three options, as \"a) option; b) option; c) option\", or - if it is not multiple choice]" in prompt.substringAfter("in this format:\n"))

        // A sheet of short answers only isn't told about options at all.
        assertFalse("option" in prompt(), "A short-answer sheet mentions options")
    }

    @Test
    fun aBriefIsQuotedOnOneLine() {
        val prompt = prompt(brief = "  Nominative →\ndative  ")
        assertTrue("\"Nominative → dative\"" in prompt)
    }

    private fun customSheet(exercises: List<Exercise>, brief: String = "Plural from the singular") = Worksheet(
        coastName = "German Coast",
        targetLanguage = "German",
        nativeLanguage = "English",
        options = WorksheetOptions(kind = SheetKind.Custom, brief = brief),
        sentences = emptyList(),
        date = LocalDate(2026, 11, 5),
        providerLabel = "Gemini",
        cardCount = 6,
        islandCount = 2,
        exercises = exercises
    )

    private fun short(task: String, answer: String, instruction: String? = "Write the plural.") =
        Exercise(ExerciseForm.ShortAnswer, instruction, task, answer)

    @Test
    fun aSheetIsATranslationSheetUnlessTheLearnerPicksCustom() {
        val options = WorksheetOptions()
        assertEquals(SheetKind.Translation, options.kind)
        assertEquals("", options.brief)
        assertEquals(emptySet(), options.forms)
    }

    @Test
    fun aCustomSheetsFileSaysItIsACustomSheet() {
        val sheet = customSheet(listOf(short("der Hund", "die Hunde")))
        assertEquals("german-coast-custom-practice-2026-11-05.pdf", sheet.fileName)
        assertEquals(1, sheet.exerciseCount)
        // Exercises come without cards, so the first page names no islands.
        assertNull(sheet.focusLine)
    }

    @Test
    fun aShortAnswerLineIsReadAsItsInstructionTaskAnswerAndWordHelp() {
        val read = parseCustomSheetResponse(
            "short || Write the plural. || der Hund || die Hunde || -\n" +
                "short || Write the plural. || die Maus || die Mäuse || Maus = mouse\n" +
                "short || - || das Haus || die Häuser"
        )
        assertEquals(
            listOf(
                short("der Hund", "die Hunde"),
                short("die Maus", "die Mäuse").copy(wordHelp = listOf(WordHelp("Maus", "mouse"))),
                short("das Haus", "die Häuser", instruction = null)
            ),
            read
        )
    }

    @Test
    fun aShortAnswerOrGapFillWhoseAnswerIsALetteredOptionListIsDropped() {
        // Seen on the emulator with a small model: a multiple choice written as a short answer, its options
        // where the answer goes. There is no one answer to print in the key, so the line is dropped.
        val read = parseCustomSheetResponse(
            """
            short || Answer the question. || Wo wohnst du? || a) In Berlin. b) In Berlin. c) In Berlin.
            gap || Fill in the article. || Ich sehe ___ Hund. || a) den; b) dem; c) der
            short || Answer the question. || Wo wohnt sie? || (a) In Wien (b) In Graz
            short || Write the plural. || das Haus || die Häuser
            gap || Fill in the article. || Ich fahre mit ___ Zug. || dem
            """.trimIndent()
        )
        assertEquals(listOf("die Häuser", "dem"), read.map { it.answer })
    }

    private fun choice(task: String, answer: String, vararg options: String) =
        Exercise(ExerciseForm.MultipleChoice, "Pick the right article.", task, answer, options = options.toList())

    @Test
    fun aMultipleChoiceLineIsReadAsItsThreeOptionsWithTheAnswerSpelledOutAndNoWordHelp() {
        val read = parseCustomSheetResponse(
            """
            choice || Pick the right article. || Ich fahre mit ___ Zug. || dem || a) den; b) dem; c) der
            choice || Pick the right article. || Ich gebe ___ Frau das Buch. || b) der || a) die; b) der; c) den || Buch = book
            multiple choice || Pick the right article. || Wir helfen ___ Kind. || c || a) das b) den c) dem
            choice || Pick the right article. || Er wohnt bei ___ Eltern. || seinen || a) seine || b) seinen || c) seiner
            choice || Pick the right article. || Sie kommt aus ___ Schweiz. || der || die / der / den
            """.trimIndent()
        )
        assertEquals(
            listOf(
                choice("Ich fahre mit ___ Zug.", "dem", "den", "dem", "der"),
                choice("Ich gebe ___ Frau das Buch.", "der", "die", "der", "den"),
                choice("Wir helfen ___ Kind.", "dem", "das", "den", "dem"),
                choice("Er wohnt bei ___ Eltern.", "seinen", "seine", "seinen", "seiner"),
                choice("Sie kommt aus ___ Schweiz.", "der", "die", "der", "den")
            ),
            read
        )
    }

    @Test
    fun anAnswerThatIsAlsoAnOptionIsThatOptionEvenWhenItLooksLikeALetter() {
        // Italian "a" is a word: when the options have it, the answer means that option, not the first one.
        val read = parseCustomSheetResponse("choice || Pick the preposition. || Vado ___ Roma. || a || a) in; b) a; c) da").single()
        assertEquals("a", read.answer)
        assertEquals(listOf("in", "a", "da"), read.options)
    }

    @Test
    fun aMultipleChoiceExerciseWithoutThreeDifferentOptionsOrWithoutItsAnswerAmongThemIsDropped() {
        val read = parseCustomSheetResponse(
            """
            choice || Pick. || Ich fahre mit ___ Zug. || dem || a) den; b) dem
            choice || Pick. || Ich fahre mit ___ Bus. || dem || a) den; b) dem; c) der; d) des
            choice || Pick. || Ich fahre mit ___ Auto. || dem || a) dem; b) Dem; c) der
            choice || Pick. || Ich gehe in ___ Park. || den || a) dem; b) der; c) des
            choice || Pick. || Ich gehe in ___ Stadt. || d || a) dem; b) der; c) die
            choice || Pick. || Ich gehe in ___ Kino. || das || -
            choice || Pick. || Ich gehe in ___ Garten. || den
            choice || Pick. || Ich sitze in ___ Garten. || dem || a) dem; b) den; c) der
            """.trimIndent()
        )
        assertEquals(listOf("Ich sitze in ___ Garten."), read.map { it.task })
    }

    @Test
    fun aReplyIsReadWhateverItsNumberingBulletsAndMarkdown() {
        val reply = """
            Here are your exercises:
            ```
            1. short || Write the plural. || der Hund || die Hunde
            2 || short || Write the plural. || die Katze || die Katzen
            - **short** || Write the plural. || [der Apfel] || [die Äpfel]
            [4] Short answer || "Write the plural." || das Kind || die Kinder
            5.
            short || Write the plural. || der Baum || die Bäume
            short || Write the plural. || das Buch
            || die Bücher
            ```
        """.trimIndent()
        assertEquals(
            listOf("der Hund" to "die Hunde", "die Katze" to "die Katzen", "der Apfel" to "die Äpfel", "das Kind" to "die Kinder", "der Baum" to "die Bäume", "das Buch" to "die Bücher"),
            parseCustomSheetResponse(reply).map { it.task to it.answer }
        )
        assertTrue(parseCustomSheetResponse(reply).all { it.form == ExerciseForm.ShortAnswer && it.instruction == "Write the plural." })
    }

    @Test
    fun exercisesThatGiveTheirAnswerAwayOrAreEmptyRepeatedOrTheFormatLineAreDropped() {
        val read = parseCustomSheetResponse(
            """
            short || [instruction in English] || [task in German] || [answer in German] || [the German words of the task]
            short || Write the plural. || der Hund || die Hunde
            short || Write the plural. || Der Hund! || die Hunde
            short || Put it in the dative. || mit (die Kinder) || den Kindern
            short || Write the plural. || das Auto (die Autos) || die Autos
            short || Write the plural. || die Katze ||
            short || Write the plural. ||  || die Katzen
            the plural || der Tisch || die Tische
            """.trimIndent()
        )
        assertEquals(listOf("der Hund", "mit (die Kinder)"), read.map { it.task })
    }

    @Test
    fun wordHelpThatNamesTheAnswerIsDroppedAndAtMostThreeAreKept() {
        val read = parseCustomSheetResponse(
            "short || Write the plural. || der große Hund || die großen Hunde || Hunde = dogs; groß = big; a = 1; b = 2; c = 3"
        ).single()
        assertEquals(listOf(WordHelp("groß", "big"), WordHelp("a", "1"), WordHelp("b", "2")), read.wordHelp)
    }

    private fun gap(task: String, answer: String, instruction: String? = "Put it in the dative.") =
        Exercise(ExerciseForm.GapFill, instruction, task, answer)

    @Test
    fun aGapFillLineIsReadWithItsGapWrittenTheSameWayWhateverTheModelTyped() {
        val read = parseCustomSheetResponse(
            "gap || Put it in the dative. || Ich gebe ___ (der Mann) das Buch. || dem Mann || Buch = book\n" +
                "Gap fill || Put it in the dative. || Wir helfen _______ (die Frau). || der Frau\n" +
                "gap-fill || Put it in the dative. || Sie dankt __ (das Kind). || dem Kind || -"
        )
        assertEquals(
            listOf(
                gap("Ich gebe ___ (der Mann) das Buch.", "dem Mann").copy(wordHelp = listOf(WordHelp("Buch", "book"))),
                gap("Wir helfen ___ (die Frau).", "der Frau"),
                gap("Sie dankt ___ (das Kind).", "dem Kind")
            ),
            read
        )
    }

    @Test
    fun aGapFillWithNoGapOrMoreThanOneIsDropped() {
        val read = parseCustomSheetResponse(
            """
            gap || Put it in the dative. || Ich gebe dem Mann das Buch. || dem Mann
            gap || Put it in the dative. || Ich gebe ___ (der Mann) ___ (das Buch). || dem Mann, das Buch
            gap || Put it in the dative. || Ich helfe ___ (der Mann). || dem Mann
            """.trimIndent()
        )
        assertEquals(listOf("Ich helfe ___ (der Mann)."), read.map { it.task })
    }

    @Test
    fun aGapFillMayShowItsAnswerOnlyInTheBaseFormHint() {
        val read = parseCustomSheetResponse(
            """
            gap || Fill the gap. || Ich sehe ___ (die Katze). || die Katze
            gap || Fill the gap. || Die Katze schläft, ich sehe ___ (die Katze). || die Katze
            gap || Fill the gap. || Ich gebe dem Mann ___ (der Mann). || dem Mann
            short || Write the plural. || das Auto (die Autos) || die Autos
            """.trimIndent()
        )
        // A feminine noun keeps its article in the accusative: the hint gives the answer away, and that is the drill.
        assertEquals(listOf("Ich sehe ___ (die Katze)."), read.map { it.task })
    }

    @Test
    fun aGapFillsWordHelpNeverNamesTheAnswerAndKeepsThreeWordsAtMost() {
        val read = parseCustomSheetResponse(
            "gap || Put it in the dative. || Ich gebe ___ (der alte Mann) heute das rote Buch. || dem alten Mann || " +
                "Mann = man; alten = old; heute = today; rote = red; Buch = book"
        ).single()
        assertEquals(listOf(WordHelp("heute", "today"), WordHelp("rote", "red"), WordHelp("Buch", "book")), read.wordHelp)
    }

    @Test
    fun aShortAnswerThatIsAlsoAnotherWordOfTheSentenceGivesNothingAway() {
        val read = parseCustomSheetResponse(
            """
            gap || Fill in the article. || Mit dem Auto fahre ich zu ___ (der) Bahnhof. || dem
            choice || Pick the right article. || Mit dem Bus fahre ich zu ___ Bahnhof. || dem || a) den; b) dem; c) der
            choice || Pick the right form. || Ich sehe ___ (die Katze). || die Katze || a) die Katze; b) der Katze; c) den Katze
            gap || Fill the gap. || Die Katze schläft, ich sehe ___ (die Katze). || die Katze
            """.trimIndent()
        )
        // "dem" is a word of the sentence too; a phrase that is there word for word still gives the answer away.
        assertEquals(listOf("dem", "dem", "die Katze"), read.map { it.answer })
    }

    @Test
    fun anInstructionThatStartsLikeAPlaceholderIsStillAnInstruction() {
        val read = parseCustomSheetResponse(
            """
            gap || Answer in the past tense. || Gestern ___ (gehen) ich ins Kino. || ging
            short || Answer in German. || Wie heißt du? || Ich heiße Anna.
            short || answer in German || Wie alt bist du? || Ich bin zehn.
            short || Write the plural. || Task in German || die Hunde
            short || [instruction in English] || der Hund || die Hunde
            """.trimIndent()
        )
        // Only the prompt's own placeholders sent back are dropped, not instructions that happen to start the same way.
        assertEquals(listOf("Answer in the past tense.", "Answer in German."), read.map { it.instruction })
    }

    @Test
    fun theSameTaskWithAnotherInstructionIsKept() {
        val read = parseCustomSheetResponse(
            "short || Write the accusative. || der Mann || den Mann\n" +
                "short || Write the dative. || der Mann || dem Mann\n" +
                "short || Write the dative. || Der Mann! || dem Mann"
        )
        assertEquals(listOf("den Mann", "dem Mann"), read.map { it.answer })
    }

    @Test
    fun aMultipleChoiceAnswerIsReadPastItsFullStopOrNoteAndOptionsMayBeSetApartWithCommas() {
        val read = parseCustomSheetResponse(
            """
            choice || Pick. || Ich fahre mit ___ Zug. || dem. || a) den; b) dem; c) der
            choice || Pick. || Ich gebe ___ Frau das Buch. || b) der (dative) || a) die; b) der; c) den
            choice || Pick. || Wir helfen ___ Kind. || dem || den, dem, das
            choice || Pick. || Sie kommt aus ___ Schweiz. || c. || die; das; der
            """.trimIndent()
        )
        assertEquals(listOf("dem", "der", "dem", "der"), read.map { it.answer })
        assertEquals(listOf("den", "dem", "das"), read[2].options)
    }


    @Test
    fun aGapFillPrintsItsGapWideEnoughToWriteTheAnswerInAndTheKeyFillsItIn() {
        val short = gap("Ich ___ (sein) müde.", "bin")
        val long = gap("Ich gebe ___ (der alte Mann) das Buch.", "dem alten Mann")
        // The gap is a writing line: wide enough for a short word, wider for a longer answer.
        assertEquals("Ich ________ (sein) müde.", printedGapFill(short.task, short.answer))
        assertEquals("Ich gebe ______________________ (der alte Mann) das Buch.", printedGapFill(long.task, long.answer))
        // The answer key shows the whole sentence with the answer in the gap and no hint.
        assertEquals("Ich bin müde.", filledGapFill(short.task, short.answer))
        assertEquals("Ich gebe dem alten Mann das Buch.", filledGapFill(long.task, long.answer))
        assertEquals("Wir helfen der Frau.", filledGapFill("Wir helfen ___ (die Frau).", "der Frau"))
    }

    @Test
    fun aSeparableVerbIsOneGapFillWithTwoGapsAndTheKeyFillsBoth() {
        val read = parseCustomSheetResponse(
            """
            gap || Put the verb in. || Ich ___ um 7 Uhr ___ (aufstehen). || stehe … auf
            gap || Put the verb in. || Er ___ seine Mutter ___ (anrufen). || ruft an
            gap || Put the verb in. || Wir ___ den Tisch ___ (abräumen). || räumen / ab
            gap || Put the verb in. || Sie ___ das Fenster ___ (aufmachen). || macht es auf
            """.trimIndent()
        )
        // Two gaps with one base form are one verb in two places, and the answer gives its two parts.
        // Two gaps with a hint each are two exercises in one ([aGapFillWithNoGapOrMoreThanOneIsDropped]).
        assertEquals(listOf("stehe … auf", "ruft … an", "räumen … ab"), read.map { it.answer })
        val verb = read.first()
        assertEquals("Ich ________ um 7 Uhr ________ (aufstehen).", printedGapFill(verb.task, verb.answer))
        assertEquals("Ich stehe um 7 Uhr auf.", filledGapFill(verb.task, verb.answer))
    }

    @Test
    fun theKeyLeavesTheSpacingOfTheSentenceAsTheModelWroteIt() {
        // French sets a space before "?" and "!": only a space left between the filled gap and a full stop or comma goes.
        assertEquals("Tu vas à Paris ?", filledGapFill("Tu vas ___ (à) Paris ?", "à"))
        assertEquals("Tu viens ?", filledGapFill("Tu ___ (venir) ?", "viens"))
        assertEquals("Er wohnt in Berlin.", filledGapFill("Er wohnt in ___ (Berlin) .", "Berlin"))
    }

    @Test
    fun aGapFillPromptSaysWhatAGapLooksLike() {
        val prompt = buildCustomSheetPrompt(
            brief = "Nominative → dative", forms = listOf(ExerciseForm.GapFill, ExerciseForm.ShortAnswer), cards = cards,
            targetLanguage = "German", nativeLanguage = "English", count = 4, difficulty = WorksheetDifficulty.Medium
        )
        val rule = prompt.lines().single { it.startsWith("- A \"gap\" exercise") }
        assertTrue("exactly one gap, written as ___" in rule)
        assertTrue("base form" in rule && "round brackets right after the gap" in rule)
        assertTrue("Its answer is exactly what goes in the gap" in rule)
        assertTrue(prompt.endsWith("\n[form: gap, short] || [instruction in English] || [task in German] || [answer in German] || " +
            "[the German words of the task that are not on the flashcards, each with its English meaning, as \"word = meaning; word = meaning\", or - if there are none]"))
        // With nothing ticked, a sheet mixes every form there is.
        assertEquals(listOf(ExerciseForm.GapFill, ExerciseForm.ShortAnswer), customSheetForms(emptySet()).filter { it != ExerciseForm.MultipleChoice })
    }

    @Test
    fun thePickKeepsTheSheetsFormsInTheModelsOrderAndLetsNearRepeatsWait() {
        val candidates = listOf(
            short("Ich sehe den großen Hund im Park.", "a"),
            Exercise(ExerciseForm.GapFill, null, "Ich ___ müde.", "bin"),
            short("Ich sehe den großen Hund im Garten.", "b"),
            short("die Katze", "die Katzen"),
            short("das Kind", "die Kinder")
        )
        // A gap fill on a short-answer sheet is left out; the near-repeat only comes in when the sheet needs it.
        assertEquals(listOf(candidates[0], candidates[3], candidates[4]), pickExercises(candidates, listOf(ExerciseForm.ShortAnswer), count = 3))
        assertEquals(listOf(candidates[0], candidates[2], candidates[3], candidates[4]), pickExercises(candidates, listOf(ExerciseForm.ShortAnswer), count = 10))
    }

    @Test
    fun thePickSharesASheetFairlyBetweenItsForms() {
        val gaps = (1..4).map { Exercise(ExerciseForm.GapFill, null, "Satz $it ___.", "x$it") }
        val shorts = (1..4).map { short("Wort $it", "y$it") }
        val picked = pickExercises(gaps + shorts, listOf(ExerciseForm.GapFill, ExerciseForm.ShortAnswer), count = 4)
        assertEquals(listOf(gaps[0], gaps[1], shorts[0], shorts[1]), picked)
    }

    @Test
    fun formTicksStartMixedNarrowToWhatIsTickedAndNeverLeaveNone() {
        val gap = ExerciseForm.GapFill
        val choice = ExerciseForm.MultipleChoice
        val short = ExerciseForm.ShortAnswer
        // Nothing stored is "Mixed: let the AI choose", with every form allowed.
        assertTrue(isMixed(emptySet()))
        assertEquals(setOf(gap, choice, short), tickedForms(emptySet()))
        // Unticking a form of a mixed sheet keeps the other two.
        assertEquals(setOf(gap, short), tickForm(emptySet(), choice))
        assertFalse(isMixed(setOf(gap, short)))
        // The last ticked form can't be unticked: a sheet needs a form.
        assertEquals(setOf(short), tickForm(setOf(short), short))
        // Ticking the third form again is mixed, stored as nothing, the default.
        assertEquals(emptySet(), tickForm(setOf(gap, short), choice))
        assertTrue(isMixed(setOf(gap, choice, short)))
    }

    @Test
    fun theLineUnderTheFormChipsSaysWhatTheSheetWillHave() {
        val gap = ExerciseForm.GapFill
        val choice = ExerciseForm.MultipleChoice
        val short = ExerciseForm.ShortAnswer
        // All three on, stored as nothing or as all of them, is the default mix.
        assertEquals("The AI mixes all three.", formsLine(emptySet()))
        assertEquals("The AI mixes all three.", formsLine(setOf(gap, choice, short)))
        // One on says "only"; two on name both, in the order the chips show them.
        assertEquals("Only gap fills.", formsLine(setOf(gap)))
        assertEquals("Only multiple choice.", formsLine(setOf(choice)))
        assertEquals("Only short answers.", formsLine(setOf(short)))
        assertEquals("Gap fills and multiple choice.", formsLine(setOf(choice, gap)))
        assertEquals("Gap fills and short answers.", formsLine(setOf(short, gap)))
        assertEquals("Multiple choice and short answers.", formsLine(setOf(choice, short)))
    }

    @Test
    fun theSheetPrintsExercisesGroupedByFormNumberedThroughWithAnInstructionWhereItChanges() {
        val plural1 = short("der Hund", "die Hunde")
        val dative = short("mit (der Mann)", "mit dem Mann", instruction = "Put it in the dative.")
        val plural2 = short("die Katze", "die Katzen")
        val gap = Exercise(ExerciseForm.GapFill, "Fill the gap.", "Ich ___ müde. (sein)", "bin")
        val rows = customSheetLayout(listOf(plural1, plural2, dative, gap, short("das Kind", "die Kinder", instruction = "Put it in the dative.")))
        assertEquals(listOf(1, 2, 3, 4, 5), rows.map { it.number })
        assertEquals(listOf(gap, plural1, plural2, dative), rows.take(4).map { it.exercise })
        assertEquals(listOf("Fill the gap.", "Write the plural.", null, "Put it in the dative.", null), rows.map { it.instruction })
    }

    @Test
    fun multipleChoiceOptionsAreLetteredOnOneLineAndTheKeyGivesTheLetterAndTheWord() {
        val exercise = choice("Ich fahre mit ___ Zug.", "dem", "den", "dem", "der")
        // A no-break space ties each letter to its option, so a wrapped line never leaves "b)" alone at its end.
        assertEquals("a) den     b) dem     c) der", choiceLine(exercise.options))
        assertEquals("b) dem", keyAnswer(exercise))
        // Every other form's key is its answer as it is.
        assertEquals("die Hunde", keyAnswer(short("der Hund", "die Hunde")))
    }

    @Test
    fun aShortOptionIsKeptOnOneLineAndALongOneMayStillWrap() {
        val short = choice("Ich ___ gestern gekommen.", "bin", "bin gestern", "habe gestern", "war")
        assertEquals("a) bin gestern     b) habe gestern     c) war", choiceLine(short.options))
        // An option of 25 characters or more can't be held on one line on a narrow column, so it keeps its spaces.
        val long = "weil er gestern nicht gekommen ist"
        assertEquals("a) $long", choiceLine(listOf(long)))
    }

    @Test
    fun aMultipleChoiceGapIsPrintedAsLongAsAGapFillsShortestWhateverTheAnswer() {
        // As long as the shortest gap fill's gap, and never sized by the answer, which would give it away.
        assertEquals("Ich fahre mit ________ Zug.", printedChoiceTask("Ich fahre mit ___ Zug."))
        assertEquals("Wo ________ du?", printedChoiceTask("Wo ___ du?"))
        // A question without a gap is printed as it is.
        assertEquals("Welcher Artikel passt zu Zug?", printedChoiceTask("Welcher Artikel passt zu Zug?"))
    }

    @Test
    fun anExerciseThatOpensAPageRepeatsTheInstructionOfItsRun() {
        val rows = customSheetLayout(listOf(short("der Hund", "die Hunde"), short("die Katze", "die Katzen")))
        // The second plural shares the first one's instruction, so it has none of its own...
        assertNull(rows[1].instruction)
        // ...until it is the first exercise on a new page, where the learner can't see the one above.
        assertEquals("Write the plural.", rows[1].openingAPage().instruction)
        // One that prints its instruction anyway, or has none at all, is left as it is.
        assertEquals(rows[0], rows[0].openingAPage())
        val bare = CustomSheetRow(3, Exercise(ExerciseForm.ShortAnswer, null, "das Kind", "die Kinder"), null)
        assertEquals(bare, bare.openingAPage())
    }

    @Test
    fun anAnswerBoxIsAsTallAsTheKeyAnswerIsLong() {
        assertEquals(1, answerBoxLines("die Hunde"))
        assertEquals(1, answerBoxLines("a".repeat(25)))
        assertEquals(2, answerBoxLines("Ich habe gestern den Hund gesehen."))
        // A conjugation table on lines of its own gets a line for each.
        assertEquals(3, answerBoxLines("ich bin\ndu bist\ner ist"))
        assertEquals(ANSWER_BOX_MAX_LINES, answerBoxLines("lang ".repeat(200)))
    }

    @Test
    fun aGapFillWhoseAnswerIsTheWholeSentenceIsMendedToWhatGoesInTheGap() {
        // Seen from models of every size: the answer field holds the sentence with the gap filled in.
        val read = parseCustomSheetResponse(
            """
            gap || Fill the gap. || Jeg har to ___ (bil). || Jeg har to biler.
            gap || Skriv riktig form. || Hun ___ (bo) i Bergen. || Hun bor i Bergen
            gap || Put it in the dative. || Ich gebe ___ (der Mann) das Buch. || Ich gebe dem Mann das Buch.
            gap || Fill the gap. || ___ (være) du sulten? || Er du sulten?
            gap || Fill the gap. || Vi har tre ___ (barn). || barn
            """.trimIndent(),
            language = "Norwegian"
        )
        assertEquals(listOf("biler", "bor", "dem Mann", "Er", "barn"), read.map { it.answer })
        assertEquals("Jeg har to biler.", filledGapFill(read[0].task, read[0].answer))
    }

    @Test
    fun aGapFillOrMultipleChoiceThatRepeatsTheSentenceAroundTheGapIsDropped() {
        val read = parseCustomSheetResponse(
            """
            gap || Fill the gap. || Jeg har to ___ (bil) hjemme. || Jeg har to biler (bil) hjemme.
            gap || Fill the gap. || Jeg har to ___ (bil). || har to biler
            choice || Pick the right form. || Jeg har to ___. || Jeg har to biler. || a) Jeg har to bil.; b) Jeg har to biler.; c) Jeg har to bilene.
            gap || Fill the gap. || Jeg har to ___ (bil). || to biler
            choice || Pick the right form. || Jeg har to ___. || biler || a) bil; b) biler; c) bilene
            """.trimIndent()
        )
        // One word of the sentence beside the answer can't be told from a phrase the gap takes; two are the sentence again.
        assertEquals(listOf("to biler", "biler"), read.map { it.answer })
    }

    @Test
    fun aNounThatDoesNotChangeInThePluralIsAFairShortAnswer() {
        val read = parseCustomSheetResponse(
            """
            short || Skriv flertall. || et hus || hus
            short || Skriv flertall. || barn || barn
            short || Skriv i flertall. || ett år || år
            short || Write the plural. || sheep || sheep
            short || Write the plural. || a sheep || sheep
            short || Write the plural. || der Lehrer || die Lehrer
            """.trimIndent(),
            language = "Norwegian"
        )
        assertEquals(listOf("hus", "barn", "år", "sheep", "sheep", "die Lehrer"), read.map { it.answer })
    }

    @Test
    fun aShortAnswerThatOnlyGivesTheTaskBackOrShowsItIsStillDropped() {
        val read = parseCustomSheetResponse(
            """
            short || Write the plural. || die Hunde || die Hunde
            short || Write the plural. || the sheep || the sheep
            short || Write the plural. || das Auto (die Autos) || die Autos
            short || Skriv flertall. || bilen og bilene || bilene
            short || Rewrite in the past. || Jeg spiser et eple nå. || Jeg spiser
            short || Write the plural. || der Hund || die Hunde
            """.trimIndent()
        )
        assertEquals(listOf("der Hund"), read.map { it.task })
    }

    @Test
    fun multipleChoiceOptionsLoseTheCommasTheyWereSetApartWith() {
        val read = parseCustomSheetResponse(
            """
            choice || Velg riktig pronomen. || Jeg ser ___ i parken. || ham || a) han, b) ham, c) hans
            choice || Velg riktig pronomen. || Hun hjelper ___ med leksene. || b || a) jeg; b) meg; c) min;
            choice || Velg riktig pronomen. || Vi besøker ___ i morgen. || dem || a) de, || b) dem, || c) deres
            choice || Välj rätt form. || Jag har två ___. || bilar ||
            a) bil,
            b) bilar,
            c) bilarna
            choice || Välj rätt form. || Hon köper tre ___. || b
            a) äpple, b) äpplen, c) äpplena
            """.trimIndent()
        )
        assertEquals(
            listOf(
                listOf("han", "ham", "hans"),
                listOf("jeg", "meg", "min"),
                listOf("de", "dem", "deres"),
                listOf("bil", "bilar", "bilarna"),
                listOf("äpple", "äpplen", "äpplena")
            ),
            read.map { it.options }
        )
        assertEquals(listOf("ham", "meg", "dem", "bilar", "äpplen"), read.map { it.answer })
    }

    @Test
    fun aCaseDrillThatLeavesTheWordAsItWasIsDroppedOnlyInALanguageWithoutCases() {
        val reply = """
            gap || Sett ordet i akkusativ. || Jeg ser ___ (bilen) i garasjen. || bilen
            gap || Fill the gap. || Jeg ser ___ (huset) i dag. || huset
            gap || Sett pronomenet i akkusativ. || Jeg ser ___ (han) i dag. || ham
            short || Sett ordet i akkusativ. || bilen || bilen
        """.trimIndent()
        // Norwegian nouns take no accusative: "bilen" stays "bilen", and that practises nothing. The object
        // pronoun is the nearest real thing.
        assertEquals(listOf("ham"), parseCustomSheetResponse(reply, language = "Norwegian", brief = "Noun accusative").map { it.answer })
        // Asked for no case, a plural that doesn't change is still a plural drill.
        assertEquals(
            listOf("barn"),
            parseCustomSheetResponse("gap || Skriv flertall. || Vi har tre ___ (barn). || barn", language = "Norwegian", brief = "Plural").map { it.answer }
        )
        // German has cases: "die Katze" in the accusative is "die Katze", and that is the drill.
        val german = parseCustomSheetResponse("gap || Put it in the accusative. || Ich sehe ___ (die Katze). || die Katze", language = "German", brief = "Accusative")
        assertEquals(listOf("die Katze"), german.map { it.answer })
    }

    @Test
    fun aPromptSaysToPractiseTheNearestRealThingWhenTheLanguageHasNoneOfWhatWasAskedFor() {
        val norwegian = prompt(brief = "Noun accusative", targetLanguage = "Norwegian")
        assertTrue(
            "- If Norwegian Bokmål does not have what the learner asked for (such as a case its nouns don't take), practise the nearest thing " +
                "Norwegian Bokmål really has (for the accusative, the object pronouns) and say so in the instruction. Never make up forms." in norwegian
        )
        // A line of its own, not more words in rule 2.
        assertTrue(norwegian.lines().first { it.startsWith("2. ") }.endsWith("so that only one does."))
    }

    @Test
    fun theSameDrillWordedTwoWaysIsOneExercise() {
        val read = parseCustomSheetResponse(
            """
            short || Write the plural. || der Hund || die Hunde
            short || Plural: || der Hund || die Hunde
            gap || Fill the gap. || Ich ___ (gehen) nach Hause. || gehe
            gap || Write the right form. || Ich ___ (gehen) nach Hause. || gehe
            short || Write the accusative. || der Mann || den Mann
            short || Write the dative. || der Mann || dem Mann
            """.trimIndent()
        )
        // The same task with another answer is another drill.
        assertEquals(listOf("die Hunde", "gehe", "den Mann", "dem Mann"), read.map { it.answer })
    }

    @Test
    fun aShortDrillThatNearlyRepeatsAnotherOrALastSheetsTaskWaits() {
        val candidates = listOf(
            short("der Hund", "die Hunde"),
            short("ein Hund", "die Hunde"),
            short("die Katze", "die Katzen"),
            short("das Kind", "die Kinder")
        )
        // "ein Hund" is "der Hund" again, and "die Katze" was on the last sheet of this brief.
        assertEquals(
            listOf(candidates[0], candidates[3]),
            pickExercises(candidates, listOf(ExerciseForm.ShortAnswer), count = 2, recentTasks = listOf("die Katze (Plural)"))
        )
        assertEquals(candidates, pickExercises(candidates, listOf(ExerciseForm.ShortAnswer), count = 4, recentTasks = listOf("die Katze")))
    }
}
