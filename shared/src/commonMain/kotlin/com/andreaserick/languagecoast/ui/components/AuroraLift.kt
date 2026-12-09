package com.andreaserick.languagecoast.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow

/**
 * How bright the sky behind every screen is lit (see [OceanBackground]): its aurora bands in Polar night, the low
 * sun's glow in Snow. 1 is the usual sky. A study session turns it down, so the card leads, lets it brighten as
 * the session goes, and makes it flare when the session is done. Read only while drawing, so a change redraws
 * the sky and nothing else.
 */
object AuroraLift {
    val strength = mutableFloatStateOf(1f)
}

/**
 * Drives [AuroraLift] for a study screen: quiet at a session's start ([QUIET_SKY]), brightening with [progress]
 * towards [SESSION_PEAK], a flare and a slow settle when the session is [finished], and back to the usual sky
 * when the screen leaves. With reduced motion the sky simply takes each brightness, with no flare.
 *
 * @param inSession Whether cards are being studied right now.
 * @param progress How far through the session the user is, from 0 to 1.
 * @param finished The session just ended and counts as studied.
 */
@Composable
fun StudySky(inSession: Boolean, progress: Float, finished: Boolean) {
    val reducedMotion = LocalReducedMotion.current
    val level = remember { Animatable(AuroraLift.strength.floatValue) }
    LaunchedEffect(inSession, finished, progress, reducedMotion) {
        val target = when {
            finished -> 1f
            inSession -> QUIET_SKY + (SESSION_PEAK - QUIET_SKY) * progress.coerceIn(0f, 1f)
            else -> 1f
        }
        when {
            reducedMotion -> level.snapTo(target)
            finished -> {
                level.animateTo(FLARE, tween(FLARE_MILLIS, easing = FastOutSlowInEasing))
                level.animateTo(1f, tween(SETTLE_MILLIS, easing = LinearOutSlowInEasing))
            }
            else -> level.animateTo(target, tween(STEP_MILLIS, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { level.value }.collect { AuroraLift.strength.floatValue = it }
    }
    DisposableEffect(Unit) {
        onDispose { AuroraLift.strength.floatValue = 1f }
    }
}

/** The sky at a session's start: dim enough that the card, not the aurora, holds the eye. */
const val QUIET_SKY = 0.35f

/** The sky on a session's last card, still a little below the usual. */
private const val SESSION_PEAK = 0.8f

/** How far above the usual the sky flares when a session is done. */
private const val FLARE = 1.8f

private const val STEP_MILLIS = 900
private const val FLARE_MILLIS = 700
private const val SETTLE_MILLIS = 2800
