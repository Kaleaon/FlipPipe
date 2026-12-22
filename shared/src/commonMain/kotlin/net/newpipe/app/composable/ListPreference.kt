/*
* SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
* SPDX-License-Identifier: GPL-3.0-or-later
*/

package net.newpipe.app.composable

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.dp
import net.newpipe.app.preview.ThemePreviewProvider
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.cancel
import newpipe.shared.generated.resources.filter_hint
import newpipe.shared.generated.resources.filter_no_matches
import org.jetbrains.compose.resources.stringResource

private const val DISABLED_ALPHA = 0.38f

// FlipPipe: choice dialogs longer than this get a filter field at the
// top, so a long list (language, country) can be narrowed by typing
// on the keypad instead of D-pad scrolling through every entry.
internal const val CHOICE_FILTER_THRESHOLD = 12

/**
 * FlipPipe: the entries whose title matches [query], case-insensitively;
 * every entry when the query is blank.
 */
internal fun filterChoiceEntries(
    entries: List<ListPreferenceEntry>,
    query: String
): List<ListPreferenceEntry> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
        return entries
    }
    return entries.filter { entry -> entry.title.contains(trimmed, ignoreCase = true) }
}

/**
 * FlipPipe: filter field shown at the top of a long choice dialog.
 * D-pad Down from the field lands on the first match below it.
 */
@Composable
internal fun ChoiceDialogFilterField(
    query: String,
    onQueryChange: (String) -> Unit
) {
    var isFieldFocused by remember { mutableStateOf(false) }
    if (isFieldFocused) {
        // FlipPipe: implicit IME shows are suppressed on a flip phone
        // keypad, so force the keypad IME up or only digits type
        ForceKeyboardEffect()
    }
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFieldFocused = it.isFocused }
            .border(
                width = if (isFieldFocused) 2.dp else 0.dp,
                color = if (isFieldFocused) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.Transparent
                },
                shape = RoundedCornerShape(4.dp)
            ),
        placeholder = { Text(text = stringResource(Res.string.filter_hint)) },
        singleLine = true
    )
}

/**
 * A selectable option in a [ListPreference]: a stored [value] and its displayed [title].
 */
data class ListPreferenceEntry(val value: String, val title: String)

/**
 * A preference row that opens a single-choice dialog, mirroring AndroidX ListPreference.
 *
 * @param title Title text of the preference and of the dialog
 * @param entries Selectable options
 * @param selectedValue Currently stored value
 * @param onValueSelected Called with the chosen value
 * @param modifier Modifier applied to the row
 * @param summary Secondary line; when null, the selected entry's title is shown
 * @param enabled Whether the row can be opened
 */
@Composable
fun ListPreference(
    title: String,
    entries: List<ListPreferenceEntry>,
    selectedValue: String,
    onValueSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true
) {
    var showDialog by remember { mutableStateOf(false) }
    val effectiveSummary = summary ?: entries.firstOrNull { it.value == selectedValue }?.title

    val interactionSource = remember { MutableInteractionSource() }
    ListItem(
        modifier = modifier
            .preferenceHighlight(title, MaterialTheme.colorScheme.primary)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .focusHighlight(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled
            ) { showDialog = true },
        headlineContent = { Text(text = title) },
        supportingContent = effectiveSummary?.let { text -> { Text(text = text) } }
    )

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(text = title) },
            text = {
                // FlipPipe: long choice lists get a filter field; the
                // query lives inside the dialog branch, so it resets
                // every time the dialog opens.
                var filterQuery by remember { mutableStateOf("") }
                val shownEntries = filterChoiceEntries(entries, filterQuery)
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = entries
                        .indexOfFirst { it.value == selectedValue }
                        .coerceAtLeast(0)
                )
                Column {
                    if (entries.size > CHOICE_FILTER_THRESHOLD) {
                        ChoiceDialogFilterField(
                            query = filterQuery,
                            onQueryChange = { filterQuery = it }
                        )
                    }
                    if (shownEntries.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.filter_no_matches),
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .selectableGroup()
                    ) {
                        items(items = shownEntries, key = { entry -> entry.value }) { entry ->
                            val entryInteractionSource =
                                remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusHighlight(entryInteractionSource)
                                    .selectable(
                                        selected = entry.value == selectedValue,
                                        interactionSource = entryInteractionSource,
                                        indication = null,
                                        role = Role.RadioButton,
                                        onClick = {
                                            onValueSelected(entry.value)
                                            showDialog = false
                                        }
                                    )
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = entry.value == selectedValue,
                                    onClick = null
                                )
                                Text(
                                    text = entry.title,
                                    modifier = Modifier.padding(start = 16.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                FocusTextButton(onClick = { showDialog = false }) {
                    Text(text = stringResource(Res.string.cancel))
                }
            }
        )
    }
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun ListPreferencePreview() {
    ListPreference(
        title = "Theme",
        entries = listOf(
            ListPreferenceEntry("light_theme", "Light"),
            ListPreferenceEntry("dark_theme", "Dark")
        ),
        selectedValue = "dark_theme",
        onValueSelected = {}
    )
}
