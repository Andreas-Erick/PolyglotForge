package com.andreaserick.languagecoast.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.andreaserick.languagecoast.ui.theme.SunlitText
import com.andreaserick.languagecoast.ui.theme.TextSecondary

/** Opens Settings at Translation, where an AI service is picked and gets its key. Provided at the app's root. */
val LocalOpenTranslationSettings = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * What stands in for a feature that needs an AI service while none is set up: why, and the way to one. It isn't
 * an error, and trying again wouldn't help, so it is neither red nor offers that.
 *
 * @param onSetUp What the button does. A sheet closes itself first, so it isn't left open over Settings.
 */
@Composable
fun NeedsAiPanel(message: String, modifier: Modifier = Modifier, onSetUp: () -> Unit = LocalOpenTranslationSettings.current) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        CoastSecondaryButton(onClick = onSetUp, modifier = Modifier.fillMaxWidth().heightIn(min = ButtonHeight)) {
            Text("Set up AI")
        }
    }
}

/** Whether [message], one of the app's own, sends the user to Settings (a refused key, a model that is gone, no credit left). */
internal fun namesSettings(message: String): Boolean = "Settings" in message

/** A way to Settings under an error that sends the user there (see [namesSettings]); nothing under any other. */
@Composable
fun SettingsLink(message: String, onOpen: () -> Unit = LocalOpenTranslationSettings.current) {
    if (!namesSettings(message)) return
    TextButton(onClick = onOpen, contentPadding = PaddingValues(horizontal = 0.dp)) {
        Text("Open settings", style = MaterialTheme.typography.labelMedium, color = SunlitText)
    }
}
