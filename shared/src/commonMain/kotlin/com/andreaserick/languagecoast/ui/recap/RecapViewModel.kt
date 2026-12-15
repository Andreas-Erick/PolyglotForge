package com.andreaserick.languagecoast.ui.recap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andreaserick.languagecoast.data.FlashcardRepository
import com.andreaserick.languagecoast.data.Languages
import com.andreaserick.languagecoast.data.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** One coast's share of the month: its flag, name and how many of its cards were reviewed. */
data class CoastRecap(val flag: String, val name: String, val cardsReviewed: Int)

/**
 * What happened on the coasts this month, counted from the first of the month to today.
 *
 * @property daysStudied Days with a completed session this month.
 * @property cardsReviewed Cards graded this month.
 * @property cardsSettled Cards whose next review is more than a month away: the ones that have stuck.
 * @property newIslands Islands started this month.
 */
data class RecapUiState(
    val monthName: String = "",
    val year: Int = 0,
    val dayOfMonth: Int = 0,
    val daysStudied: Int = 0,
    val cardsReviewed: Int = 0,
    val cardsSettled: Int = 0,
    val totalCards: Int = 0,
    val newIslands: Int = 0,
    val leakyCount: Int = 0,
    val streakCount: Int = 0,
    val coasts: List<CoastRecap> = emptyList(),
    val isLoading: Boolean = true
) {
    /** The headline of the recap, e.g. "October 2026". */
    val title: String get() = "$monthName $year"
}

/** The month's recap for the My Coasts screen, from the cards' review dates and the study days. */
class RecapViewModel(
    flashcards: FlashcardRepository,
    settings: SettingsRepository,
    private val clock: Clock,
    private val timeZone: TimeZone
) : ViewModel() {

    /**
     * The month as of the moment the screen starts watching; when it comes back (see [uiState], which lets go of
     * this a few seconds after the screen is left) the month and the settled cut-off are worked out afresh. The
     * database does the counting, so a coast of hundreds of thousands of cards isn't read again on every grade.
     */
    val uiState: StateFlow<RecapUiState> = flow {
        val today = clock.todayIn(timeZone)
        val monthStart = LocalDate(today.year, today.month, 1)
        val monthStartMillis = monthStart.atStartOfDayIn(timeZone).toEpochMilliseconds()
        val settledAt = clock.now().toEpochMilliseconds() + SETTLED_MILLIS
        emitAll(
            combine(
                flashcards.observeCardStats(reviewedSince = monthStartMillis, settledAt = settledAt),
                flashcards.observeReviewedByLanguage(since = monthStartMillis),
                flashcards.observeAllIslands(),
                settings.studyDays,
                settings.streakCount
            ) { stats, byLanguage, islands, studyDays, streak ->
                RecapUiState(
                    monthName = today.month.name.lowercase().replaceFirstChar { it.uppercase() },
                    year = today.year,
                    dayOfMonth = today.day,
                    daysStudied = studyDays.count { it >= monthStart && it <= today },
                    cardsReviewed = stats.reviewedSince,
                    cardsSettled = stats.settled,
                    totalCards = stats.total,
                    newIslands = islands.count { it.creationDate >= monthStartMillis },
                    leakyCount = stats.leaky,
                    streakCount = streak,
                    coasts = byLanguage.map { CoastRecap(Languages.byName(it.language)?.flag ?: "🌍", it.language, it.reviewed) },
                    isLoading = false
                )
            }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecapUiState())

    private companion object {
        /** A card due at least this far ahead counts as settled. */
        const val SETTLED_MILLIS = 30L * 24 * 60 * 60 * 1000
    }
}
