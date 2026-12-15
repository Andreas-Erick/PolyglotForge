package com.andreaserick.languagecoast.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andreaserick.languagecoast.data.Backup
import com.andreaserick.languagecoast.data.BackupException
import com.andreaserick.languagecoast.data.BackupManager
import com.andreaserick.languagecoast.data.BackupSummary
import com.andreaserick.languagecoast.data.FlashcardRepository
import com.andreaserick.languagecoast.data.logError
import com.andreaserick.languagecoast.data.summary
import com.andreaserick.languagecoast.notifications.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

data class BackupUiState(
    /** Whether there is anything to back up. */
    val hasCoasts: Boolean = false,
    /** A backup read from a file, waiting for the user to confirm restoring it. */
    val restorePreview: Backup? = null,
    val isRestoring: Boolean = false,
    /** A one-off message for the user (e.g. why a file can't be restored), cleared by [BackupViewModel.messageShown]. */
    val message: String? = null
) {
    val restoreSummary: BackupSummary? get() = restorePreview?.summary()
}

/**
 * Backs up everything in the app to one file and restores it, e.g. on a new phone. Restoring replaces
 * everything, so what was there before is kept until the user can no longer undo.
 */
class BackupViewModel(
    private val backups: BackupManager,
    flashcards: FlashcardRepository,
    private val reminderScheduler: ReminderScheduler,
    private val clock: Clock,
    private val timeZone: TimeZone
) : ViewModel() {

    private val state = MutableStateFlow(BackupUiState())

    val uiState: StateFlow<BackupUiState> =
        combine(state, flashcards.observeCoasts()) { s, coasts -> s.copy(hasCoasts = coasts.isNotEmpty()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupUiState())

    /**
     * Makes a backup of everything in the app and hands it to [write], which saves it to a file a piece at a time
     * (a large collection would not fit in memory twice over as one string). Returns how many cards it holds once
     * [write] has saved it, or null if [write] says it couldn't.
     */
    suspend fun saveBackup(write: suspend (Backup) -> Boolean): Int? {
        val backup = backups.createBackup()
        if (!write(backup)) return null
        // Ticks off "Back up your cards once" on Today.
        backups.recordBackup()
        return backup.cards.size
    }

    /** A file name with today's date, like "polyglot-forge-backup-2026-10-11.json". */
    fun backupFileName(): String = "polyglot-forge-backup-${clock.todayIn(timeZone)}.json"

    /**
     * Reads a backup with [read] (which throws [BackupException] for one that can't be restored) and asks to
     * confirm restoring it, or explains why it can't be restored.
     */
    fun onRestoreFileRead(read: () -> Backup) {
        try {
            val backup = read()
            state.update { it.copy(restorePreview = backup) }
        } catch (e: BackupException) {
            showMessage(e.message ?: "That file can't be restored.")
        }
    }

    /** Tells the user the picked file couldn't be read. */
    fun onRestoreFileUnreadable() = showMessage("That file couldn't be read.")

    /** Closes the restore confirmation without changing anything. */
    fun cancelRestore() = state.update { it.copy(restorePreview = null) }

    /**
     * Replaces everything in the app with the previewed backup. [onRestored] receives a backup of what
     * was there before, so the restore can be undone with [undoRestore].
     */
    fun confirmRestore(onRestored: (previous: Backup) -> Unit) {
        if (state.value.isRestoring) return
        val backup = state.value.restorePreview ?: return
        state.update { it.copy(isRestoring = true) }
        viewModelScope.launch {
            var previous: Backup? = null
            val restored = try {
                previous = backups.createBackup()
                backups.restore(backup)
                // The backup may turn reminders on or off, or move them to another time.
                reminderScheduler.reschedule()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(TAG, "The backup couldn't be restored", e)
                false
            }
            val before = previous
            if (restored && before != null) {
                state.update { it.copy(restorePreview = null, isRestoring = false) }
                onRestored(before)
            } else {
                // The cards are replaced all at once or not at all, but the settings follow them: put back
                // what was there, so that a restore that failed halfway leaves nothing changed.
                if (before != null) putBack(before)
                state.update {
                    it.copy(restorePreview = null, isRestoring = false, message = "This backup couldn't be restored. Nothing was changed.")
                }
            }
        }
    }

    /** Restores [previous] after a restore that failed. If that fails too, it is only logged: there is nothing left to try. */
    private suspend fun putBack(previous: Backup) {
        try {
            backups.restore(previous)
            reminderScheduler.reschedule()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(TAG, "What was there before the restore couldn't be put back", e)
        }
    }

    /** Puts back what was there before a restore. Not tied to this ViewModel's scope, so undo works after leaving the screen. */
    suspend fun undoRestore(previous: Backup) {
        backups.restore(previous)
        reminderScheduler.reschedule()
    }

    /** Clears the message once it has been shown. */
    fun messageShown() = state.update { it.copy(message = null) }

    /** Shows [message] to the user once. */
    private fun showMessage(message: String) = state.update { it.copy(message = message) }

    private companion object {
        const val TAG = "BackupViewModel"
    }
}
