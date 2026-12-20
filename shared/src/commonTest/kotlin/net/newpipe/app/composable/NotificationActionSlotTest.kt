/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.composable

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import net.newpipe.app.model.NotificationAction
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.notification_action_0_title
import newpipe.shared.generated.resources.notification_action_shuffle
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class NotificationActionSlotTest {

    @Test
    fun compactCheckboxExposesDescriptiveLabelRoleAndToggleState() = runComposeUiTest {
        var compactChecked by mutableStateOf(false)
        var selectedAction by mutableStateOf(NotificationAction.REPEAT)
        val slotTitle = getString(Res.string.notification_action_0_title)

        setContent {
            NotificationActionSlot(
                title = slotTitle,
                action = selectedAction,
                onActionChange = { selectedAction = it },
                compact = compactChecked,
                onCompactToggle = { compactChecked = !compactChecked }
            )
        }

        val checkbox = onNode(isToggleable())
        checkbox
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsOff()

        val descriptions = checkbox.fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
        assertTrue(descriptions.isNotEmpty(), "Checkbox contentDescription should not be empty")
        assertTrue(
            descriptions.any { it.contains(slotTitle) },
            "Checkbox contentDescription $descriptions should contain slot title '$slotTitle'"
        )

        checkbox.performClick()
        checkbox.assertIsOn()
        assertTrue(compactChecked)

        // Independent action selection on the ListItem still works
        onNodeWithText(slotTitle).performClick()
        onNodeWithText(getString(Res.string.notification_action_shuffle)).performClick()
        assertEquals(NotificationAction.SHUFFLE, selectedAction)
    }
}
