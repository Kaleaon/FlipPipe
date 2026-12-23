/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import net.newpipe.app.composable.ChoiceDialogFilterField
import net.newpipe.app.composable.FocusFloatingActionButton
import net.newpipe.app.composable.FocusIconButton
import net.newpipe.app.composable.FocusTextButton
import net.newpipe.app.composable.ForceKeyboardEffect
import net.newpipe.app.composable.ReorderMenuButton
import net.newpipe.app.composable.ReorderableDismissibleRow
import net.newpipe.app.composable.ReorderableItem
import net.newpipe.app.composable.RestoreDefaultsDialog
import net.newpipe.app.composable.TopAppBar
import net.newpipe.app.composable.rememberReorderableListState
import net.newpipe.app.composable.requestInitialFocus
import net.newpipe.app.model.PeertubeInstance
import net.newpipe.app.navigation.LocalNavigator
import net.newpipe.app.navigation.Navigator
import net.newpipe.app.preferences.PeertubePreferences.DEFAULT_INSTANCE
import net.newpipe.app.preferences.PeertubePreferences.INSTANCE_LIST_URL
import net.newpipe.app.preview.ThemePreviewProvider
import net.newpipe.app.screen.settings.model.PeertubeInstanceMessage
import net.newpipe.app.viewmodel.settings.PeertubeInstanceSettingsViewModel
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.cancel
import newpipe.shared.generated.resources.filter_no_matches
import newpipe.shared.generated.resources.ic_add
import newpipe.shared.generated.resources.ic_drag_handle
import newpipe.shared.generated.resources.ic_placeholder_peertube
import newpipe.shared.generated.resources.ic_search
import newpipe.shared.generated.resources.ic_settings_backup_restore
import newpipe.shared.generated.resources.ok
import newpipe.shared.generated.resources.peertube_instance_add_exists
import newpipe.shared.generated.resources.peertube_instance_add_fail
import newpipe.shared.generated.resources.peertube_instance_add_help
import newpipe.shared.generated.resources.peertube_instance_add_https_only
import newpipe.shared.generated.resources.peertube_instance_add_title
import newpipe.shared.generated.resources.peertube_instance_url_help
import newpipe.shared.generated.resources.peertube_instance_url_title
import newpipe.shared.generated.resources.restore_defaults
import newpipe.shared.generated.resources.search
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private const val HELP_KEY = "help"
private const val INSTANCE_CONTENT_TYPE = "instance"
private const val FILTER_KEY = "filter"
private const val EMPTY_FILTER_KEY = "empty_filter"

@Composable
fun PeertubeInstanceSettingsScreen(
    navigator: Navigator = LocalNavigator.current,
    viewModel: PeertubeInstanceSettingsViewModel = koinViewModel()
) {
    val instances by viewModel.instances.collectAsStateWithLifecycle()
    val selectedInstance by viewModel.selectedInstance.collectAsStateWithLifecycle()
    val isAdding by viewModel.isAdding.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    PeertubeInstanceSettingsScreenContent(
        instances = instances,
        selectedUrl = selectedInstance.url,
        isAdding = isAdding,
        message = message,
        onSelect = viewModel::select,
        onAdd = viewModel::add,
        onRemove = viewModel::remove,
        onMove = viewModel::move,
        onRestoreDefaults = viewModel::restoreDefaults,
        onMessageShown = viewModel::onMessageShown,
        onNavigateUp = { navigator.navigateUp() }
    )
}

@Composable
fun PeertubeInstanceSettingsScreenContent(
    instances: List<PeertubeInstance> = listOf(DEFAULT_INSTANCE),
    selectedUrl: String = DEFAULT_INSTANCE.url,
    isAdding: Boolean = false,
    message: PeertubeInstanceMessage? = null,
    onSelect: (PeertubeInstance) -> Unit = {},
    onAdd: (String) -> Unit = {},
    onRemove: (PeertubeInstance) -> Unit = {},
    onMove: (fromUrl: String, toUrl: String) -> Unit = { _, _ -> },
    onRestoreDefaults: () -> Unit = {},
    onMessageShown: () -> Unit = {},
    onNavigateUp: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    // FlipPipe: the instance list can be long; a search button toggles
    // a filter field above it, narrowing it by name or URL by typing
    // on the keypad instead of D-pad scrolling through every instance.
    // Toggling it off clears the query. Menu move up/down is disabled
    // while filtering, like drag reorder on other lists, so a move
    // never jumps over hidden instances.
    var filterShown by rememberSaveable { mutableStateOf(false) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    val shownInstances = filterInstances(instances, filterQuery)
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var showRestoreDialog by rememberSaveable { mutableStateOf(false) }
    // Instance rows are keyed by URL, so the keys handed back are always strings
    val reorderState = rememberReorderableListState(
        onMove = { fromKey, toKey -> onMove(fromKey as String, toKey as String) }
    )

    val messageText = message?.let { pending ->
        when (pending) {
            PeertubeInstanceMessage.HTTPS_ONLY -> {
                stringResource(Res.string.peertube_instance_add_https_only)
            }

            PeertubeInstanceMessage.ALREADY_EXISTS -> {
                stringResource(Res.string.peertube_instance_add_exists)
            }

            PeertubeInstanceMessage.ADD_FAILED -> {
                stringResource(Res.string.peertube_instance_add_fail)
            }
        }
    }

    LaunchedEffect(message) {
        if (messageText == null) {
            return@LaunchedEffect
        }
        // Showing the snackbar from the surrounding scope instead of this effect, so that marking
        // the message as seen below cannot cancel it by restarting the effect
        scope.launch { snackbarHostState.showSnackbar(messageText) }
        onMessageShown()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.peertube_instance_url_title),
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
                    FocusIconButton(onClick = { showRestoreDialog = true }, enabled = !isAdding) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_settings_backup_restore),
                            contentDescription = stringResource(Res.string.restore_defaults)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (!isAdding) {
                FocusFloatingActionButton(onClick = { showAddDialog = true }) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_add),
                        contentDescription = stringResource(Res.string.peertube_instance_add_title)
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = reorderState.lazyListState,
                contentPadding = WindowInsets.navigationBars.asPaddingValues()
            ) {
                item(key = HELP_KEY) {
                    PeertubeInstanceHelp()
                }

                if (filterShown) {
                    item(key = FILTER_KEY) {
                        ChoiceDialogFilterField(
                            query = filterQuery,
                            onQueryChange = { filterQuery = it }
                        )
                    }
                }

                if (filterShown && shownInstances.isEmpty() && filterQuery.isNotBlank()) {
                    item(key = EMPTY_FILTER_KEY) {
                        Text(
                            text = stringResource(Res.string.filter_no_matches),
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                itemsIndexed(
                    items = shownInstances,
                    key = { _, instance -> instance.url },
                    contentType = { _, _ -> INSTANCE_CONTENT_TYPE }
                ) { index, instance ->
                    ReorderableItem(state = reorderState, key = instance.url) { handleModifier ->
                        PeertubeInstanceRow(
                            instance = instance,
                            selected = instance.url == selectedUrl,
                            onSelect = { onSelect(instance) },
                            onRemove = { onRemove(instance) },
                            // FlipPipe: key equivalents of the drag handle
                            // and swipe-to-dismiss (see the row's Menu popup)
                            canMoveUp = filterQuery.isBlank() && index > 0,
                            canMoveDown = filterQuery.isBlank() &&
                                index < shownInstances.lastIndex,
                            onMoveUp = { onMove(instance.url, shownInstances[index - 1].url) },
                            onMoveDown = { onMove(instance.url, shownInstances[index + 1].url) },
                            onMoveToStart = if (filterQuery.isBlank() && index > 1) {
                                { onMove(instance.url, shownInstances.first().url) }
                            } else {
                                null
                            },
                            onMoveToEnd = if (filterQuery.isBlank() &&
                                index < shownInstances.lastIndex - 1
                            ) {
                                { onMove(instance.url, shownInstances.last().url) }
                            } else {
                                null
                            },
                            handleModifier = handleModifier,
                            // FlipPipe: first row takes D-pad focus on open
                            modifier = Modifier.requestInitialFocus(index == 0)
                        )
                    }
                }
            }

            if (isAdding) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                        // FlipPipe: block touches while adding, but never
                        // take D-pad focus invisibly
                        .focusProperties { canFocus = false }
                        .clickable(onClick = {})
                ) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
            }
        }
    }

    if (showAddDialog) {
        AddInstanceDialog(
            onAdd = { url ->
                showAddDialog = false
                onAdd(url)
            },
            onDismiss = { showAddDialog = false }
        )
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
private fun PeertubeInstanceHelp() {
    val text = stringResource(Res.string.peertube_instance_url_help, INSTANCE_LIST_URL)
    val linkColor = MaterialTheme.colorScheme.primary
    // Only the URL is a link, like the legacy autoLink text
    val linkedText = remember(text, linkColor) {
        buildAnnotatedString {
            append(text)
            val start = text.indexOf(INSTANCE_LIST_URL)
            if (start >= 0) {
                addLink(
                    LinkAnnotation.Url(
                        url = INSTANCE_LIST_URL,
                        styles = TextLinkStyles(
                            style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
                        )
                    ),
                    start,
                    start + INSTANCE_LIST_URL.length
                )
            }
        }
    }

    Text(
        text = linkedText,
        modifier = Modifier.padding(16.dp),
        style = MaterialTheme.typography.bodyMedium
    )
}

@Composable
private fun PeertubeInstanceRow(
    instance: PeertubeInstance,
    selected: Boolean,
    onSelect: () -> Unit,
    onRemove: () -> Unit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    handleModifier: Modifier,
    modifier: Modifier = Modifier,
    onMoveToStart: (() -> Unit)? = null,
    onMoveToEnd: (() -> Unit)? = null
) {
    var showMenu by remember { mutableStateOf(false) }
    val hasActions = canMoveUp || canMoveDown || !selected

    ReorderableDismissibleRow(
        canMoveUp = canMoveUp,
        canMoveDown = canMoveDown,
        onMoveUp = onMoveUp,
        onMoveDown = onMoveDown,
        onRemove = onRemove,
        onMoveToStart = onMoveToStart,
        onMoveToEnd = onMoveToEnd,
        modifier = modifier,
        // The selected instance can't be removed, so it can't be swiped away either
        canRemove = !selected,
        interactionModifier = { interactionSource, _ ->
            selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onSelect
            )
        },
        leadingContent = {
            Image(
                painter = painterResource(Res.drawable.ic_placeholder_peertube),
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
        },
        headlineContent = {
            Text(text = instance.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(text = instance.url, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected, onClick = null)
                ReorderMenuButton(
                    expanded = showMenu,
                    onOpenMenu = { showMenu = true },
                    onDismissRequest = { showMenu = false },
                    canMoveUp = canMoveUp,
                    canMoveDown = canMoveDown,
                    onMoveUp = onMoveUp,
                    onMoveDown = onMoveDown,
                    onMoveToStart = onMoveToStart,
                    onMoveToEnd = onMoveToEnd,
                    canRemove = !selected,
                    onRemove = onRemove
                )
                Icon(
                    painter = painterResource(Res.drawable.ic_drag_handle),
                    contentDescription = null,
                    modifier = handleModifier.padding(start = 8.dp)
                )
            }
        },
        onOpenMenu = {
            if (hasActions) {
                showMenu = true
            }
        }
    )
}

@Composable
private fun AddInstanceDialog(
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val textFieldState = rememberTextFieldState()
    val focusRequester = remember { FocusRequester() }
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
    // FlipPipe: implicit IME shows are suppressed on a flip phone
    // keypad, so force the keypad IME up or only digits type.
    // Gating on focus also re-summons it when D-pad focus returns
    // to the field from OK/Cancel.
    if (isFocused) {
        ForceKeyboardEffect()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Image(
                painter = painterResource(Res.drawable.ic_placeholder_peertube),
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
        },
        title = { Text(text = stringResource(Res.string.peertube_instance_add_title)) },
        text = {
            // TODO: Replace with OutlinedTextField once the runtime crash is fixed in the library
            BasicTextField(
                state = textFieldState,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                interactionSource = interactionSource,
                decorator = { innerTextField ->
                    // Drawn by hand because material3 1.11.0-alpha07 text fields crash with foundation 1.12
                    Box(
                        modifier = Modifier
                            .border(
                                width = if (isFocused) 2.dp else 1.dp,
                                color = if (isFocused) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                shape = MaterialTheme.shapes.extraSmall
                            )
                            .padding(16.dp)
                    ) {
                        if (textFieldState.text.isEmpty()) {
                            Text(
                                text = stringResource(Res.string.peertube_instance_add_help),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        innerTextField()
                    }
                }
            )
        },
        confirmButton = {
            FocusTextButton(onClick = { onAdd(textFieldState.text.toString()) }) {
                Text(text = stringResource(Res.string.ok))
            }
        },
        dismissButton = {
            FocusTextButton(onClick = onDismiss) {
                Text(text = stringResource(Res.string.cancel))
            }
        }
    )
}

/**
 * FlipPipe: the instances matching [query] by name or URL,
 * case-insensitively; every instance when the query is blank.
 */
internal fun filterInstances(
    instances: List<PeertubeInstance>,
    query: String
): List<PeertubeInstance> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) {
        return instances
    }
    return instances.filter { instance ->
        instance.name.contains(trimmed, ignoreCase = true) ||
            instance.url.contains(trimmed, ignoreCase = true)
    }
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun PeertubeInstanceSettingsScreenPreview() {
    PeertubeInstanceSettingsScreenContent(
        instances = listOf(
            DEFAULT_INSTANCE,
            PeertubeInstance(name = "Tilvids", url = "https://tilvids.com"),
            PeertubeInstance(name = "Action Éducative", url = "https://tube-action-educative.apps.education.fr/"),
            PeertubeInstance(name = "Random Instance with a very long name", url = "https://example.com")
        )
    )
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun PeertubeInstanceSettingsScreenAddingPreview() {
    PeertubeInstanceSettingsScreenContent(
        isAdding = true,
        instances = listOf(
            DEFAULT_INSTANCE,
            PeertubeInstance(name = "Tilvids", url = "https://tilvids.com"),
            PeertubeInstance(name = "Action Éducative", url = "https://tube-action-educative.apps.education.fr/"),
            PeertubeInstance(name = "Random Instance with a very long name", url = "https://example.com"),
            PeertubeInstance(name = "PeerTube Instance", url = "https://i-love-peertu.be"),
            PeertubeInstance(name = "NewPipe Media", url = "https://media.assassinate-you.net")
        )
    )
}
