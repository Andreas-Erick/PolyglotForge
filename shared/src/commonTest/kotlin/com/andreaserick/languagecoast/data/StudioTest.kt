package com.andreaserick.languagecoast.data

import com.andreaserick.languagecoast.ui.studio.savedMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudioTest {

    // --- Shared ---

    @Test
    fun theLevelFollowsTheLearnedCards() {
        assertEquals(Level.A1, studioLevelFor(0))
        assertEquals(Level.A1, studioLevelFor(STUDIO_A2_FROM_LEARNED - 1))
        assertEquals(Level.A2, studioLevelFor(STUDIO_A2_FROM_LEARNED))
        assertEquals(Level.B1, studioLevelFor(STUDIO_B1_FROM_LEARNED))
        assertEquals(Level.B2, studioLevelFor(STUDIO_B2_FROM_LEARNED))
        assertEquals(Level.C1, studioLevelFor(STUDIO_C1_FROM_LEARNED))
        assertEquals(Level.C2, studioLevelFor(STUDIO_C2_FROM_LEARNED))
        assertEquals(Level.C2, studioLevelFor(100_000))
    }

    @Test
    fun theStudioAndTheRouteGoUpToC2() {
        assertEquals(listOf("A1", "A2", "B1", "B2", "C1", "C2"), Level.entries.map { it.label })
        assertEquals(Level.entries.toList(), ROUTE_LEVELS)
        // Every level has scenes of its own to start from.
        Level.entries.forEach { level -> assertTrue(SCENARIOS.any { it.level == level }, "$level") }
    }

    @Test
    fun aLabelledAnswerIgnoresMarkdownCaseAndPlaceholders() {
        val answer = LabelledAnswer.parse(
            """
            ```
            **Corrected**: NONE
            - note: [NONE]
            REPLY: Hola, ¿qué tal?
            Muy bien.
            Meaning: Hi, how are you?
            ```
            """.trimIndent(),
            listOf("CORRECTED", "NOTE", "REPLY", "MEANING")
        )
        assertNull(answer["CORRECTED"])
        assertNull(answer["NOTE"])
        assertEquals("Hola, ¿qué tal?\nMuy bien.", answer["REPLY"])
        assertEquals("Hi, how are you?", answer["MEANING"])
    }

    @Test
    fun theLevelCountsOnlyCardsTheLearnerRemembers() {
        fun card(stability: Double?) = WorksheetSourceCard(1, "Food", "t", "n", stability = stability, lastReviewed = if (stability != null) 0L else null)
        // Seen once (even a big deck clicked through) counts for nothing; a card that holds a week counts.
        val cards = List(5_000) { card(1.5) } + List(10) { card(null) } + List(STUDIO_A2_FROM_LEARNED) { card(STUDIO_REMEMBERED_STABILITY_DAYS) }
        assertEquals(STUDIO_A2_FROM_LEARNED, rememberedCardCount(cards))
        assertEquals(Level.A2, studioLevelFor(rememberedCardCount(cards)))
    }

    @Test
    fun aValueThatSaysThereIsNoneIsNoValue() {
        listOf(
            "NONE", "None.", "none – your message is correct", "None - the sentence is fine", "NONE (correct)", "(none)",
            "*None*", "N/A", "n/a.", "None needed", "No correction needed.", "No corrections necessary", "No mistakes!",
            "Nothing to correct", "Correct!", "-", "—", "...", "Keine.", "keine – alles richtig", "Ingen.", "Inget – meningen är rätt.",
            "Ei.", "Nada.", "Aucune.", "- none"
        ).forEach { assertTrue(isNoValue(it), it) }
        listOf(
            "Quiero un café, por favor.", "Keine Sorge, ich komme morgen.", "Ei, kiitos.", "Nada más, gracias.", "Ingen fara!",
            "None of my friends came.", "Correcting is hard.", "Nadal jest zimno."
        ).forEach { assertFalse(isNoValue(it), it) }
        // A story may well start with "Nichts." or "Nada.": a long or multi-line value is never "none".
        assertFalse(isNoValue("Nada.\nEl pueblo estaba en silencio."))
    }

    @Test
    fun numberedAndPluralLabelsAreRead() {
        val answer = LabelledAnswer.parse("1. MISTAKE: a || b || c\nMistake 2: d || e || f\n**Mistake #3**: g || h || i\nMISTAKES: j || k || l", listOf("MISTAKE"))
        assertEquals(listOf("a || b || c", "d || e || f", "g || h || i", "j || k || l"), answer.all("MISTAKE"))
    }

    @Test
    fun aLabelSaidToHaveNoValueIsStillSeen() {
        val answer = LabelledAnswer.parse("CORRECTED: NONE\nREPLY: Hola", listOf("CORRECTED", "REPLY", "MEANING"))
        assertNull(answer["CORRECTED"])
        assertTrue(answer.has("CORRECTED"))
        assertFalse(answer.has("MEANING"))
    }

    @Test
    fun aStudioFindsItsOwnIslandNotATopicWithItsName() {
        val ownReading = LanguageIsland(islandId = 1, coastId = 1, name = "Reading", emoji = "📚")
        val made = LanguageIsland(islandId = 2, coastId = 1, name = "Reading (Studio)", emoji = "📖")
        val islands = listOf(ownReading, made)
        assertEquals(made, studioIslandOf(StudioIsland.Reading, islands, storedId = 2))
        // Without an ID kept, the learner's "Reading" isn't taken for the studio's: its emoji isn't the studio's.
        assertNull(studioIslandOf(StudioIsland.Reading, listOf(ownReading), storedId = null))
        assertEquals("Reading (Studio)", freeStudioIslandName(StudioIsland.Reading, listOf(ownReading)))
        assertEquals("Reading (Studio 2)", freeStudioIslandName(StudioIsland.Reading, islands))
        // Cards saved before the IDs were kept are found by the studio's name and emoji.
        val legacy = LanguageIsland(islandId = 3, coastId = 1, name = "Journal", emoji = "✍️")
        assertEquals(legacy, studioIslandOf(StudioIsland.Writing, listOf(legacy), storedId = null))
        assertEquals("Journal", freeStudioIslandName(StudioIsland.Writing, listOf(ownReading)))
    }

    @Test
    fun aCardKeyIgnoresCaseSpacingAndTheFinalStop() {
        assertEquals(studioCardKey("Quiero  un café."), studioCardKey(" quiero un café "))
        assertFalse(studioCardKey("Quiero un café") == studioCardKey("Quiero un té"))
    }

    @Test
    fun aRepeatedLabelKeepsEveryValue() {
        val answer = LabelledAnswer.parse("IDEA: a\nIDEA: b\nidea: c", listOf("IDEA"))
        assertEquals(listOf("a", "b", "c"), answer.all("IDEA"))
    }

    @Test
    fun theSentenceAroundAWordStopsAtSentenceEnds() {
        val text = "Ich gehe nach Hause. Dort wartet mein Hund! Er heißt Max."
        assertEquals("Dort wartet mein Hund!", sentenceAround(text, text.indexOf("mein")))
        assertEquals("Ich gehe nach Hause.", sentenceAround(text, 0))
        assertEquals("Er heißt Max.", sentenceAround(text, text.length - 1))
        assertEquals("", sentenceAround("", 0))
    }

    @Test
    fun aWordKeepsItsApostrophesAndHyphensButNotItsPunctuation() {
        val text = "Je bois de l'eau, puis Rhein-Main."
        assertEquals("l'eau", text.substring(wordRangeAt(text, text.indexOf("eau"))!!))
        assertEquals("Rhein-Main", text.substring(wordRangeAt(text, text.indexOf("Main"))!!))
        assertNull(wordRangeAt(text, text.indexOf(",")))
        assertNull(wordRangeAt(text, text.indexOf(" ")))
        assertNull(wordRangeAt(text, 99))
    }

    // --- Conversation ---

    private val cafe = SCENARIOS.first { it.id == "cafe" }

    @Test
    fun theFirstLineOpensTheSceneWithoutACheck() {
        val prompt = buildConversationPrompt(cafe, Level.A1, "English", "Spanish", "Mexico", Wording.Unspecified, emptyList())
        assertTrue("the Spanish of Mexico" in prompt)
        assertTrue(cafe.situation in prompt)
        assertTrue("Open the scene" in prompt)
        assertFalse("CORRECTED:" in prompt)
        assertTrue(prompt.lines().last().startsWith("MEANING:"))
    }

    @Test
    fun aLearnersMessageIsCheckedAndTheConversationRemembered() {
        val turns = listOf(
            ConversationTurn(Speaker.Partner, "¡Hola! ¿Qué desea?", "Hi! What would you like?"),
            ConversationTurn(Speaker.Learner, "Yo quiero un cafe", corrected = "Quiero un café, por favor."),
            ConversationTurn(Speaker.Partner, "¿Algo más?", "Anything else?"),
            ConversationTurn(Speaker.Learner, "un tostada")
        )
        val prompt = buildConversationPrompt(cafe, Level.A1, "English", "Spanish", null, Wording.Feminine, turns)
        assertTrue("The learner just said: \"un tostada\"" in prompt)
        // Earlier lines are remembered as corrected, so a mistake isn't picked up again.
        assertTrue("Learner: Quiero un café, por favor." in prompt)
        assertFalse("Learner: un tostada" in prompt)
        assertTrue("CORRECTED:" in prompt)
        assertTrue("woman" in prompt)
    }

    @Test
    fun onlyTheLastLinesAreSent() {
        val turns = (1..40).map { ConversationTurn(if (it % 2 == 0) Speaker.Learner else Speaker.Partner, "line $it") }
        val prompt = buildConversationPrompt(cafe, Level.A2, "English", "Spanish", null, Wording.Unspecified, turns + ConversationTurn(Speaker.Learner, "last"))
        assertFalse(": line 1\n" in prompt)
        assertTrue(": line 40" in prompt)
    }

    @Test
    fun aReplyIsReadWithItsCorrection() {
        val reply = parseConversationReply(
            "CORRECTED: Una tostada, por favor.\nNOTE: Tostada is feminine.\nREPLY: ¡Claro! ¿Con mantequilla?\nMEANING: Sure! With butter?",
            learnerMessage = "un tostada"
        )
        assertNotNull(reply)
        assertEquals("Una tostada, por favor.", reply.corrected)
        assertEquals("Tostada is feminine.", reply.note)
        assertEquals("¡Claro! ¿Con mantequilla?", reply.reply)
        assertEquals("Sure! With butter?", reply.meaning)
    }

    @Test
    fun aCorrectionThatChangesNothingIsNone() {
        val reply = parseConversationReply("CORRECTED: Quiero un café\nNOTE: Add a full stop.\nREPLY: Bien.\nMEANING: Fine.", "quiero un café.")
        assertNotNull(reply)
        assertNull(reply.corrected)
        assertNull(reply.note)
    }

    @Test
    fun aCorrectionThatOnlySaysItIsRightIsNone() {
        listOf(
            "CORRECTED: NONE – your message is correct\nNOTE: None needed.\nREPLY: ¡Perfecto!\nMEANING: Perfect!",
            "**CORRECTED:** (none)\n**NOTE:** N/A\n**REPLY:** ¡Perfecto!\n**MEANING:** Perfect!",
            "CORRECTED: No correction needed.\nNOTE: -\nREPLY: ¡Perfecto!\nMEANING: Perfect!",
            "CORRECTED: Ninguna.\nNOTE: Ninguna.\nREPLY: ¡Perfecto!\nMEANING: Perfect!"
        ).forEach { text ->
            val reply = parseConversationReply(text, "Quiero un café, por favor.", "Spanish")
            assertNotNull(reply, text)
            // Never shown as "Better:", saved as a card, or sent back as what the learner said.
            assertNull(reply.corrected, text)
            assertNull(reply.note, text)
            assertEquals("Quiero un café, por favor.", ConversationTurn(Speaker.Learner, "Quiero un café, por favor.", corrected = reply.corrected).spoken)
        }
    }

    @Test
    fun aGermanNounsCapitalIsACorrectionButNotElsewhere() {
        val german = parseConversationReply("CORRECTED: Ich habe einen Hund.\nNOTE: Nouns start with a capital.\nREPLY: Wie heißt er?\nMEANING: What's his name?", "Ich habe einen hund", "German")
        assertEquals("Ich habe einen Hund.", german?.corrected)
        val spanish = parseConversationReply("CORRECTED: Tengo un perro.\nNOTE: Capital letter.\nREPLY: ¿Cómo se llama?\nMEANING: What's its name?", "tengo un perro", "Spanish")
        assertNull(spanish?.corrected)
        assertTrue("a noun written in lower case is a mistake" in buildConversationPrompt(cafe, Level.A1, "English", "German", null, Wording.Unspecified, listOf(ConversationTurn(Speaker.Learner, "hallo"))))
        assertTrue("Small slips of capitalisation" in buildConversationPrompt(cafe, Level.A1, "English", "Spanish", null, Wording.Unspecified, listOf(ConversationTurn(Speaker.Learner, "hola"))))
    }

    @Test
    fun theCheckDoesNotRewriteACorrectMessageUpwards() {
        val prompt = buildConversationPrompt(cafe, Level.A1, "English", "Spanish", null, Wording.Unspecified, listOf(ConversationTurn(Speaker.Learner, "hola")))
        assertTrue("Don't rewrite a correct message into a more advanced one" in prompt)
    }

    @Test
    fun aReplyThatStopsBeforeItsMeaningIsNotWhole() {
        assertTrue(isWholeConversationReply("CORRECTED: NONE\nNOTE: NONE\nREPLY: ¡Claro!\nMEANING: Sure!"))
        assertFalse(isWholeConversationReply("CORRECTED: Una tostada, por favor.\nNOTE: Tostada is feminine.\nREPLY: ¡Claro! ¿Con mante"))
    }

    @Test
    fun aModelOnThePhoneGetsTheNewestLinesThatFit() {
        val turns = (1..12).map { ConversationTurn(if (it % 2 == 0) Speaker.Learner else Speaker.Partner, "line $it " + "x".repeat(400)) }
        val prompt = buildConversationPrompt(cafe, Level.A2, "English", "Spanish", null, Wording.Unspecified, turns + ConversationTurn(Speaker.Learner, "last"), historyChars = CONVERSATION_MEMORY_CHARS_ON_PHONE)
        assertTrue(": line 12 " in prompt)
        assertFalse(": line 1 " in prompt)
        assertTrue(recentTurns(turns, CONVERSATION_MEMORY_CHARS_ON_PHONE).sumOf { it.spoken.length } <= CONVERSATION_MEMORY_CHARS_ON_PHONE)
        // One line longer than the cap is still sent: the partner must know what was said last.
        assertEquals(1, recentTurns(listOf(ConversationTurn(Speaker.Partner, "y".repeat(5_000))), CONVERSATION_MEMORY_CHARS_ON_PHONE).size)
        assertEquals(12, recentTurns(turns).size)
    }

    @Test
    fun aReplyWithoutALineIsUnreadable() {
        assertNull(parseConversationReply("CORRECTED: NONE\nNOTE: NONE", "hola"))
    }

    @Test
    fun replyIdeasAreReadInPairs() {
        val ideas = parseReplyIdeas("IDEA: Sí, gracias. || Yes, thanks.\nIDEA: broken\nIDEA: [No, nada más.] || [No, nothing else.]")
        assertEquals(listOf(ReplyIdea("Sí, gracias.", "Yes, thanks."), ReplyIdea("No, nada más.", "No, nothing else.")), ideas)
        assertNull(parseReplyIdeas("Sorry, I can't."))
    }

    // --- Writing ---

    @Test
    fun everyLevelHasPrompts() {
        Level.entries.forEach { assertTrue(JOURNAL_PROMPTS.getValue(it).size >= 5, "$it") }
    }

    @Test
    fun theReviewPromptHoldsTheEntryAndPrompt() {
        val prompt = buildJournalReviewPrompt("Gestern ich bin ins Kino gegangen.", "What did you do?", Level.A2, "English", "German", null, Wording.Unspecified)
        assertTrue("Gestern ich bin ins Kino gegangen." in prompt)
        assertTrue("in answer to \"What did you do?\"" in prompt)
        assertTrue(prompt.lines().last().startsWith("PRAISE:"))
    }

    @Test
    fun aReviewIsReadWithItsMistakes() {
        val review = parseJournalReview(
            """
            CORRECTED: Gestern bin ich ins Kino gegangen.
            MEANING: Yesterday I went to the cinema.
            MISTAKE: ich bin || bin ich || I went || After "gestern" the verb comes second.
            MISTAKE: Kino || Kino || cinema || Nothing.
            MISTAKE: half a line
            PRAISE: Good use of the perfect tense.
            """.trimIndent()
        )
        assertNotNull(review)
        assertEquals("Gestern bin ich ins Kino gegangen.", review.corrected)
        // The unchanged "mistake" and the broken line are dropped.
        assertEquals(listOf(JournalMistake("ich bin", "bin ich", "I went", "After \"gestern\" the verb comes second.")), review.mistakes)
        assertEquals("Good use of the perfect tense.", review.praise)
    }

    @Test
    fun aReviewWithoutMistakesHasNone() {
        val review = parseJournalReview("CORRECTED: Alles gut.\nMEANING: All good.\nMISTAKE: NONE\nPRAISE: Perfect.")
        assertNotNull(review)
        assertTrue(review.mistakes.isEmpty())
        assertNull(parseJournalReview("MEANING: no correction here"))
    }

    @Test
    fun mistakesAreReadHoweverTheyAreListed() {
        val expected = listOf(
            JournalMistake("ich bin", "bin ich", "I went", "The verb comes second."),
            JournalMistake("in Kino", "ins Kino", "to the cinema", "")
        )
        val replies = mapOf(
            "numbered labels" to """
                CORRECTED: Gestern bin ich ins Kino gegangen.
                MEANING: Yesterday I went to the cinema.
                1. MISTAKE: ich bin || bin ich || I went || The verb comes second.
                2. MISTAKE: in Kino || ins Kino || to the cinema
                PRAISE: Nice!
            """,
            "label with a number" to """
                **CORRECTED:** Gestern bin ich ins Kino gegangen.
                **Mistake 1:** "ich bin" || "bin ich" || "I went" || The verb comes second.
                **Mistake #2:** in Kino || ins Kino || to the cinema ||
                **PRAISE:** Nice!
            """,
            "a heading with bullets" to """
                CORRECTED: Gestern bin ich ins Kino gegangen.
                MISTAKES:
                - ich bin | bin ich | I went | The verb
                  comes second.
                - in Kino | ins Kino | to the cinema
                PRAISE: Nice!
            """,
            "arrows" to """
                CORRECTED: Gestern bin ich ins Kino gegangen.
                MISTAKE: ich bin → bin ich | I went | The verb comes second.
                MISTAKE: in Kino -> ins Kino || to the cinema
                PRAISE: Nice!
            """
        )
        replies.forEach { (style, text) ->
            val review = parseJournalReview(text.trimIndent())
            assertNotNull(review, style)
            assertEquals(expected, review.mistakes, style)
        }
    }

    @Test
    fun aMistakeThatOnlyFixesACapitalIsKept() {
        val review = parseJournalReview("CORRECTED: Ich habe einen Hund.\nMISTAKE: hund || Hund || dog || Nouns start with a capital.\nPRAISE: Good.")
        assertEquals(listOf("Hund"), review?.mistakes?.map { it.right })
    }

    @Test
    fun aCorrectionWithoutReadableMistakesDoesNotSayThereWereNone() {
        val entry = "Gestern ich bin ins Kino gegangen."
        val unlisted = parseJournalReview("CORRECTED: Gestern bin ich ins Kino gegangen.\nMISTAKE: the word order was wrong\nPRAISE: Good.")
        assertNotNull(unlisted)
        assertTrue(unlisted.mistakesUnread(entry))
        val clean = parseJournalReview("CORRECTED: Gestern ich bin ins Kino gegangen\nMISTAKE: None needed.\nPRAISE: Good.")
        assertNotNull(clean)
        assertTrue(clean.mistakes.isEmpty())
        assertFalse(clean.mistakesUnread(entry))
    }

    @Test
    fun aCorrectionCutOffBeforeItsPraiseIsNotWhole() {
        val whole = "CORRECTED: Gestern bin ich ins Kino gegangen.\nMISTAKE: ich bin || bin ich || I went || Word order.\nPRAISE: Good."
        assertTrue(isWholeJournalReview(whole))
        assertTrue(isWholeJournalReview("CORRECTED: Alles gut.\nMISTAKE: NONE\nPRAISE: NONE"))
        // It reads (one mistake), but the model ran out of room in the middle of the list.
        val cut = "CORRECTED: Gestern bin ich ins Kino gegangen.\nMISTAKE: ich bin || bin ich || I went || Word order.\nMISTAKE: in Kino || ins"
        assertNotNull(parseJournalReview(cut))
        assertFalse(isWholeJournalReview(cut))
        assertFalse(isWholeJournalReview("CORRECTED: Gestern bin ich ins Ki"))
    }

    @Test
    fun aModelOnThePhoneIsAskedForAShorterReview() {
        val phone = buildJournalReviewPrompt("Hallo.", null, Level.A1, "English", "German", null, Wording.Unspecified, onPhone = true)
        assertFalse("MEANING:" in phone)
        assertTrue("at most $JOURNAL_MAX_MISTAKES_ON_PHONE" in phone)
        val cloud = buildJournalReviewPrompt("Hallo.", null, Level.A1, "English", "German", null, Wording.Unspecified)
        assertTrue("MEANING:" in cloud)
        assertTrue("at most $JOURNAL_MAX_MISTAKES" in cloud)
    }

    // --- Reading ---

    @Test
    fun aStoryPromptSaysWhichCardsAreStudiedAndWhichNew() {
        val prompt = buildStoryPrompt(Level.A1, StoryLength.Short, null, listOf("Der Hund schläft."), "English", "German", null, newSentences = listOf("Die Katze spielt.", "Der Hund schläft."))
        assertTrue("has studied these sentences" in prompt)
        assertTrue("not studied yet" in prompt)
        assertFalse("knows" in prompt)
        // A studied sentence isn't listed again as new.
        assertEquals(1, Regex("Der Hund schläft").findAll(prompt).count())
        val onlyNew = buildStoryPrompt(Level.A1, StoryLength.Short, null, emptyList(), "English", "German", null, newSentences = listOf("Die Katze spielt."))
        assertFalse("has studied" in onlyNew)
        assertTrue("The learner are about" !in onlyNew)
    }

    @Test
    fun aStoryThatStopsMidSentenceIsNotWhole() {
        assertTrue(isWholeStory("TITLE: Der Hund\nTEXT: Max ist ein Hund.\n\nEr ist klein."))
        assertTrue(isWholeStory("TITLE: Der Hund\nTEXT: „Komm her!“, ruft Anna. „Max!“"))
        assertFalse(isWholeStory("TITLE: Der Hund\nTEXT: Max ist ein Hund.\n\nEr läuft in den"))
        assertFalse(isWholeStory("TITLE: Nur ein Titel"))
    }

    @Test
    fun aModelOnThePhoneIsNotOfferedTheLongStory() {
        assertEquals(StoryLength.entries, StoryLength.offered(onPhone = false))
        assertEquals(listOf(StoryLength.Short, StoryLength.Medium), StoryLength.offered(onPhone = true))
    }

    @Test
    fun aStoryPromptUsesTheLearnersSentences() {
        val known = (1..60).map { "Satz $it." }
        val prompt = buildStoryPrompt(Level.A1, StoryLength.Short, "  a lost dog ", known + "Satz 1.", "English", "German", null)
        assertTrue("It is about: a lost dog." in prompt)
        assertTrue("  Satz 1." in prompt)
        assertFalse("Satz ${STORY_KNOWN_SENTENCES + 1}." in prompt)
        assertTrue("80 to 120 words" in prompt)
    }

    @Test
    fun aStoryIsReadWithItsTitle() {
        val story = parseStory("TITLE: \"Der Hund\"\nTEXT: Max ist ein Hund.\n\n  Er ist klein.")
        assertEquals(ReadingText("Der Hund", "Max ist ein Hund.\n\nEr ist klein."), story)
        assertNull(parseStory("TITLE: Nur ein Titel"))
    }

    @Test
    fun aSentenceMeaningIsReadWithOrWithoutItsLabel() {
        assertEquals("The dog is small.", parseSentenceMeaning("MEANING: \"The dog is small.\""))
        assertEquals("The dog is small.", parseSentenceMeaning("The dog is small."))
        assertNull(parseSentenceMeaning(""))
    }

    @Test
    fun theSavedMessageNamesTheIslandTheCardWentOn() {
        val card = Flashcard(islandId = 7, nativeText = "The dog is small.", targetText = "Hunden er liten.")
        assertEquals("Saved to ${StudioIsland.Reading.emoji} Reading (Studio)", savedMessage(StudioIsland.Reading, AddedCard(card, null, "Reading (Studio)")))
        assertEquals("Saved to ${StudioIsland.Reading.emoji} ${StudioIsland.Reading.islandName}", savedMessage(StudioIsland.Reading, AddedCard(card, null)))
    }
}
