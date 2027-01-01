package com.andreaserick.languagecoast

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AskAfterStudyTest {

    @Test
    fun theQuestionWaitsForTheSessionAndForOneStartedRightAfter() = runTest {
        val studyOpen = MutableStateFlow(true)
        val asking = launch { awaitStudyClosed(studyOpen) }
        advanceTimeBy(60_000)
        assertFalse(asking.isCompleted, "asked over the end of the session")

        // The bonus round opens a moment after the first session closes.
        studyOpen.value = false
        advanceTimeBy(500)
        studyOpen.value = true
        advanceTimeBy(60_000)
        assertFalse(asking.isCompleted, "asked over the bonus round")

        studyOpen.value = false
        advanceTimeBy(1_500)
        runCurrent()
        assertTrue(asking.isCompleted)
    }
}
