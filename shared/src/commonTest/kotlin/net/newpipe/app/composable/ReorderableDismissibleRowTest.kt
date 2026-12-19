/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.composable

import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.move_down
import newpipe.shared.generated.resources.move_up
import newpipe.shared.generated.resources.remove
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class ReorderableDismissibleRowTest {

    @Test
    fun clickOpensMenuWithAvailableActions() = runComposeUiTest {
        var movedUp = false
        var movedDown = false
        var removed = false
        setContent {
            ReorderableDismissibleRow(
                canMoveUp = true,
                canMoveDown = true,
                onMoveUp = { movedUp = true },
                onMoveDown = { movedDown = true },
                onRemove = { removed = true },
                headlineContent = { Text("Item") }
            )
        }

        onNodeWithText("Item").performClick()
        onNodeWithText(getString(Res.string.move_up)).assertIsDisplayed().performClick()
        assertTrue(movedUp)

        onNodeWithText("Item").performClick()
        onNodeWithText(getString(Res.string.move_down)).assertIsDisplayed().performClick()
        assertTrue(movedDown)

        onNodeWithText("Item").performClick()
        onNodeWithText(getString(Res.string.remove)).assertIsDisplayed().performClick()
        assertTrue(removed)
    }

    @Test
    fun menuKeyOpensMenuAndRespectsCanMoveAndCanRemoveFlags() = runComposeUiTest {
        setContent {
            ReorderableDismissibleRow(
                canMoveUp = false,
                canMoveDown = true,
                canRemove = false,
                onMoveUp = {},
                onMoveDown = {},
                onRemove = {},
                headlineContent = { Text("Protected item") },
                modifier = Modifier.requestInitialFocus()
            )
        }

        onNodeWithText("Protected item").requestFocus()
        onNodeWithText("Protected item").performKeyInput { pressKey(Key.Menu) }

        onNodeWithText(getString(Res.string.move_up)).assertDoesNotExist()
        onNodeWithText(getString(Res.string.move_down)).assertIsDisplayed()
        onNodeWithText(getString(Res.string.remove)).assertDoesNotExist()
    }

    @Test
    fun backspaceRemovesRowWhenCanRemoveIsTrue() = runComposeUiTest {
        var removed = false
        setContent {
            ReorderableDismissibleRow(
                canMoveUp = false,
                canMoveDown = false,
                canRemove = true,
                onMoveUp = {},
                onMoveDown = {},
                onRemove = { removed = true },
                headlineContent = { Text("Removable item") }
            )
        }

        onNodeWithText("Removable item").requestFocus()
        onNodeWithText("Removable item").performKeyInput { pressKey(Key.Backspace) }

        assertTrue(removed)
    }

    @Test
    fun backspaceDoesNotRemoveRowWhenCanRemoveIsFalse() = runComposeUiTest {
        var removed = false
        setContent {
            ReorderableDismissibleRow(
                canMoveUp = false,
                canMoveDown = false,
                canRemove = false,
                onMoveUp = {},
                onMoveDown = {},
                onRemove = { removed = true },
                headlineContent = { Text("Protected item") }
            )
        }

        onNodeWithText("Protected item").requestFocus()
        onNodeWithText("Protected item").performKeyInput { pressKey(Key.Backspace) }

        assertFalse(removed)
    }

    @Test
    fun selectableInteractionModifierPreservesRadioSelectionAndMenuKey() = runComposeUiTest {
        var selectedCalled = false
        setContent {
            ReorderableDismissibleRow(
                canMoveUp = true,
                canMoveDown = false,
                canRemove = true,
                onMoveUp = {},
                onMoveDown = {},
                onRemove = {},
                interactionModifier = { interactionSource, _ ->
                    selectable(
                        selected = false,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.RadioButton,
                        onClick = { selectedCalled = true }
                    )
                },
                headlineContent = { Text("Instance") }
            )
        }

        onNodeWithText("Instance").assertIsNotSelected().performClick()
        assertTrue(selectedCalled)
        onNodeWithText(getString(Res.string.move_up)).assertDoesNotExist()

        onNodeWithText("Instance").requestFocus()
        onNodeWithText("Instance").performKeyInput { pressKey(Key.Menu) }
        onNodeWithText(getString(Res.string.move_up)).assertIsDisplayed()
        onNodeWithText(getString(Res.string.remove)).assertIsDisplayed()
    }

    @Test
    fun selectedSelectableRowReportsSelectedSemantics() = runComposeUiTest {
        setContent {
            ReorderableDismissibleRow(
                canMoveUp = false,
                canMoveDown = false,
                canRemove = false,
                onMoveUp = {},
                onMoveDown = {},
                onRemove = {},
                interactionModifier = { interactionSource, _ ->
                    selectable(
                        selected = true,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.RadioButton,
                        onClick = {}
                    )
                },
                headlineContent = { Text("Active instance") }
            )
        }

        onNodeWithText("Active instance").assertIsSelected()
    }
}
