package com.andreaserick.languagecoast.data

import com.andreaserick.languagecoast.testing.FakeSettingsRepository
import com.andreaserick.languagecoast.testing.FakeTranslator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskAiTest {

    private val settings = FakeSettingsRepository().apply { apiKey.value = "key" }
    private val translator = FakeTranslator()
    private val ai = AskAi(translator, settings)

    @Test
    fun anAnswerIsReadWithTheFeaturesParser() = runTest {
        translator.completion = Completion("VERDICT: fine")

        val reply = ai.ask("Check this.") { it.removePrefix("VERDICT: ").takeIf { v -> v != it } }

        assertEquals("fine", reply.value)
        assertNull(reply.error)
        assertEquals(listOf("Check this."), translator.prompts)
    }

    @Test
    fun aProviderThatIsNotSetUpOrOnlyTranslatesIsNotAsked() = runTest {
        settings.apiKey.value = ""
        assertEquals(missingKeyMessage(TranslationProvider.Gemini), ai.ask("Hi") { it }.error)

        settings.translationProvider.value = TranslationProvider.OnDevice
        assertEquals(ON_DEVICE_CANNOT_ANSWER, ai.ask("Hi") { it }.error)
        assertTrue(ai.connect() is AiConnection.Unavailable)

        assertTrue(translator.prompts.isEmpty())
    }

    @Test
    fun noAnswerAndAnUnreadableAnswerAreToldApart() = runTest {
        translator.completion = Completion(" \n``` ")
        assertEquals(noAnswer(TranslationProvider.Gemini), ai.ask("Hi") { it }.error)

        translator.completion = Completion("Sure! Here you go.")
        assertEquals(unreadable(TranslationProvider.Gemini), ai.ask("Hi") { null }.error)

        translator.completion = Completion.failure("No internet connection.")
        assertEquals("No internet connection.", ai.ask("Hi") { it }.error)
    }

    @Test
    fun aRequestThatWasTooMuchSaysSo() = runTest {
        translator.completion = Completion.tooLarge("Claude ran out of room.")

        val reply = ai.ask("Write fifty sentences.") { it }

        assertTrue(reply.isTooLarge)
        assertEquals("Claude ran out of room.", reply.error)
    }

    @Test
    fun aCutAnswerIsFlaggedKeptOrRefusedAsTheCallerAsks() = runTest {
        val connection = ai.connect() as AiConnection.Ready

        // Ran out of room: read, and said to be cut.
        translator.completion = Completion("line one\nline two", isCut = true)
        val flagged = connection.ask("Hi") { it }
        assertEquals("line one\nline two", flagged.value)
        assertTrue(flagged.isCut)

        // An answer that is only right whole is turned down, with a reason that says why.
        val refused = connection.ask("Hi", whole = CutAnswer.Refuse) { it }
        assertNull(refused.value)
        assertEquals(cutShort(TranslationProvider.Gemini), refused.error)

        // Ran out of time with lines that came whole: a failure as before, unless the caller takes each line on its own.
        translator.completion = Completion.tooLarge("Too slow.").copy(text = "line one", isCut = true)
        val timedOut = connection.ask("Hi") { it }
        assertNull(timedOut.value)
        assertEquals("Too slow.", timedOut.error)
        assertTrue(timedOut.isTooLarge)
        val kept = connection.ask("Hi", whole = CutAnswer.Keep) { it }
        assertEquals("line one", kept.value)
        assertTrue(kept.isTooLarge)
        assertTrue(kept.isCut)
    }

    @Test
    fun aBusyProviderIsWaitedOutOnlyWhenAsked() = runTest {
        val answers = ArrayDeque(listOf(Completion.busy("Busy.", 20), Completion.busy("Busy.", 300), Completion("Hallo")))
        translator.completionFor = { answers.removeFirst() }
        val connection = ai.connect() as AiConnection.Ready

        val reply = connection.ask("Hi", waitWhileBusy = true) { it }

        assertEquals("Hallo", reply.value)
        // The wait the provider names, a minute at most.
        assertEquals(80_000L, testScheduler.currentTime)

        translator.completionFor = null
        translator.completion = Completion.busy("Busy.", 20)
        assertEquals("Busy.", connection.ask("Hi") { it }.error)
        assertFalse(translator.prompts.size > 4)
    }

    @Test
    fun aWaitForABusyProviderCountsDownSoItDoesNotLookLikeAHang() = runTest {
        val answers = ArrayDeque(listOf(Completion.busy("Busy.", 3), Completion("Hallo")))
        translator.completionFor = { answers.removeFirst() }
        val heard = mutableListOf<Int>()

        val reply = (ai.connect() as AiConnection.Ready).ask("Hi", waitWhileBusy = true, onWaiting = { heard += it }) { it }

        assertEquals("Hallo", reply.value)
        assertEquals(listOf(3, 2, 1, 0), heard)
        assertEquals(3_000L, testScheduler.currentTime)
    }

    @Test
    fun aProviderThatStaysBusyIsGivenUpAfterFourWaits() = runTest {
        translator.completion = Completion.busy("Busy.", 10)

        val reply = (ai.connect() as AiConnection.Ready).ask("Hi", waitWhileBusy = true) { it }

        assertEquals("Busy.", reply.error)
        assertEquals(1 + BUSY_MAX_WAITS, translator.prompts.size)
    }
}
