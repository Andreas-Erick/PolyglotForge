package com.andreaserick.languagecoast.ui.studio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andreaserick.languagecoast.data.Languages
import com.andreaserick.languagecoast.ui.coast.CoastViewModel
import com.andreaserick.languagecoast.ui.coast.WorksheetContent
import com.andreaserick.languagecoast.ui.coast.rememberWorksheetFiles
import com.andreaserick.languagecoast.ui.components.CoastButton
import com.andreaserick.languagecoast.ui.components.EmptyState
import com.andreaserick.languagecoast.ui.components.KeepScreenOn
import com.andreaserick.languagecoast.ui.components.PlatformBackHandler
import com.andreaserick.languagecoast.ui.components.ScreenHeader
import com.andreaserick.languagecoast.ui.theme.CoralText
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary
import org.koin.compose.viewmodel.koinViewModel

/**
 * Practice sheets, as a page of the Studio: a printable sheet of exercises written from one language's cards.
 * The sheet's state and its writing live in [CoastViewModel], which reads the language from the route
 * (coastId and coastName) the same way it does for a language's own page.
 *
 * The view model belongs to this page, so going back from it stops a sheet that is being written: while one
 * is, Back asks first. The options picked are kept for the language either way (see [CoastViewModel]).
 */
@Composable
fun PracticeSheetScreen(onNavigateBack: () -> Unit, viewModel: CoastViewModel = koinViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val files = rememberWorksheetFiles()
    val isCreating = uiState.worksheet.isCreating
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    // A practice sheet takes minutes and stops when the screen goes dark.
    if (isCreating) KeepScreenOn()
    val back: () -> Unit = {
        if (isCreating) {
            confirmLeave = true
        } else {
            onNavigateBack()
        }
    }
    PlatformBackHandler(enabled = isCreating) { confirmLeave = true }

    // The sheet may be done by the time the question is answered: then there is nothing left to ask about.
    if (confirmLeave && isCreating) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Stop writing this sheet?") },
            text = { Text("Going back stops it, and what is written so far is lost. Your choices stay as they are.", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    viewModel.cancelWorksheet()
                    onNavigateBack()
                }) { Text("Stop and go back", color = CoralText, style = MaterialTheme.typography.labelMedium) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) {
                    Text("Keep writing", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Practice sheets",
            subtitle = "${Languages.byName(uiState.coastLanguage)?.flag ?: "🌍"} ${uiState.coastName}",
            onBack = back
        )
        when {
            uiState.isLoading -> Unit
            uiState.islands.isEmpty() -> EmptyState(
                icon = Icons.Default.PictureAsPdf,
                title = "No cards to practise yet",
                body = "A sheet is written from this language's cards. Add some topics first."
            ) {
                CoastButton(onClick = onNavigateBack) { Text("Back to the Studio") }
            }
            else -> WorksheetContent(
                state = uiState.worksheet,
                coastLanguage = uiState.coastLanguage,
                nativeLanguage = uiState.nativeLanguage,
                islands = uiState.islands,
                provider = uiState.translationProvider,
                files = files,
                onOptionsChange = viewModel::setWorksheetOptions,
                onCreate = viewModel::createWorksheet,
                onCancel = viewModel::cancelWorksheet,
                onStartNew = viewModel::startNewWorksheet,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
