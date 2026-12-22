/*
* SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
* SPDX-License-Identifier: GPL-3.0-or-later
*/

package net.newpipe.app.screen.settings

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.newpipe.app.composable.FocusIconButton
import net.newpipe.app.composable.PreferenceRow
import net.newpipe.app.composable.TopAppBar
import net.newpipe.app.composable.requestInitialFocus
import net.newpipe.app.navigation.Destination
import net.newpipe.app.navigation.LocalNavigator
import net.newpipe.app.navigation.Navigator
import net.newpipe.app.preview.ThemePreviewProvider
import net.newpipe.app.screen.settings.model.SettingsCategory
import net.newpipe.app.screen.settings.model.SettingsCategoryType
import net.newpipe.app.viewmodel.settings.SettingsViewModel
import newpipe.shared.generated.resources.Res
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
        onNavigateUp = { navigator.navigateUp() },
        onSearchClick = { navigator.navigateTo(Destination.SettingsSearch) }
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
    // FlipPipe: the search button opens the upstream settings search
    // across every setting (it replaced the FlipPipe category filter
    // here); FocusIconButton keeps it D-pad reachable with a visible
    // focus highlight, and the first category takes initial focus.
    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.settings),
                onNavigateUp = onNavigateUp,
                actions = {
                    FocusIconButton(onClick = onSearchClick) {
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
            items(items = categories) { category ->
                PreferenceRow(
                    modifier = Modifier.requestInitialFocus(category == categories.firstOrNull()),
                    title = stringResource(category.title),
                    icon = painterResource(category.icon),
                    onClick = category.onClick
                )
            }
        }
    }
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun SettingsHomeScreenPreview() {
    SettingsHomeScreenContent()
}
