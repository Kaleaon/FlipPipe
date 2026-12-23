/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import net.newpipe.app.composable.CHOICE_FILTER_THRESHOLD
import net.newpipe.app.composable.ChoiceDialogFilterField
import net.newpipe.app.composable.FocusFloatingActionButton
import net.newpipe.app.composable.FocusIconButton
import net.newpipe.app.composable.FocusTextButton
import net.newpipe.app.composable.ReorderableDismissibleRow
import net.newpipe.app.composable.ReorderableItem
import net.newpipe.app.composable.RestoreDefaultsDialog
import net.newpipe.app.composable.TopAppBar
import net.newpipe.app.composable.focusHighlight
import net.newpipe.app.composable.rememberReorderableListState
import net.newpipe.app.composable.requestInitialFocus
import net.newpipe.app.model.FeedGroupInfo
import net.newpipe.app.model.MainPageTab
import net.newpipe.app.model.SavedPlaylist
import net.newpipe.app.model.StreamingServiceInfo
import net.newpipe.app.model.SubscribedChannel
import net.newpipe.app.model.toMainPageTab
import net.newpipe.app.navigation.LocalNavigator
import net.newpipe.app.navigation.Navigator
import net.newpipe.app.preferences.MainPageTabsPreferences.DEFAULT_TABS
import net.newpipe.app.preview.ThemePreviewProvider
import net.newpipe.app.resources.feedGroupIcon
import net.newpipe.app.resources.kioskName
import net.newpipe.app.resources.serviceIcon
import net.newpipe.app.screen.settings.model.MainPageTabEntry
import net.newpipe.app.screen.settings.model.MainPageTabType
import net.newpipe.app.viewmodel.settings.MainPageContentSettingsViewModel
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.cancel
import newpipe.shared.generated.resources.filter_no_matches
import newpipe.shared.generated.resources.ic_add
import newpipe.shared.generated.resources.ic_drag_handle
import newpipe.shared.generated.resources.ic_search
import newpipe.shared.generated.resources.ic_settings_backup_restore
import newpipe.shared.generated.resources.main_page_content
import newpipe.shared.generated.resources.main_page_content_swipe_remove
import newpipe.shared.generated.resources.no_channel_subscribed_yet
import newpipe.shared.generated.resources.no_feed_group_created_yet
import newpipe.shared.generated.resources.no_playlist_bookmarked_yet
import newpipe.shared.generated.resources.placeholder_person
import newpipe.shared.generated.resources.placeholder_thumbnail_playlist
import newpipe.shared.generated.resources.restore_defaults
import newpipe.shared.generated.resources.saved_tabs_invalid_json
import newpipe.shared.generated.resources.search
import newpipe.shared.generated.resources.select_a_channel
import newpipe.shared.generated.resources.select_a_feed_group
import newpipe.shared.generated.resources.select_a_kiosk
import newpipe.shared.generated.resources.select_a_playlist
import newpipe.shared.generated.resources.tab_choose
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private const val HELP_KEY = "help"
private const val TAB_CONTENT_TYPE = "tab"
private const val FILTER_TOGGLE_KEY = "filter_toggle"
private const val FILTER_KEY = "filter"
private const val EMPTY_FILTER_KEY = "empty_filter"

@Composable
fun MainPageContentSettingsScreen(
    navigator: Navigator = LocalNavigator.current,
    viewModel: MainPageContentSettingsViewModel = koinViewModel()
) {
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val savedTabsInvalid by viewModel.savedTabsInvalid.collectAsStateWithLifecycle()
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val feedGroups by viewModel.feedGroups.collectAsStateWithLifecycle()

    MainPageContentSettingsScreenContent(
        tabs = tabs,
        services = viewModel.services,
        defaultKioskId = viewModel.defaultKioskId,
        feedGroupIconIds = viewModel.feedGroupIconIds,
        channels = channels,
        playlists = playlists,
        feedGroups = feedGroups,
        savedTabsInvalid = savedTabsInvalid,
        onAdd = viewModel::add,
        onRemove = viewModel::remove,
        onMove = viewModel::move,
        onRestoreDefaults = viewModel::restoreDefaults,
        onSavedTabsInvalidShown = viewModel::onSavedTabsInvalidShown,
        onNavigateUp = { navigator.navigateUp() }
    )
}

@Composable
fun MainPageContentSettingsScreenContent(
    tabs: List<MainPageTabEntry> = DEFAULT_TABS.mapIndexed { index, tab -> MainPageTabEntry(index.toLong(), tab) },
    services: List<StreamingServiceInfo> = emptyList(),
    defaultKioskId: String? = null,
    feedGroupIconIds: Map<Int, Int> = emptyMap(),
    channels: List<SubscribedChannel>? = emptyList(),
    playlists: List<SavedPlaylist>? = emptyList(),
    feedGroups: List<FeedGroupInfo>? = emptyList(),
    savedTabsInvalid: Boolean = false,
    onAdd: (MainPageTab) -> Unit = {},
    onRemove: (key: Long) -> Unit = {},
    onMove: (fromKey: Long, toKey: Long) -> Unit = { _, _ -> },
    onRestoreDefaults: () -> Unit = {},
    onSavedTabsInvalidShown: () -> Unit = {},
    onNavigateUp: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var openPicker by rememberSaveable { mutableStateOf<MainPageTabType?>(null) }
    var showRestoreDialog by rememberSaveable { mutableStateOf(false) }
    val reorderState = rememberReorderableListState(
        onMove = { fromKey, toKey -> onMove(fromKey as Long, toKey as Long) }
    )
    val savedTabsInvalidText = stringResource(Res.string.saved_tabs_invalid_json)

    LaunchedEffect(savedTabsInvalid) {
        if (!savedTabsInvalid) {
            return@LaunchedEffect
        }
        scope.launch { snackbarHostState.showSnackbar(savedTabsInvalidText) }
        onSavedTabsInvalidShown()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.main_page_content),
                onNavigateUp = onNavigateUp,
                actions = {
                    FocusIconButton(onClick = { showRestoreDialog = true }) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_settings_backup_restore),
                            contentDescription = stringResource(Res.string.restore_defaults)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FocusFloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(
                    painter = painterResource(Res.drawable.ic_add),
                    contentDescription = stringResource(Res.string.tab_choose)
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            state = reorderState.lazyListState,
            contentPadding = WindowInsets.navigationBars.asPaddingValues()
        ) {
            item(key = HELP_KEY) {
                Text(
                    text = stringResource(Res.string.main_page_content_swipe_remove),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }

            itemsIndexed(
                items = tabs,
                key = { _, entry -> entry.key },
                contentType = { _, _ -> TAB_CONTENT_TYPE }
            ) { index, entry ->
                ReorderableItem(state = reorderState, key = entry.key) { handleModifier ->
                    MainPageTabRow(
                        title = entry.tab.title(services),
                        icon = entry.tab.icon(defaultKioskId, feedGroupIconIds),
                        // A single tab has nowhere to go, like the legacy screen
                        handleModifier = if (tabs.size > 1) handleModifier else Modifier,
                        canMoveUp = index > 0,
                        canMoveDown = index < tabs.lastIndex,
                        onMoveUp = { onMove(entry.key, tabs[index - 1].key) },
                        onMoveDown = { onMove(entry.key, tabs[index + 1].key) },
                        onMoveToStart = if (index > 1) {
                            { onMove(entry.key, tabs.first().key) }
                        } else {
                            null
                        },
                        onMoveToEnd = if (index < tabs.lastIndex - 1) {
                            { onMove(entry.key, tabs.last().key) }
                        } else {
                            null
                        },
                        onRemove = { onRemove(entry.key) },
                        modifier = Modifier.requestInitialFocus(index == 0)
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        val availableTypes = remember(tabs) { MainPageTabType.available(tabs.map { entry -> entry.tab }) }
        PickerDialog(
            title = stringResource(Res.string.tab_choose),
            options = availableTypes,
            key = { type -> type.name },
            label = { type -> type.name },
            onDismiss = { showAddDialog = false }
        ) { type, modifier ->
            DialogRow(
                modifier = modifier,
                icon = type.icon(),
                title = type.title(),
                onClick = {
                    showAddDialog = false
                    val tab = type.simpleTab
                    if (tab != null) onAdd(tab) else openPicker = type
                }
            )
        }
    }

    val onPicked: (MainPageTab) -> Unit = { tab ->
        openPicker = null
        onAdd(tab)
    }
    val closePicker = { openPicker = null }
    when (openPicker) {
        MainPageTabType.KIOSK -> KioskPickerDialog(services = services, onSelect = onPicked, onDismiss = closePicker)
        MainPageTabType.CHANNEL -> ChannelPickerDialog(channels = channels, onSelect = onPicked, onDismiss = closePicker)
        MainPageTabType.PLAYLIST -> PlaylistPickerDialog(playlists = playlists, onSelect = onPicked, onDismiss = closePicker)
        MainPageTabType.FEED_GROUP -> FeedGroupPickerDialog(feedGroups = feedGroups, onSelect = onPicked, onDismiss = closePicker)
        else -> Unit
    }

    if (showRestoreDialog) {
        RestoreDefaultsDialog(
            onConfirm = {
                showRestoreDialog = false
                onRestoreDefaults()
            },
            onDismiss = { showRestoreDialog = false }
        )
    }
}

@Composable
private fun MainPageTabRow(
    title: String,
    icon: DrawableResource,
    @Suppress("ModifierParameter")
    handleModifier: Modifier,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    onMoveToStart: (() -> Unit)? = null,
    onMoveToEnd: (() -> Unit)? = null
) {
    ReorderableDismissibleRow(
        canMoveUp = canMoveUp,
        canMoveDown = canMoveDown,
        onMoveUp = onMoveUp,
        onMoveDown = onMoveDown,
        onRemove = onRemove,
        onMoveToStart = onMoveToStart,
        onMoveToEnd = onMoveToEnd,
        modifier = modifier,
        leadingContent = {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
        },
        headlineContent = {
            Text(text = title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            Icon(
                painter = painterResource(Res.drawable.ic_drag_handle),
                contentDescription = null,
                modifier = handleModifier
            )
        }
    )
}

@Composable
private fun KioskPickerDialog(
    services: List<StreamingServiceInfo>,
    onSelect: (MainPageTab) -> Unit,
    onDismiss: () -> Unit
) {
    val kiosks = remember(services) {
        services.flatMap { service -> service.kioskIds.map { kioskId -> service to kioskId } }
    }
    PickerDialog(
        title = stringResource(Res.string.select_a_kiosk),
        options = kiosks,
        key = { (service, kioskId) -> "${service.serviceId}/$kioskId" },
        label = { (service, kioskId) -> "${service.name}/$kioskId" },
        onDismiss = onDismiss
    ) { (service, kioskId), modifier ->
        DialogRow(
            modifier = modifier,
            icon = serviceIcon(service.serviceId),
            title = "${service.name}/${kioskName(kioskId)}",
            onClick = { onSelect(MainPageTab.Kiosk(service.serviceId, kioskId)) }
        )
    }
}

@Composable
private fun ChannelPickerDialog(
    channels: List<SubscribedChannel>?,
    onSelect: (MainPageTab) -> Unit,
    onDismiss: () -> Unit
) {
    PickerDialog(
        title = stringResource(Res.string.select_a_channel),
        options = channels,
        key = { channel -> "${channel.serviceId}/${channel.url}" },
        label = { channel -> channel.name },
        emptyText = stringResource(Res.string.no_channel_subscribed_yet),
        onDismiss = onDismiss
    ) { channel, modifier ->
        ThumbnailDialogRow(
            modifier = modifier,
            thumbnailUrl = channel.avatarUrl,
            placeholder = Res.drawable.placeholder_person,
            imageModifier = Modifier
                .size(42.dp)
                .clip(CircleShape),
            contentScale = ContentScale.Crop,
            title = channel.name,
            maxLines = 1,
            onClick = { onSelect(MainPageTab.Channel(channel.serviceId, channel.url, channel.name)) }
        )
    }
}

@Composable
private fun PlaylistPickerDialog(
    playlists: List<SavedPlaylist>?,
    onSelect: (MainPageTab) -> Unit,
    onDismiss: () -> Unit
) {
    PickerDialog(
        title = stringResource(Res.string.select_a_playlist),
        options = playlists,
        key = { playlist ->
            when (playlist) {
                is SavedPlaylist.Local -> "local/${playlist.playlistId}"
                is SavedPlaylist.Remote -> "remote/${playlist.serviceId}/${playlist.url}"
            }
        },
        label = { playlist -> playlist.name },
        emptyText = stringResource(Res.string.no_playlist_bookmarked_yet),
        onDismiss = onDismiss
    ) { playlist, modifier ->
        ThumbnailDialogRow(
            modifier = modifier,
            thumbnailUrl = playlist.thumbnailUrl,
            placeholder = Res.drawable.placeholder_thumbnail_playlist,
            imageModifier = Modifier.size(width = 90.dp, height = 50.dp),
            contentScale = ContentScale.Fit,
            title = playlist.name,
            maxLines = 2,
            onClick = { onSelect(playlist.toMainPageTab()) }
        )
    }
}

@Composable
private fun FeedGroupPickerDialog(
    feedGroups: List<FeedGroupInfo>?,
    onSelect: (MainPageTab) -> Unit,
    onDismiss: () -> Unit
) {
    PickerDialog(
        title = stringResource(Res.string.select_a_feed_group),
        options = feedGroups,
        key = { group -> group.groupId },
        label = { group -> group.name },
        emptyText = stringResource(Res.string.no_feed_group_created_yet),
        onDismiss = onDismiss
    ) { group, modifier ->
        DialogRow(
            modifier = modifier,
            icon = feedGroupIcon(group.iconId),
            title = group.name,
            onClick = { onSelect(MainPageTab.FeedGroup(group.groupId, group.name, group.iconRes)) }
        )
    }
}

@Composable
private fun <T> PickerDialog(
    title: String,
    options: List<T>?,
    key: (T) -> Any,
    label: (T) -> String,
    onDismiss: () -> Unit,
    emptyText: String = "",
    optionContent: @Composable (T, Modifier) -> Unit
) {
    // FlipPipe: a long picker list (channels, playlists) narrows by
    // typing on the keypad instead of D-pad scrolling through it all.
    // A search button toggles the filter field, so it no longer always
    // takes the top of the dialog; toggling it off clears the query.
    var filterShown by rememberSaveable { mutableStateOf(false) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            when {
                options == null -> Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                options.isEmpty() -> Text(text = emptyText)

                else -> {
                    val shownOptions = filterPickerOptions(options, filterQuery, label)
                    LazyColumn {
                        if (options.size > CHOICE_FILTER_THRESHOLD) {
                            item(key = FILTER_TOGGLE_KEY) {
                                FocusTextButton(
                                    onClick = {
                                        filterShown = !filterShown
                                        if (!filterShown) {
                                            filterQuery = ""
                                        }
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(Res.drawable.ic_search),
                                        contentDescription = null
                                    )
                                    Text(
                                        text = stringResource(Res.string.search),
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }

                            if (filterShown) {
                                item(key = FILTER_KEY) {
                                    ChoiceDialogFilterField(
                                        query = filterQuery,
                                        onQueryChange = { filterQuery = it }
                                    )
                                }
                            }
                        }

                        if (filterShown && shownOptions.isEmpty()) {
                            item(key = EMPTY_FILTER_KEY) {
                                Text(
                                    text = stringResource(Res.string.filter_no_matches),
                                    modifier = Modifier.padding(16.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        // FlipPipe: the first option takes D-pad focus when
                        // the picker opens, instead of leaving focus nowhere
                        itemsIndexed(
                            items = shownOptions,
                            key = { _, option -> key(option) }
                        ) { index, option ->
                            optionContent(option, Modifier.requestInitialFocus(index == 0))
                        }
                    }
                }
            }
        },
        confirmButton = {
            FocusTextButton(onClick = onDismiss) {
                Text(text = stringResource(Res.string.cancel))
            }
        }
    )
}

@Composable
private fun DialogRow(
    icon: DrawableResource,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // FlipPipe: visible D-pad focus on picker rows
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .focusHighlight(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(24.dp)
        )
        Text(text = title, modifier = Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun ThumbnailDialogRow(
    thumbnailUrl: String?,
    placeholder: DrawableResource,
    @Suppress("ModifierParameter")
    imageModifier: Modifier,
    contentScale: ContentScale,
    title: String,
    maxLines: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // FlipPipe: visible D-pad focus on picker rows
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .focusHighlight(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val placeholderPainter = painterResource(placeholder)
        AsyncImage(
            model = thumbnailUrl,
            contentDescription = null,
            modifier = imageModifier,
            placeholder = placeholderPainter,
            error = placeholderPainter,
            fallback = placeholderPainter,
            contentScale = contentScale
        )
        Text(
            text = title,
            modifier = Modifier.padding(start = 8.dp),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * FlipPipe: the picker options whose label matches [query],
 * case-insensitively; every option when the query is blank.
 */
internal fun <T> filterPickerOptions(
    options: List<T>,
    query: String,
    label: (T) -> String
): List<T> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
        return options
    }
    return options.filter { option -> label(option).contains(trimmed, ignoreCase = true) }
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun MainPageContentSettingsScreenPreview() {
    MainPageContentSettingsScreenContent(
        tabs = listOf(
            MainPageTab.DefaultKiosk,
            MainPageTab.Kiosk(serviceId = 0, kioskId = "Trending"),
            MainPageTab.Channel(serviceId = 0, url = "https://example.com", name = "NewPipe"),
            MainPageTab.LocalPlaylist(playlistId = 1, name = "Music"),
            MainPageTab.FeedGroup(groupId = 1, name = "News", iconRes = null)
        ).mapIndexed { index, tab -> MainPageTabEntry(index.toLong(), tab) },
        services = listOf(StreamingServiceInfo(serviceId = 0, name = "YouTube", kioskIds = listOf("Trending")))
    )
}
