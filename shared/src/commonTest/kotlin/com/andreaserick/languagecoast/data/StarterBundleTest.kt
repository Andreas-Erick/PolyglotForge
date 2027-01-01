package com.andreaserick.languagecoast.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StarterBundleTest {

    @Test
    fun theShippedSentencesAreTheBanksOwnGreetings() {
        val greetings = assertNotNull(PhraseBank.theme(StarterBundle.CATEGORY)).sentences
        assertTrue(StarterBundle.SENTENCES.all { it in greetings })
    }

    @Test
    fun everyLanguageACoastCanBeInHasARow() {
        val names = Languages.ALL.map { it.name }.toSet()
        StarterBundle.TRANSLATIONS.forEach { (language, sentences) ->
            assertTrue(language in names, "$language is not a coast language")
            assertEquals(StarterBundle.SENTENCES.size, sentences.size, language)
            assertTrue(sentences.all { it == null || it.isNotBlank() }, language)
            // A first session needs something to offer in every language, also where a sentence is left out.
            assertTrue(sentences.count { it != null } >= StarterBundle.FIRST_SESSION, language)
        }
        assertEquals(names, StarterBundle.TRANSLATIONS.keys)
    }

    @Test
    fun bothSidesComeFromTheTable() {
        val first = StarterBundle.firstSentences("German", "Spanish")

        assertEquals(listOf("Hallo, wie geht's?", "Vielen Dank.", "Ja, bitte."), first.take(StarterBundle.FIRST_SESSION).map { it.nativeText })
        assertEquals(listOf("Hola, ¿qué tal?", "Muchas gracias.", "Sí, por favor."), first.take(StarterBundle.FIRST_SESSION).map { it.targetText })
        assertTrue(first.all { it.category == StarterBundle.CATEGORY })
    }

    @Test
    fun nothingWhereALanguageIsUnknownOrBothAreTheSame() {
        assertTrue(StarterBundle.firstSentences("English", "Klingon").isEmpty())
        assertTrue(StarterBundle.firstSentences("Klingon", "German").isEmpty())
        assertTrue(StarterBundle.firstSentences("German", "German").isEmpty())
    }

    @Test
    fun aSentenceALanguageCannotSayForEveryoneIsLeftOut() {
        val sentences = StarterBundle.firstSentences("English", "Portuguese")

        assertEquals(StarterBundle.SENTENCES.size - 1, sentences.size)
        assertTrue(sentences.none { it.nativeText == "Thank you very much." })
    }

    @Test
    fun theShippedExtrasComeAfterWhatIsPreparedForTheGoal() {
        val shipped = StarterBundle.firstSentences("English", "German")
            .mapIndexed { i, it -> SuggestedSentence(i, 1, it.nativeText, it.targetText, it.category, it.emoji) }
        val forTheGoal = SuggestedSentence(99, 1, "Where is the gate?", "Wo ist das Gate?", "Airport")

        val offered = StarterBundle.inOfferOrder(shipped + forTheGoal, "English", "German")

        assertEquals(shipped.take(3) + forTheGoal + shipped.drop(3), offered)
    }

    @Test
    fun aGoalPreviewNamesTheTopicItPointsTo() {
        val (theme, sentence) = assertNotNull(PhraseBank.goalPreview("I want to speak and understand people", mapOf(PhraseBank.LANGUAGE_PLACEHOLDER to "German")))

        assertEquals("Getting By", theme.category)
        assertEquals("Could we speak German, please? I'm learning it.", sentence)
    }

    @Test
    fun aGoalThatNamesNoTopicHasNoPreview() {
        assertNull(PhraseBank.goalPreview("Just for fun"))
        assertNull(PhraseBank.goalPreview(""))
    }
}
