package com.andreaserick.languagecoast.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andreaserick.languagecoast.data.BackupSummary
import com.andreaserick.languagecoast.ui.components.ButtonHeight
import com.andreaserick.languagecoast.ui.components.CoastSecondaryButton
import com.andreaserick.languagecoast.ui.components.LocalUndoMessenger
import com.andreaserick.languagecoast.ui.components.plural
import com.andreaserick.languagecoast.ui.theme.CoralText
import com.andreaserick.languagecoast.ui.theme.SunlitText
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.viewmodel.koinViewModel

/** Backups are refused above this size; one this large would hold far more than 50,000 cards with their progress. */
private const val MAX_BACKUP_CHARS = 30_000_000

/** MIME types offered when picking a backup. Some file managers label JSON files as plain text or bytes. */
private val BACKUP_MIME_TYPES = arrayOf("application/json", "text/*", "application/octet-stream")

/**
 * Back up everything in the app to one file and restore it, e.g. on a new phone. Files are saved and
 * opened with the system file picker, so they can go to Google Drive, Downloads and so on.
 */
@Composable
actual fun BackupSection() {
    val viewModel: BackupViewModel = koinViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val undoMessenger = LocalUndoMessenger.current
    var isWorking by remember { mutableStateOf(false) }
    // Which of the two buttons started the work, so the progress label shows on that one.
    var restoreStarted by remember { mutableStateOf(false) }

    // Shows [text] briefly at the bottom of the screen.
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        if (isWorking) return@rememberLauncherForActivityResult
        isWorking = true
        restoreStarted = false
        scope.launch {
            try {
                // Writing out every card takes a moment on a large collection, so it happens away from the main thread.
                val file = withContext(Dispatchers.Default) { viewModel.buildBackup() }
                val written = withContext(Dispatchers.IO) { writeText(context.contentResolver, uri, file.text) }
                toast(if (written) "Backed up ${plural(file.cardCount, "card")}" else "The backup couldn't be saved.")
            } finally {
                isWorking = false
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        if (isWorking) return@rememberLauncherForActivityResult
        isWorking = true
        restoreStarted = true
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) { readText(context.contentResolver, uri, MAX_BACKUP_CHARS) }
                // Reading a large backup takes a moment too. The ViewModel only stores what was read, which any thread may do.
                if (text == null) viewModel.onRestoreFileUnreadable() else withContext(Dispatchers.Default) { viewModel.onRestoreFileRead(text) }
            } finally {
                isWorking = false
            }
        }
    }

    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            toast(it)
            viewModel.messageShown()
        }
    }

    Hint(
        "One file with all your languages, cards and review progress, your streak, your settings and what you told the app " +
            "under About you, in readable form. Keep it somewhere safe to move to a new phone. API keys aren't included."
    )
    Spacer(modifier = Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CoastSecondaryButton(
            onClick = { backupLauncher.launch(viewModel.backupFileName()) },
            enabled = uiState.hasCoasts && !isWorking && !uiState.isRestoring,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = ButtonHeight)
        ) {
            Text(if (isWorking && !restoreStarted) "Saving…" else "Back up")
        }
        CoastSecondaryButton(
            onClick = { restoreLauncher.launch(BACKUP_MIME_TYPES) },
            enabled = !isWorking && !uiState.isRestoring,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = ButtonHeight)
        ) {
            Text(if (isWorking && restoreStarted) "Reading…" else "Restore")
        }
    }
    if (!uiState.hasCoasts) Hint("Add a language first: there's nothing to back up yet.")

    uiState.restoreSummary?.let { summary ->
        RestoreDialog(
            summary = summary,
            isRestoring = uiState.isRestoring,
            onRestore = {
                viewModel.confirmRestore { previous ->
                    undoMessenger.show("Backup restored") { viewModel.undoRestore(previous) }
                }
            },
            onDismiss = viewModel::cancelRestore
        )
    }
}

/** Says what the backup holds and that restoring it replaces everything in the app. */
@Composable
private fun RestoreDialog(summary: BackupSummary, isRestoring: Boolean, onRestore: () -> Unit, onDismiss: () -> Unit) {
    val date = runCatching {
        Instant.ofEpochMilli(summary.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }.getOrDefault("unknown date")
    AlertDialog(
        onDismissRequest = { if (!isRestoring) onDismiss() },
        title = { Text("Restore backup?") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("Backup from $date")
                Text(
                    "${plural(summary.coastCount, "language")} · ${plural(summary.islandCount, "topic")} · " +
                        plural(summary.cardCount, "card"),
                    color = TextSecondary
                )
                if (summary.streakCount > 0) Text("${summary.streakCount} day streak", color = TextSecondary)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "This replaces all languages, cards and settings in the app. Your API keys stay as they are.",
                    color = CoralText
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onRestore, enabled = !isRestoring, colors = ButtonDefaults.textButtonColors(contentColor = CoralText)) {
                Text(if (isRestoring) "Restoring…" else "Restore", style = MaterialTheme.typography.labelMedium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isRestoring, colors = ButtonDefaults.textButtonColors(contentColor = TextPrimary)) {
                Text("Cancel", style = MaterialTheme.typography.labelMedium)
            }
        }
    )
}
