package com.andreaserick.languagecoast.ui.components

import com.andreaserick.languagecoast.data.ON_DEVICE_CANNOT_ANSWER
import com.andreaserick.languagecoast.data.TranslationProvider
import com.andreaserick.languagecoast.data.missingKeyMessage
import com.andreaserick.languagecoast.data.noAnswer
import com.andreaserick.languagecoast.data.sharingNotAllowedMessage
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NeedsAiTest {

    @Test
    fun anErrorThatSendsTheUserToSettingsGetsAWayThere() {
        assertTrue(namesSettings(missingKeyMessage(TranslationProvider.Gemini)))
        assertTrue(namesSettings(sharingNotAllowedMessage(TranslationProvider.Claude)))
    }

    @Test
    fun anErrorThatOnlyNeedsAnotherTryDoesNot() {
        assertFalse(namesSettings(noAnswer(TranslationProvider.Gemini)))
        // Its panel has the button already, so it doesn't need to name the place.
        assertFalse(namesSettings(ON_DEVICE_CANNOT_ANSWER))
    }
}
