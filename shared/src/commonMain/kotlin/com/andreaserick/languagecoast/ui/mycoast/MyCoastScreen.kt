package com.andreaserick.languagecoast.ui.mycoast

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.key
import com.andreaserick.languagecoast.ui.components.ReadingColumn
import com.andreaserick.languagecoast.ui.components.TwoColumns
import com.andreaserick.languagecoast.ui.components.isTwoColumn
import com.andreaserick.languagecoast.ui.components.CombProgress
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import com.andreaserick.languagecoast.ui.theme.OnSunlit
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Sailing
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.andreaserick.languagecoast.ui.components.LocalReducedMotion
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andreaserick.languagecoast.data.CoastSummary
import com.andreaserick.languagecoast.data.Rank
import com.andreaserick.languagecoast.data.rankProgress
import com.andreaserick.languagecoast.ui.components.RankMedal
import com.andreaserick.languagecoast.data.Languages
import com.andreaserick.languagecoast.ui.components.ButtonHeight
import com.andreaserick.languagecoast.ui.components.CoastButton
import com.andreaserick.languagecoast.ui.components.CoastSecondaryButton
import com.andreaserick.languagecoast.ui.components.ContentCard
import com.andreaserick.languagecoast.ui.components.EmptyState
import com.andreaserick.languagecoast.ui.components.IconTile
import com.andreaserick.languagecoast.ui.components.LanguagePickerDialog
import com.andreaserick.languagecoast.ui.components.LocalUndoMessenger
import com.andreaserick.languagecoast.ui.components.Pill
import com.andreaserick.languagecoast.ui.components.ScreenHeader
import com.andreaserick.languagecoast.ui.components.ScreenMargin
import com.andreaserick.languagecoast.ui.components.dayOfWeekName
import com.andreaserick.languagecoast.ui.components.lastStudiedLabel
import com.andreaserick.languagecoast.ui.components.plural
import com.andreaserick.languagecoast.ui.theme.CoralText
import com.andreaserick.languagecoast.ui.theme.Seafoam
import com.andreaserick.languagecoast.ui.theme.StreakToday
import com.andreaserick.languagecoast.ui.theme.SurfBlue
import com.andreaserick.languagecoast.ui.theme.SurfaceRaised
import com.andreaserick.languagecoast.ui.theme.Sunlit
import com.andreaserick.languagecoast.ui.theme.SunlitText
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary
import kotlinx.datetime.DateTimeUnit
import com.andreaserick.languagecoast.data.RouteLevel
import com.andreaserick.languagecoast.ui.theme.SurfaceSelected
import com.andreaserick.languagecoast.ui.components.TileEmoji
import com.andreaserick.languagecoast.ui.components.TooltipIconButton
import kotlin.math.roundToInt
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.koin.compose.viewmodel.koinViewModel

/**
 * The "My Coasts" screen. Shows the study streak and one card per coast (language being studied).
 *
 * @param onCoastClick Called with the coast ID and display name when a coast is tapped.
 * @param onSearchClick Called when the search icon is tapped.
 * @param onLeakyClick Opens a session with the leaky words.
 * @param onRecapClick Opens the month's recap.
 */
@Composable
fun MyCoastScreen(
    onCoastClick: (Int, String) -> Unit,
    onSearchClick: () -> Unit,
    onLeakyClick: () -> Unit = {},
    onRecapClick: () -> Unit = {},
    viewModel: MyCoastViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val undoMessenger = LocalUndoMessenger.current
    // With reduced motion, cards jump to their new place instead of sliding and fading there.
    val reducedMotion = LocalReducedMotion.current

    // Saved, so turning or unfolding the phone doesn't close an open dialog.
    var showNewCoastDialog by rememberSaveable { mutableStateOf(false) }
    // The coast the user asked to delete, until they confirm or back out.
    var pendingDeleteId by rememberSaveable { mutableStateOf<Int?>(null) }

    uiState.coasts.firstOrNull { it.coast.coastId == pendingDeleteId }?.let { summary ->
        DeleteCoastDialog(
            summary = summary,
            onConfirm = {
                pendingDeleteId = null
                viewModel.deleteCoast(summary.coast) { deleted ->
                    undoMessenger.show("${summary.coast.displayName} deleted") { viewModel.restore(deleted) }
                }
            },
            onDismiss = { pendingDeleteId = null }
        )
    }

    if (showNewCoastDialog) {
        LanguagePickerDialog(
            title = "Add a language",
            subtitle = "Which language do you want to study?",
            languages = uiState.availableLanguages,
            onPick = { language ->
                viewModel.addCoast(language.name)
                showNewCoastDialog = false
            },
            onDismiss = { showNewCoastDialog = false }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        val totalCards = uiState.coasts.sumOf { it.cardCount }
        // Reviews only: cards never studied wait for the daily sessions, they aren't "due" to the user.
        val totalDue = uiState.coasts.sumOf { it.reviewCount }
        ScreenHeader(
            title = "Languages",
            subtitle = if (totalCards > 0) "${plural(totalCards, "card")} · $totalDue due today" else null,
            actions = {
                // The recap has nothing to show before any card; search is always there and says so itself.
                if (uiState.coasts.any { it.cardCount > 0 }) {
                    TextButton(onClick = onRecapClick) {
                        Text("This month", style = MaterialTheme.typography.labelMedium, color = SunlitText, maxLines = 1, softWrap = false)
                    }
                }
                TooltipIconButton(icon = Icons.Default.Search, label = "Search cards", onClick = onSearchClick)
            }
        )

        var showRanks by rememberSaveable { mutableStateOf(false) }
        if (showRanks) {
            RankSheet(streak = uiState.streakCount, bestStreak = uiState.bestStreak, onDismiss = { showRanks = false })
        }
        val streakCard: @Composable () -> Unit = {
            StreakCard(
                streakCount = uiState.streakCount,
                bestStreak = uiState.bestStreak,
                studyDays = uiState.studyDays,
                today = uiState.today,
                weeklyGoal = uiState.weeklyGoal,
                islandsThisWeek = uiState.islandsThisWeek,
                freezeUsedOn = uiState.freezeUsedOn,
                onRanksClick = { showRanks = true }
            )
        }
        val addLanguageButton: @Composable (Modifier) -> Unit = { modifier ->
            CoastSecondaryButton(
                onClick = { showNewCoastDialog = true },
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(min = ButtonHeight)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text("Add a language")
            }
        }

        when {
            // Show nothing while loading to avoid flashing the empty state.
            uiState.isLoading -> Unit
            uiState.coasts.isEmpty() -> ReadingColumn {
                EmptyState(
                    icon = Icons.Default.Sailing,
                    title = "No languages yet",
                    body = "Add the language you want to learn, and its topics fill up as you go.",
                    action = {
                        CoastButton(
                            onClick = { showNewCoastDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ButtonHeight)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                            Text("Add a language")
                        }
                    }
                )
            }
            // On a tablet on its side the week stands on the left and the languages in a column to its right,
            // so that one language doesn't leave half the screen empty. There are only ever a few of them.
            isTwoColumn() -> Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = ScreenMargin, end = ScreenMargin, top = 12.dp, bottom = 24.dp)
            ) {
                TwoColumns(spacing = 12.dp, first = {
                    streakCard()
                    if (uiState.leakyCount > 0) LeakyCard(count = uiState.leakyCount, onClick = onLeakyClick)
                }, second = {
                    val today = uiState.today
                    if (today != null) {
                        uiState.coasts.forEach { summary ->
                            key(summary.coast.coastId) {
                                CoastCard(
                                    summary = summary,
                                    level = uiState.levels[summary.coast.coastId],
                                    today = today,
                                    onClick = { onCoastClick(summary.coast.coastId, summary.coast.displayName) },
                                    onDeleteClick = { pendingDeleteId = summary.coast.coastId }
                                )
                            }
                        }
                    }
                    if (uiState.availableLanguages.isNotEmpty()) addLanguageButton(Modifier)
                })
            }
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, top = 12.dp, bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "streak") { streakCard() }
                if (uiState.leakyCount > 0) {
                    item(key = "leaky") {
                        LeakyCard(count = uiState.leakyCount, onClick = onLeakyClick, modifier = itemMotion(reducedMotion))
                    }
                }
                items(uiState.coasts, key = { it.coast.coastId }) { summary ->
                    CoastCard(
                        summary = summary,
                        level = uiState.levels[summary.coast.coastId],
                        today = uiState.today ?: return@items,
                        onClick = { onCoastClick(summary.coast.coastId, summary.coast.displayName) },
                        // A whole coast isn't deleted on one tap: the dialog above asks first, and Undo follows as before.
                        onDeleteClick = { pendingDeleteId = summary.coast.coastId },
                        modifier = itemMotion(reducedMotion)
                    )
                }
                if (uiState.availableLanguages.isNotEmpty()) {
                    item(key = "new-coast") { addLanguageButton(itemMotion(reducedMotion)) }
                }
            }
        }
    }
}

/** How a list item moves, fades in and fades out; not at all with [reducedMotion]. */
private fun LazyItemScope.itemMotion(reducedMotion: Boolean): Modifier =
    if (reducedMotion) Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
    else Modifier.animateItem()

/**
 * Asks before a whole coast is deleted. A coast can hold months of progress, and the Undo that follows is
 * only there for a few seconds; cards and small islands keep their one-tap delete.
 */
@Composable
private fun DeleteCoastDialog(summary: CoastSummary, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete ${summary.coast.displayName}?") },
        text = {
            Text(
                if (summary.cardCount == 0) "It has no cards yet."
                else "Its ${plural(summary.islandCount, "topic")} and ${plural(summary.cardCount, "card")} will be removed, with your progress on them."
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = CoralText, style = MaterialTheme.typography.labelMedium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
            }
        }
    )
}

/**
 * The user's daily study streak and the rank it has earned, with a bar for each day of the current week, and
 * how the weekly island goal is going.
 *
 * @param streakCount The current number of consecutive study days.
 * @param bestStreak The longest streak ever reached, which sets the rank.
 * @param onRanksClick Opens every rank; null leaves the card without a tap.
 * @param studyDays Days with a completed study session.
 * @param freezeUsedOn A day this week that a streak freeze covered, to say so.
 */
@Composable
fun StreakCard(
    streakCount: Int,
    studyDays: Set<LocalDate>,
    today: LocalDate?,
    modifier: Modifier = Modifier,
    bestStreak: Int = streakCount,
    weeklyGoal: Int = 0,
    islandsThisWeek: Int = 0,
    freezeUsedOn: LocalDate? = null,
    onRanksClick: (() -> Unit)? = null
) {
    val rank = rankProgress(streakCount, bestStreak)
    val earned = rank.earned
    val next = rank.next
    ContentCard(modifier = modifier, onClick = onRanksClick, onClickLabel = "see every rank") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RankMedal(rank = earned ?: Rank.Spark, size = 76.dp, locked = earned == null)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (streakCount > 0) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "$streakCount",
                            style = MaterialTheme.typography.headlineMedium,
                            color = SunlitText
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "day streak",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                } else {
                    Text("Start your streak today", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = when {
                        earned == null -> "Finish today's session to earn your first rank, Spark."
                        next == null -> "${earned.title}, the highest rank."
                        streakCount == 0 -> "${earned.title} · Finish today's session to start a new streak."
                        else -> "${earned.title} · ${plural(rank.daysToGo, "day")} to ${next.title}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }
        if (earned != null && next != null && streakCount > 0) {
            Spacer(modifier = Modifier.height(12.dp))
            // The secondary progress colour separates the streak from today’s work.
            CombProgress(progress = rank.progress, height = 6.dp, fill = SurfBlue)
        }
        if (today != null) {
            Spacer(modifier = Modifier.height(14.dp))
            StudyWeek(studyDays = studyDays, today = today, frozen = freezeUsedOn)
        }
        if (weeklyGoal > 0) {
            Spacer(modifier = Modifier.height(14.dp))
            val reached = islandsThisWeek >= weeklyGoal
            CombProgress(progress = islandsThisWeek.toFloat() / weeklyGoal, bars = 30, height = 6.dp, fill = SurfBlue)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = buildString {
                    append(if (reached) "Weekly goal reached: " else "Weekly goal: ")
                    append("$islandsThisWeek of ${plural(weeklyGoal, "topic")}")
                    if (freezeUsedOn != null) append(" · Missed ${dayOfWeekName(freezeUsedOn.dayOfWeek, narrow = false)}, streak kept")
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

/** The cards that keep slipping away, with a session that goes over just those. */
@Composable
private fun LeakyCard(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ContentCard(onClick = onClick, onClickLabel = "study them", modifier = modifier, padding = PaddingValues(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Default.WaterDrop,
                    contentDescription = null,
                    tint = SurfBlue,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Words you keep forgetting", style = MaterialTheme.typography.titleMedium)
                Text(
                    (if (count == 1) "1 leaky card keeps" else "$count leaky cards keep") + " slipping away. A short session plugs the leaks.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Pill("Study")
        }
    }
}

/** One stamp for each day, with a ring around today. */
@Composable
private fun StudyWeek(studyDays: Set<LocalDate>, today: LocalDate, frozen: LocalDate? = null) {
    val monday = today.minus(today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        (0 until 7).map { monday.plus(it, DateTimeUnit.DAY) }.forEach { day ->
            val studied = day in studyDays
            val dayName = dayOfWeekName(day.dayOfWeek, narrow = false)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "$dayName: ${if (studied) "studied" else if (day == frozen) "streak frozen" else "not studied"}"
                    }
            ) {
                Text(
                    text = dayOfWeekName(day.dayOfWeek, narrow = true),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (day == today) FontWeight.ExtraBold else FontWeight.Bold,
                    color = if (day == today) TextPrimary else TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(32.dp)
                        .then(if (day == today) Modifier.border(2.dp, Sunlit, CircleShape) else Modifier)
                        .padding(4.dp)
                        .background(
                            when {
                                studied -> Sunlit
                                day == frozen -> StreakToday
                                else -> SurfaceRaised
                            },
                            CircleShape
                        )
                ) {
                    if (studied) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = OnSunlit, modifier = Modifier.size(16.dp))
                    } else if (day == frozen) {
                        Text("❄", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/**
 * A card for one coast: its flag and name (with the native name), how many cards are due, the level the
 * user is on there with how far they are, and how much of the coast was explored in the last week. Deleting is in its ⋮ menu.
 */
@Composable
fun CoastCard(
    summary: CoastSummary,
    level: RouteLevel?,
    today: LocalDate,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coast = summary.coast
    val language = Languages.byName(coast.language)
    val nativeName = language?.nativeName?.takeIf { it != coast.language }
    // The islands are counted on the line under the progress bar, or here if there is no bar yet.
    val counts = if (summary.islandCount > 0) plural(summary.cardCount, "card") else plural(summary.islandCount, "topic")

    ContentCard(
        onClick = onClick,
        onClickLabel = "open",
        modifier = modifier,
        padding = PaddingValues(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile {
                if (language != null) {
                    TileEmoji(language.flag)
                } else {
                    // A language the app no longer offers: its first letters stand in for a flag.
                    Text(coast.language.take(2).uppercase(), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(coast.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = listOfNotNull(nativeName, counts).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            if (summary.reviewCount > 0) {
                Spacer(modifier = Modifier.width(8.dp))
                Pill("${summary.reviewCount} due")
            }
            CoastMenu(coastName = coast.displayName, onDelete = onDeleteClick)
        }
        if (level != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 12.dp, end = 12.dp)) {
                // The level is a status, not something to tap, so it stays out of the accent.
                Pill(level.level.shortLabel, container = SurfaceSelected, content = TextPrimary)
                Spacer(modifier = Modifier.width(10.dp))
                CombProgress(progress = level.progress, bars = 20, height = 10.dp, modifier = Modifier.weight(1f))
                Spacer(modifier = Modifier.width(10.dp))
                Text("${(level.progress * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
        }
        if (summary.islandCount > 0) {
            Spacer(modifier = Modifier.height(12.dp))
            CombProgress(
                progress = summary.islandsStudiedRecently.toFloat() / summary.islandCount,
                bars = 30,
                height = 4.dp,
                modifier = Modifier.padding(end = 12.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "${summary.islandsStudiedRecently} of ${plural(summary.islandCount, "topic")} this week · " +
                    lastStudiedLabel(summary.lastStudied, today),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(end = 12.dp)
            )
        }
    }
}

/** The ⋮ menu of a coast card. Delete lives here so it can't be hit on the way to opening the coast. */
@Composable
private fun CoastMenu(coastName: String, onDelete: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Options for $coastName", tint = TextSecondary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                // Coral, like every destructive action, so it doesn't read as a neutral option.
                text = { Text("Delete language", color = CoralText) },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = CoralText) },
                onClick = {
                    expanded = false
                    onDelete()
                }
            )
        }
    }
}
