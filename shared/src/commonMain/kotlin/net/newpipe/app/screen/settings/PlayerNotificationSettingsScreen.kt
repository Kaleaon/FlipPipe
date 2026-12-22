/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import net.newpipe.app.composable.ChoiceDialogFilterField
import net.newpipe.app.composable.FocusIconButton
import net.newpipe.app.composable.NotificationActionSlot
import net.newpipe.app.composable.SwitchPreference
import net.newpipe.app.composable.TopAppBar
import net.newpipe.app.composable.requestInitialFocus
import net.newpipe.app.model.NotificationAction
import net.newpipe.app.navigation.LocalNavigator
import net.newpipe.app.navigation.Navigator
import net.newpipe.app.platform.NotificationActions
import net.newpipe.app.preferences.PlayerNotificationPreferences.DEFAULT_COLORIZE
import net.newpipe.app.preferences.PlayerNotificationPreferences.DEFAULT_COMPACT_SLOTS
import net.newpipe.app.preferences.PlayerNotificationPreferences.DEFAULT_SCALE_TO_SQUARE_IMAGE
import net.newpipe.app.preferences.PlayerNotificationPreferences.DEFAULT_SHOW_THUMBNAIL
import net.newpipe.app.preferences.PlayerNotificationPreferences.DEFAULT_SLOT_ACTIONS
import net.newpipe.app.preferences.PlayerNotificationPreferences.MAX_COMPACT_SLOTS
import net.newpipe.app.preferences.PlayerNotificationPreferences.SLOT_COUNT
import net.newpipe.app.preview.ThemePreviewProvider
import net.newpipe.app.theme.spaceLarge
import net.newpipe.app.theme.spaceSmall
import net.newpipe.app.viewmodel.settings.PlayerNotificationSettingsViewModel
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.filter_no_matches
import newpipe.shared.generated.resources.ic_search
import newpipe.shared.generated.resources.notification_action_0_title
import newpipe.shared.generated.resources.notification_action_1_title
import newpipe.shared.generated.resources.notification_action_2_title
import newpipe.shared.generated.resources.notification_action_3_title
import newpipe.shared.generated.resources.notification_action_4_title
import newpipe.shared.generated.resources.notification_actions_at_most_three
import newpipe.shared.generated.resources.notification_actions_summary
import newpipe.shared.generated.resources.notification_actions_summary_android13
import newpipe.shared.generated.resources.notification_colorize_summary
import newpipe.shared.generated.resources.notification_colorize_title
import newpipe.shared.generated.resources.notification_scale_to_square_image_summary
import newpipe.shared.generated.resources.notification_scale_to_square_image_title
import newpipe.shared.generated.resources.search
import newpipe.shared.generated.resources.settings_category_player_notification_title
import newpipe.shared.generated.resources.show_thumbnail_summary
import newpipe.shared.generated.resources.show_thumbnail_title
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private val SLOT_TITLES = listOf(
    Res.string.notification_action_0_title,
    Res.string.notification_action_1_title,
    Res.string.notification_action_2_title,
    Res.string.notification_action_3_title,
    Res.string.notification_action_4_title
)

// Play/pause, previous and next, which the system places in the first slots itself
private const val SYSTEM_MEDIA_CONTROL_SLOTS = 3

@Composable
fun PlayerNotificationSettingsScreen(
    navigator: Navigator = LocalNavigator.current,
    viewModel: PlayerNotificationSettingsViewModel = koinViewModel(),
    notificationActions: NotificationActions = koinInject()
) {
    val scaleToSquareImage by viewModel.scaleToSquareImage.collectAsStateWithLifecycle()
    val colorize by viewModel.colorize.collectAsStateWithLifecycle()
    val showThumbnail by viewModel.showThumbnail.collectAsStateWithLifecycle()
    val slotActions by viewModel.slotActions.collectAsStateWithLifecycle()
    val compactSlots by viewModel.compactSlots.collectAsStateWithLifecycle()

    PlayerNotificationSettingsScreenContent(
        scaleToSquareImage = scaleToSquareImage,
        colorize = colorize,
        showThumbnail = showThumbnail,
        slotActions = slotActions,
        compactSlots = compactSlots,
        hasSystemMediaControls = notificationActions.hasSystemMediaControls,
        onScaleToSquareImageChange = viewModel::setScaleToSquareImage,
        onColorizeChange = viewModel::setColorize,
        onShowThumbnailChange = viewModel::setShowThumbnail,
        onSlotActionChange = viewModel::setSlotAction,
        onCompactSlotToggle = viewModel::toggleCompactSlot,
        onNavigateUp = { navigator.navigateUp() }
    )
}

@Composable
fun PlayerNotificationSettingsScreenContent(
    scaleToSquareImage: Boolean = DEFAULT_SCALE_TO_SQUARE_IMAGE,
    colorize: Boolean = DEFAULT_COLORIZE,
    showThumbnail: Boolean = DEFAULT_SHOW_THUMBNAIL,
    slotActions: List<NotificationAction> = DEFAULT_SLOT_ACTIONS,
    compactSlots: Set<Int> = DEFAULT_COMPACT_SLOTS,
    hasSystemMediaControls: Boolean = false,
    onScaleToSquareImageChange: (Boolean) -> Unit = {},
    onColorizeChange: (Boolean) -> Unit = {},
    onShowThumbnailChange: (Boolean) -> Unit = {},
    onSlotActionChange: (slot: Int, action: NotificationAction) -> Unit = { _, _ -> },
    onCompactSlotToggle: (slot: Int) -> Unit = {},
    onNavigateUp: () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val atMostThreeText = stringResource(Res.string.notification_actions_at_most_three)
    val firstEditableSlot = if (hasSystemMediaControls) SYSTEM_MEDIA_CONTROL_SLOTS else 0
    val actionsSummary = if (hasSystemMediaControls) {
        Res.string.notification_actions_summary_android13
    } else {
        Res.string.notification_actions_summary
    }

    // FlipPipe: the search button toggles a filter field above the
    // rows, narrowing them by title as you type on the keypad instead
    // of D-pad scrolling through every Player notification setting.
    // Toggling it off clears the query. The action-slot summary shows
    // only while a slot under it matches.
    var filterShown by rememberSaveable { mutableStateOf(false) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    val switchTitles = listOf(
        stringResource(Res.string.notification_scale_to_square_image_title),
        stringResource(Res.string.notification_colorize_title),
        stringResource(Res.string.show_thumbnail_title)
    )
    val slotTitles = (firstEditableSlot until SLOT_COUNT).map { slot ->
        stringResource(SLOT_TITLES[slot])
    }
    val anySlotMatches = slotTitles.any { title ->
        matchesPlayerNotificationSetting(title, filterQuery)
    }
    val anyRowMatches = anySlotMatches || switchTitles.any { title ->
        matchesPlayerNotificationSetting(title, filterQuery)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.settings_category_player_notification_title),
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
            if (matchesPlayerNotificationSetting(
                    stringResource(Res.string.notification_scale_to_square_image_title),
                    filterQuery
                )
            ) {
                SwitchPreference(
                    modifier = Modifier.requestInitialFocus(),
                    title = stringResource(Res.string.notification_scale_to_square_image_title),
                    summary = stringResource(Res.string.notification_scale_to_square_image_summary),
                    checked = scaleToSquareImage,
                    onCheckedChange = onScaleToSquareImageChange
                )
            }
            if (matchesPlayerNotificationSetting(
                    stringResource(Res.string.notification_colorize_title),
                    filterQuery
                )
            ) {
                SwitchPreference(
                    title = stringResource(Res.string.notification_colorize_title),
                    summary = stringResource(Res.string.notification_colorize_summary),
                    checked = colorize,
                    onCheckedChange = onColorizeChange
                )
            }
            if (matchesPlayerNotificationSetting(
                    stringResource(Res.string.show_thumbnail_title),
                    filterQuery
                )
            ) {
                SwitchPreference(
                    title = stringResource(Res.string.show_thumbnail_title),
                    summary = stringResource(Res.string.show_thumbnail_summary),
                    checked = showThumbnail,
                    onCheckedChange = onShowThumbnailChange
                )
            }
            if (anySlotMatches) {
                HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
                Text(
                    text = stringResource(actionsSummary),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            for (slot in firstEditableSlot until SLOT_COUNT) {
                if (matchesPlayerNotificationSetting(
                        stringResource(SLOT_TITLES[slot]),
                        filterQuery
                    )
                ) {
                    NotificationActionSlot(
                        title = stringResource(SLOT_TITLES[slot]),
                        action = slotActions[slot],
                        onActionChange = { action -> onSlotActionChange(slot, action) },
                        compact = (slot in compactSlots).takeUnless { hasSystemMediaControls },
                        onCompactToggle = {
                            if (slot !in compactSlots && compactSlots.size >= MAX_COMPACT_SLOTS) {
                                scope.launch { snackbarHostState.showSnackbar(atMostThreeText) }
                            } else {
                                onCompactSlotToggle(slot)
                            }
                        }
                    )
                }
            }
        }
    }
}

/**
 * FlipPipe: whether a Player notification settings row titled
 * [title] matches the filter [query], case-insensitively; every row
 * when the query is blank.
 */
internal fun matchesPlayerNotificationSetting(title: String, query: String): Boolean {
    val trimmed = query.trim()
    return trimmed.isEmpty() || title.contains(trimmed, ignoreCase = true)
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun PlayerNotificationSettingsScreenPreview() {
    PlayerNotificationSettingsScreenContent()
}
