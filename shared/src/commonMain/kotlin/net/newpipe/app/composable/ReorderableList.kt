/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.composable

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ListItem
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.move_down
import newpipe.shared.generated.resources.move_up
import newpipe.shared.generated.resources.remove
import org.jetbrains.compose.resources.stringResource

private const val DRAGGED_ITEM_Z_INDEX = 1f

@Stable
class ReorderableListState internal constructor(
    val lazyListState: LazyListState,
    private val onMove: (fromKey: Any, toKey: Any) -> Unit
) {
    var draggingKey by mutableStateOf<Any?>(null)
        private set

    var dragOffset by mutableFloatStateOf(0f)
        private set

    internal fun onDragStart(key: Any) {
        draggingKey = key
        dragOffset = 0f
    }

    internal fun onDrag(delta: Float) {
        val key = draggingKey ?: return
        dragOffset += delta

        val visibleItems = lazyListState.layoutInfo.visibleItemsInfo
        val dragged = visibleItems.firstOrNull { item -> item.key == key } ?: return
        val middle = dragged.offset + dragOffset + dragged.size / 2f
        val target = visibleItems.firstOrNull { item ->
            item.key != key &&
                item.contentType == dragged.contentType &&
                middle >= item.offset &&
                middle <= item.offset + item.size
        } ?: return

        // The dragged item is laid out at the target's place next, so keep it under the finger
        dragOffset += dragged.offset - target.offset
        onMove(key, target.key)
    }

    internal fun onDragEnd() {
        draggingKey = null
        dragOffset = 0f
    }
}

@Composable
fun rememberReorderableListState(
    onMove: (fromKey: Any, toKey: Any) -> Unit,
    lazyListState: LazyListState = rememberLazyListState()
): ReorderableListState {
    val currentOnMove by rememberUpdatedState(onMove)
    return remember(lazyListState) {
        ReorderableListState(lazyListState) { fromKey, toKey -> currentOnMove(fromKey, toKey) }
    }
}

/**
 * Wraps one item of a reorderable list. [content] gets the modifier to put on the drag handle.
 */
@Composable
fun LazyItemScope.ReorderableItem(
    state: ReorderableListState,
    key: Any,
    modifier: Modifier = Modifier,
    content: @Composable (handleModifier: Modifier) -> Unit
) {
    val itemModifier = if (state.draggingKey == key) {
        Modifier
            .zIndex(DRAGGED_ITEM_Z_INDEX)
            .graphicsLayer { translationY = state.dragOffset }
    } else {
        Modifier.animateItem()
    }

    Box(modifier = modifier.then(itemModifier)) {
        content(
            Modifier.pointerInput(state, key) {
                detectVerticalDragGestures(
                    onDragStart = { state.onDragStart(key) },
                    onDragEnd = state::onDragEnd,
                    onDragCancel = state::onDragEnd,
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        state.onDrag(dragAmount)
                    }
                )
            }
        )
    }
}

/**
 * A row in a reorderable list with swipe-to-remove, D-pad focus highlight,
 * `Key.Menu` move/remove popup, and `Key.Backspace` quick removal.
 */
@Composable
fun ReorderableDismissibleRow(
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    canRemove: Boolean = true,
    interactionModifier: Modifier.(
        interactionSource: MutableInteractionSource,
        openMenu: () -> Unit
    ) -> Modifier = { interactionSource, openMenu ->
        clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = openMenu
        )
    },
    leadingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val dismissState = rememberSwipeToDismissBoxState()
    // FlipPipe: reordering was drag-handle-only and removal swipe-only, so
    // neither worked from a D-pad. The Menu key on a focused row opens the
    // same move/remove actions as a popup, and Del removes directly when
    // removal is allowed. Focus is shown with a container background, since
    // the ripple is touch-only.
    var showMenu by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    LaunchedEffect(dismissState.currentValue) {
        if (canRemove && dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
            onRemove()
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {},
        gesturesEnabled = canRemove
    ) {
        Box {
            ListItem(
                modifier = modifier
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) {
                            false
                        } else if (event.key == Key.Menu) {
                            showMenu = true
                            true
                        } else if (event.key == Key.Backspace && canRemove) {
                            onRemove()
                            true
                        } else {
                            false
                        }
                    }
                    .focusHighlight(interactionSource)
                    .interactionModifier(interactionSource) { showMenu = true },
                leadingContent = leadingContent,
                headlineContent = headlineContent,
                supportingContent = supportingContent,
                trailingContent = trailingContent
            )
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                if (canMoveUp) {
                    FocusDropdownMenuItem(
                        text = { Text(text = stringResource(Res.string.move_up)) },
                        onClick = {
                            showMenu = false
                            onMoveUp()
                        }
                    )
                }
                if (canMoveDown) {
                    FocusDropdownMenuItem(
                        text = { Text(text = stringResource(Res.string.move_down)) },
                        onClick = {
                            showMenu = false
                            onMoveDown()
                        }
                    )
                }
                if (canRemove) {
                    FocusDropdownMenuItem(
                        text = { Text(text = stringResource(Res.string.remove)) },
                        onClick = {
                            showMenu = false
                            onRemove()
                        }
                    )
                }
            }
        }
    }
}
