package com.andreaserick.languagecoast

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest

/** How long the screen after a session is left alone before the system asks about notifications. */
private const val ASK_DELAY_MILLIS = 1_500L

/**
 * Waits until no study session has been open for a moment ([studyOpen] says whether one is). A bonus round started
 * from the end screen, or another session started right after, puts it off until that one is closed too.
 */
@OptIn(ExperimentalCoroutinesApi::class)
suspend fun awaitStudyClosed(studyOpen: Flow<Boolean>) {
    studyOpen.transformLatest<Boolean, Unit> { isOpen ->
        if (!isOpen) {
            delay(ASK_DELAY_MILLIS)
            emit(Unit)
        }
    }.first()
}
