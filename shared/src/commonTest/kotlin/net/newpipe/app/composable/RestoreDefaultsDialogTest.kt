/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.composable

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.cancel
import newpipe.shared.generated.resources.ok
import newpipe.shared.generated.resources.restore_defaults
import newpipe.shared.generated.resources.restore_defaults_confirmation
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class RestoreDefaultsDialogTest {

    @Test
    fun initialFocusLandsOnCancelButton() = runComposeUiTest {
        setContent {
            RestoreDefaultsDialog(
                onConfirm = {},
                onDismiss = {}
            )
        }

        waitForIdle()
        onNodeWithText(getString(Res.string.restore_defaults)).assertIsDisplayed()
        onNodeWithText(getString(Res.string.restore_defaults_confirmation)).assertIsDisplayed()
        onNodeWithText(getString(Res.string.cancel)).assertIsFocused()
    }

    @Test
    fun okInvokesConfirmAndCancelInvokesDismiss() = runComposeUiTest {
        var confirmed = false
        var dismissed = false
        setContent {
            RestoreDefaultsDialog(
                onConfirm = { confirmed = true },
                onDismiss = { dismissed = true }
            )
        }

        onNodeWithText(getString(Res.string.cancel)).performClick()
        assertTrue(dismissed)
        assertFalse(confirmed)

        onNodeWithText(getString(Res.string.ok)).performClick()
        assertTrue(confirmed)
    }
}
