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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import net.newpipe.app.composable.ChoiceDialogFilterField
import net.newpipe.app.composable.FocusIconButton
import net.newpipe.app.composable.PreferenceRow
import net.newpipe.app.composable.SwitchPreference
import net.newpipe.app.composable.TopAppBar
import net.newpipe.app.composable.requestInitialFocus
import net.newpipe.app.navigation.LocalNavigator
import net.newpipe.app.navigation.Navigator
import net.newpipe.app.platform.UpdateActions
import net.newpipe.app.preferences.UpdatePreferences.DEFAULT_UPDATE_APP
import net.newpipe.app.preview.ThemePreviewProvider
import net.newpipe.app.theme.spaceLarge
import net.newpipe.app.theme.spaceSmall
import net.newpipe.app.viewmodel.settings.UpdateSettingsViewModel
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.check_for_updates
import newpipe.shared.generated.resources.checking_updates_toast
import newpipe.shared.generated.resources.filter_no_matches
import newpipe.shared.generated.resources.ic_search
import newpipe.shared.generated.resources.manual_update_description
import newpipe.shared.generated.resources.search
import newpipe.shared.generated.resources.settings_category_updates_title
import newpipe.shared.generated.resources.updates_setting_description
import newpipe.shared.generated.resources.updates_setting_title
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun UpdateSettingsScreen(
    navigator: Navigator = LocalNavigator.current,
    viewModel: UpdateSettingsViewModel = koinViewModel(),
    updateActions: UpdateActions = koinInject()
) {
    val updateChecksEnabled by viewModel.updateChecksEnabled.collectAsStateWithLifecycle()

    UpdateSettingsScreenContent(
        updateChecksEnabled = updateChecksEnabled,
        onUpdateChecksEnabledChange = viewModel::setUpdateChecksEnabled,
        onCheckForUpdates = updateActions::checkForUpdates,
        onNavigateUp = { navigator.navigateUp() }
    )
}

@Composable
fun UpdateSettingsScreenContent(
    updateChecksEnabled: Boolean = DEFAULT_UPDATE_APP,
    onUpdateChecksEnabledChange: (Boolean) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onNavigateUp: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val checkingUpdatesText = stringResource(Res.string.checking_updates_toast)

    // FlipPipe: the search button toggles a filter field above the
    // rows, narrowing them by title as you type on the keypad instead
    // of D-pad scrolling through every Updates setting. Toggling it
    // off clears the query.
    var filterShown by rememberSaveable { mutableStateOf(false) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    val rowTitles = listOf(
        stringResource(Res.string.updates_setting_title),
        stringResource(Res.string.check_for_updates)
    )
    val anyRowMatches = rowTitles.any { title ->
        matchesUpdateSetting(title, filterQuery)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.settings_category_updates_title),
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
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(WindowInsets.navigationBars.asPaddingValues())
        ) {
            if (filterShown) {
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
            if (filterShown && filterQuery.isNotBlank() && !anyRowMatches) {
                Text(
                    text = stringResource(Res.string.filter_no_matches),
                    modifier = Modifier.padding(
                        horizontal = spaceLarge,
                        vertical = spaceSmall
                    )
                )
            }
            if (matchesUpdateSetting(
                    stringResource(Res.string.updates_setting_title),
                    filterQuery
                )
            ) {
                SwitchPreference(
                    modifier = Modifier.requestInitialFocus(),
                    title = stringResource(Res.string.updates_setting_title),
                    summary = stringResource(Res.string.updates_setting_description),
                    checked = updateChecksEnabled,
                    onCheckedChange = onUpdateChecksEnabledChange
                )
            }
            if (matchesUpdateSetting(
                    stringResource(Res.string.check_for_updates),
                    filterQuery
                )
            ) {
                PreferenceRow(
                    title = stringResource(Res.string.check_for_updates),
                    summary = stringResource(Res.string.manual_update_description),
                    onClick = {
                        scope.launch { snackbarHostState.showSnackbar(checkingUpdatesText) }
                        onCheckForUpdates()
                    }
                )
            }
        }
    }
}

/**
 * FlipPipe: whether an Updates settings row titled [title] matches
 * the filter [query], case-insensitively; every row when the query
 * is blank.
 */
internal fun matchesUpdateSetting(title: String, query: String): Boolean {
    val trimmed = query.trim()
    return trimmed.isEmpty() || title.contains(trimmed, ignoreCase = true)
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun UpdateSettingsScreenPreview() {
    UpdateSettingsScreenContent()
}
