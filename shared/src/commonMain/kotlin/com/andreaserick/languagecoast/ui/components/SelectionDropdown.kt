package com.andreaserick.languagecoast.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.andreaserick.languagecoast.ui.theme.SunlitText
import com.andreaserick.languagecoast.ui.theme.SurfaceCard
import com.andreaserick.languagecoast.ui.theme.SurfaceRaised
import com.andreaserick.languagecoast.ui.theme.SurfaceSelected
import com.andreaserick.languagecoast.ui.theme.TextPrimary
import com.andreaserick.languagecoast.ui.theme.TextSecondary

/** Above this many options the field opens a dialog to search them in, rather than a menu of all of them. */
private const val SEARCH_ABOVE = 12

/** What can be typed to find an option; longer than any option's name. */
private const val QUERY_LIMIT = 80

/**
 * A field for picking one value from [options]. With a few options it opens a menu of them. With more (an
 * island picker on a coast with hundreds of topics, say) it opens a dialog like the language picker's: a
 * search field over a scrolling list sorted by name, which only lays out the rows on screen.
 *
 * @param options The values to choose from.
 * @param selected The currently selected value, or null if nothing is selected yet.
 * @param onSelected Called when the user picks a value.
 * @param optionLabel The text shown for an option.
 * @param label Optional label shown inside the field.
 */
@Composable
fun <T> SelectionDropdown(
    options: List<T>,
    selected: T?,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionLabel: (T) -> String = { it.toString() },
    label: String? = null
) {
    if (options.size > SEARCH_ABOVE) SearchablePickerField(options, selected, onSelected, modifier, optionLabel, label)
    else MenuPickerField(options, selected, onSelected, modifier, optionLabel, label)
}

/** [SelectionDropdown] with a few options: a read-only field with a menu of all of them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> MenuPickerField(
    options: List<T>,
    selected: T?,
    onSelected: (T) -> Unit,
    modifier: Modifier,
    optionLabel: (T) -> String,
    label: String?
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        CoastTextField(
            value = selected?.let(optionLabel) ?: "",
            onValueChange = {},
            readOnly = true,
            label = label?.let { { Text(it) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = SurfaceSelected
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                DropdownMenuItem(
                    text = {
                        Text(
                            optionLabel(option),
                            color = TextPrimary,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    trailingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = "Selected", tint = TextPrimary) }
                    } else null,
                    onClick = {
                        onSelected(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

/** [SelectionDropdown] with many options: a read-only field that opens [SearchablePickerDialog], as [LanguageField] does. */
@Composable
private fun <T> SearchablePickerField(
    options: List<T>,
    selected: T?,
    onSelected: (T) -> Unit,
    modifier: Modifier,
    optionLabel: (T) -> String,
    label: String?
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val selectedLabel = selected?.let(optionLabel) ?: ""

    // A read-only text field still consumes taps, so open the picker from its press interactions.
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { if (it is PressInteraction.Release) showPicker = true }
    }

    CoastTextField(
        value = selectedLabel,
        onValueChange = {},
        readOnly = true,
        label = label?.let { { Text(it) } },
        trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            // One stop for a screen reader, a switch or a keyboard, whose click on a read-only field would only take focus.
            .clearAndSetSemantics {
                role = Role.DropdownList
                contentDescription = if (label != null) "$label: $selectedLabel" else selectedLabel
                onClick(label = "Choose") {
                    showPicker = true
                    true
                }
            }
    )

    if (showPicker) {
        SearchablePickerDialog(
            title = label ?: "Choose",
            options = options,
            selected = selected,
            optionLabel = optionLabel,
            onPick = {
                onSelected(it)
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

/** A dialog with a search field over [options], sorted by name, laid out lazily however many there are. */
@Composable
private fun <T> SearchablePickerDialog(
    title: String,
    options: List<T>,
    selected: T?,
    optionLabel: (T) -> String,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    // By name from its first letter: a topic's label starts with its emoji, which would otherwise group topics by emoji.
    val sorted = remember(options) { options.sortedBy { option -> optionLabel(option).dropWhile { !it.isLetterOrDigit() }.lowercase() } }
    val results = remember(sorted, query) {
        val typed = query.trim()
        if (typed.isEmpty()) sorted else sorted.filter { optionLabel(it).contains(typed, ignoreCase = true) }
    }
    // Open scrolled to the current selection, with the row above it still visible as context.
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (sorted.indexOf(selected) - 1).coerceAtLeast(0))
    // Once something is typed, the best matches are at the top: start there rather than where the selection was.
    LaunchedEffect(query) { if (query.isNotEmpty()) listState.scrollToItem(0) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = SurfaceCard, contentColor = TextPrimary) {
            Column(modifier = Modifier.padding(top = 24.dp, bottom = 8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() }
                )
                CoastTextField(
                    value = query,
                    onValueChange = { query = it.take(QUERY_LIMIT) },
                    placeholder = { Text("Search") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, contentDescription = "Clear search") }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                        .semantics { contentDescription = "Search" }
                )
                HorizontalDivider(color = SurfaceRaised)
                // The list takes what is left, so with the keyboard open it is the list that shrinks and Cancel stays.
                Box(modifier = Modifier.weight(1f, fill = false).heightIn(min = 120.dp, max = 360.dp)) {
                    if (results.isEmpty()) {
                        Text(
                            text = "Nothing matches \"${query.trim()}\".",
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.align(Alignment.Center).padding(24.dp)
                        )
                    } else {
                        LazyColumn(state = listState) {
                            items(results) { option ->
                                val isSelected = option == selected
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(role = Role.Button) { onPick(option) }
                                        .padding(horizontal = 24.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = optionLabel(option),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Icon(Icons.Default.Check, contentDescription = "Selected", tint = SunlitText, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = SurfaceRaised)
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End).padding(end = 12.dp, top = 4.dp)) {
                    Text("Cancel", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
