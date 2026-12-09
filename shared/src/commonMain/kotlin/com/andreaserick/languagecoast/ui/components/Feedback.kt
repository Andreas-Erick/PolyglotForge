package com.andreaserick.languagecoast.ui.components

import androidx.compose.runtime.Composable
import com.andreaserick.languagecoast.data.Grade
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * What just happened, for a buzz and a sound to match. [Hard] and [Easy] are right answers too and sound like
 * [Success], but feel different: Hard a light tick, Easy a confirm with a second tick after it.
 */
enum class FeedbackKind { Tap, Success, Failure, Hard, Easy }

/** How grading a card with [this] feels: a buzz for Again, and a lighter or fuller one for Hard, Good and Easy. */
val Grade.feedbackKind: FeedbackKind
    get() = when (this) {
        Grade.Again -> FeedbackKind.Failure
        Grade.Hard -> FeedbackKind.Hard
        Grade.Good -> FeedbackKind.Success
        Grade.Easy -> FeedbackKind.Easy
    }

/** Plays the haptic and sound feedback the user has switched on in Settings. */
fun interface Feedback {
    fun play(kind: FeedbackKind)
}

/** The app's [Feedback]; silent until [LanguageCoastApp] provides one from the settings. */
val LocalFeedback = staticCompositionLocalOf<Feedback> { Feedback {} }

/** Whether Vibration is on in Settings. A sheet or dialog gets the phone's own haptics again, so a control that buzzes by itself asks here. */
val LocalHapticsEnabled = staticCompositionLocalOf { true }

/** A [Feedback] that buzzes if [hapticsEnabled] and plays a short sound if [soundsEnabled]. */
@Composable
fun rememberFeedback(hapticsEnabled: Boolean, soundsEnabled: Boolean): Feedback {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    return remember(hapticsEnabled, soundsEnabled, haptics, scope) {
        Feedback { kind ->
            if (hapticsEnabled) {
                haptics.performHapticFeedback(
                    when (kind) {
                        FeedbackKind.Tap -> HapticFeedbackType.ContextClick
                        FeedbackKind.Success -> HapticFeedbackType.Confirm
                        FeedbackKind.Failure -> HapticFeedbackType.Reject
                        FeedbackKind.Hard -> HapticFeedbackType.SegmentTick
                        FeedbackKind.Easy -> HapticFeedbackType.Confirm
                    }
                )
                if (kind == FeedbackKind.Easy) {
                    scope.launch {
                        delay(EASY_SECOND_TICK_MILLIS)
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    }
                }
            }
            // Tones are for right and wrong answers, as Settings says; a flip only buzzes.
            if (soundsEnabled && kind != FeedbackKind.Tap) playFeedbackSound(if (kind == FeedbackKind.Failure) kind else FeedbackKind.Success)
        }
    }
}

/** How long after Easy's confirm its second tick follows. */
private const val EASY_SECOND_TICK_MILLIS = 70L

/** Plays the platform's short sound for [kind]; quietly does nothing if it can't. */
expect fun playFeedbackSound(kind: FeedbackKind)
