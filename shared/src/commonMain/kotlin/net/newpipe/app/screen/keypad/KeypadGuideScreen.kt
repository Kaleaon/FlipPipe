/*
 * SPDX-FileCopyrightText: 2026 Kaleaon
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.keypad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import net.newpipe.app.composable.ChoiceDialogFilterField
import net.newpipe.app.composable.FocusIconButton
import net.newpipe.app.composable.TopAppBar
import net.newpipe.app.navigation.LocalNavigator
import net.newpipe.app.navigation.Navigator
import net.newpipe.app.preview.ThemePreviewProvider
import net.newpipe.app.theme.spaceLarge
import net.newpipe.app.theme.spaceSmall
import net.newpipe.app.theme.spaceXXSmall
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.filter_no_matches
import newpipe.shared.generated.resources.ic_search
import newpipe.shared.generated.resources.keypad_guide_title
import newpipe.shared.generated.resources.search
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun KeypadGuideScreen(navigator: Navigator = LocalNavigator.current) {
    KeypadGuideScreenContent(
        onNavigateUp = { navigator.navigateUp() }
    )
}

@Composable
fun KeypadGuideScreenContent(
    sections: List<KeypadSection> = KeypadGuideData.sections,
    onNavigateUp: () -> Unit = {}
) {
    // FlipPipe: the guide is long; a search button toggles a filter
    // field above it, narrowing it by typing on the keypad instead
    // of D-pad scrolling through every shortcut. Toggling it off
    // clears the query.
    var filterShown by rememberSaveable { mutableStateOf(false) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    val texts = mutableMapOf<String, String>()
    for (section in sections) {
        texts[section.id] = stringResource(section.titleRes)
        for (shortcut in section.shortcuts) {
            texts[shortcut.id] = stringResource(shortcut.keyRes) +
                " " + stringResource(shortcut.actionRes)
        }
    }
    val shownSections = filterKeypadSections(sections, texts, filterQuery)

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.keypad_guide_title),
                onNavigateUp = onNavigateUp,
                actions = {
                    FocusIconButton(
                        onClick = {
                            filterShown = !filterShown
                            if (!filterShown) {
                                filterQuery = ""
                            }
                        }
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_search),
                            contentDescription = stringResource(Res.string.search)
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        val navPadding = WindowInsets.navigationBars.asPaddingValues()
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            contentPadding = PaddingValues(
                top = spaceSmall,
                bottom = navPadding.calculateBottomPadding() + spaceSmall
            ),
            verticalArrangement = Arrangement.spacedBy(spaceXXSmall)
        ) {
            if (filterShown) {
                item(key = "keypad_filter") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spaceLarge)
                    ) {
                        ChoiceDialogFilterField(
                            query = filterQuery,
                            onQueryChange = { filterQuery = it }
                        )
                    }
                }
            }
            if (filterShown && shownSections.isEmpty() && filterQuery.isNotBlank()) {
                item(key = "keypad_filter_no_matches") {
                    Text(
                        text = stringResource(Res.string.filter_no_matches),
                        modifier = Modifier.padding(
                            horizontal = spaceLarge,
                            vertical = spaceSmall
                        )
                    )
                }
            }
            keypadGuideItems(
                sections = shownSections,
                requestFirstItemFocus = true
            )
        }
    }
}

/**
 * FlipPipe: the guide sections matching [query] by section title, key,
 * or action text in [texts] (keyed by section and shortcut id),
 * case-insensitively; every section when the query is blank. A section
 * whose title matches keeps all of its shortcuts.
 */
internal fun filterKeypadSections(
    sections: List<KeypadSection>,
    texts: Map<String, String>,
    query: String
): List<KeypadSection> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
        return sections
    }
    return sections.mapNotNull { section ->
        if (texts[section.id]?.contains(trimmed, ignoreCase = true) == true) {
            section
        } else {
            val matching = section.shortcuts.filter { shortcut ->
                texts[shortcut.id]?.contains(trimmed, ignoreCase = true) == true
            }
            if (matching.isEmpty()) {
                null
            } else {
                section.copy(shortcuts = matching)
            }
        }
    }
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun KeypadGuideScreenPreview() {
    KeypadGuideScreenContent()
}
