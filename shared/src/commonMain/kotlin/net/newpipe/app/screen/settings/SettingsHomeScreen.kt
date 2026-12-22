/*
* SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
* SPDX-License-Identifier: GPL-3.0-or-later
*/

package net.newpipe.app.screen.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.newpipe.app.composable.ChoiceDialogFilterField
import net.newpipe.app.composable.FocusIconButton
import net.newpipe.app.composable.PreferenceRow
import net.newpipe.app.composable.TopAppBar
import net.newpipe.app.composable.requestInitialFocus
import net.newpipe.app.navigation.LocalNavigator
import net.newpipe.app.navigation.Navigator
import net.newpipe.app.preview.ThemePreviewProvider
import net.newpipe.app.screen.settings.model.SettingsCategory
import net.newpipe.app.screen.settings.model.SettingsCategoryType
import net.newpipe.app.theme.spaceLarge
import net.newpipe.app.theme.spaceSmall
import net.newpipe.app.viewmodel.settings.SettingsViewModel
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.filter_no_matches
import newpipe.shared.generated.resources.ic_search
import newpipe.shared.generated.resources.search
import newpipe.shared.generated.resources.settings
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SettingsHomeScreen(
    navigator: Navigator = LocalNavigator.current,
    viewModel: SettingsViewModel = koinViewModel()
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()

    SettingsHomeScreenContent(
        categories = categories.map { type ->
            SettingsCategory(
                title = type.title,
                icon = type.icon,
                onClick = { navigator.navigateTo(type.destination) }
            )
        },
        onNavigateUp = { navigator.navigateUp() }
    )
}

@Composable
fun SettingsHomeScreenContent(
    categories: List<SettingsCategory> = SettingsCategoryType.entries.map { type ->
        SettingsCategory(title = type.title, icon = type.icon)
    },
    onNavigateUp: () -> Unit = {},
    onSearchClick: () -> Unit = {}
) {
    // FlipPipe: the search button used to do nothing; it now toggles a
    // filter field above the categories, narrowing them by typing on
    // the keypad instead of D-pad scrolling. Toggling it off clears it.
    var filterShown by rememberSaveable { mutableStateOf(false) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    val titles = categories.map { category -> stringResource(category.title) }
    val shownCategories = if (filterShown) {
        filterSettingsCategories(categories, titles, filterQuery)
    } else {
        categories
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.settings),
                onNavigateUp = onNavigateUp,
                actions = {
                    FocusIconButton(
                        onClick = {
                            filterShown = !filterShown
                            if (!filterShown) {
                                filterQuery = ""
                            }
                            onSearchClick()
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            contentPadding = WindowInsets.navigationBars.asPaddingValues()
        ) {
            if (filterShown) {
                item(key = "settings_home_filter") {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = spaceLarge,
                            vertical = spaceSmall
                        )
                    ) {
                        ChoiceDialogFilterField(
                            query = filterQuery,
                            onQueryChange = { filterQuery = it }
                        )
                    }
                }
            }
            if (shownCategories.isEmpty() && filterQuery.isNotBlank()) {
                item(key = "settings_home_filter_no_matches") {
                    Text(
                        text = stringResource(Res.string.filter_no_matches),
                        modifier = Modifier.padding(
                            horizontal = spaceLarge,
                            vertical = spaceSmall
                        )
                    )
                }
            }
            itemsIndexed(items = shownCategories) { index, category ->
                PreferenceRow(
                    modifier = Modifier.requestInitialFocus(index == 0),
                    title = stringResource(category.title),
                    icon = painterResource(category.icon),
                    onClick = category.onClick
                )
            }
        }
    }
}

/**
 * FlipPipe: the categories whose title in [titles] (parallel to
 * [categories]) matches [query], case-insensitively; every category
 * when the query is blank.
 */
internal fun filterSettingsCategories(
    categories: List<SettingsCategory>,
    titles: List<String>,
    query: String
): List<SettingsCategory> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
        return categories
    }
    return categories.filterIndexed { index, _ ->
        titles.getOrNull(index)?.contains(trimmed, ignoreCase = true) == true
    }
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun SettingsHomeScreenPreview() {
    SettingsHomeScreenContent()
}
