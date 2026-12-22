/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import net.newpipe.app.extensions.onToggleableNodeNextTo
import net.newpipe.app.extensions.settingsModule
import net.newpipe.app.extensions.withKoin
import net.newpipe.app.model.NotificationAction
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.notification_action_0_title
import newpipe.shared.generated.resources.notification_action_1_title
import newpipe.shared.generated.resources.notification_action_2_title
import newpipe.shared.generated.resources.notification_action_3_title
import newpipe.shared.generated.resources.notification_action_4_title
import newpipe.shared.generated.resources.notification_action_shuffle
import newpipe.shared.generated.resources.notification_actions_at_most_three
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class PlayerNotificationSettingsScreenTest {

    @Test
    fun matchesPlayerNotificationSettingNarrowsByTitle() {
        assertTrue(matchesPlayerNotificationSetting("Show thumbnail", "  "))
        assertTrue(matchesPlayerNotificationSetting("Show thumbnail", "thumb"))
        assertTrue(matchesPlayerNotificationSetting("Colorize", "COLOR"))
        assertFalse(matchesPlayerNotificationSetting("Colorize", "thumbnail"))
    }

    @Test
    fun aFourthCompactSlotIsRejectedWithAWarning() = runComposeUiTest {
        var toggledSlot: Int? = null
        withKoin(
            modules = listOf(settingsModule()),
            content = { PlayerNotificationSettingsScreenContent(onCompactSlotToggle = { slot -> toggledSlot = slot }) },
            onContent = {
                onToggleableNodeNextTo(getString(Res.string.notification_action_3_title)).performScrollTo().performClick()
                waitForIdle()
                onNodeWithText(getString(Res.string.notification_actions_at_most_three)).assertIsDisplayed()
                assertNull(toggledSlot)
            }
        )
    }

    @Test
    fun uncheckingACompactSlotIsReported() = runComposeUiTest {
        var toggledSlot: Int? = null
        withKoin(
            modules = listOf(settingsModule()),
            content = { PlayerNotificationSettingsScreenContent(onCompactSlotToggle = { slot -> toggledSlot = slot }) },
            onContent = {
                onToggleableNodeNextTo(getString(Res.string.notification_action_0_title)).performScrollTo().performClick()
                assertEquals(0, toggledSlot)
            }
        )
    }

    @Test
    fun systemMediaControlsHideTheFixedSlotsAndCheckboxes() = runComposeUiTest {
        withKoin(
            modules = listOf(settingsModule()),
            content = { PlayerNotificationSettingsScreenContent(hasSystemMediaControls = true) },
            onContent = {
                onNodeWithText(getString(Res.string.notification_action_0_title)).assertDoesNotExist()
                onNodeWithText(getString(Res.string.notification_action_3_title)).assertExists()
                onAllNodes(isToggleable()).assertCountEquals(3)
            }
        )
    }

    @Test
    fun choosingAnActionReportsItsSlot() = runComposeUiTest {
        var change: Pair<Int, NotificationAction>? = null
        withKoin(
            modules = listOf(settingsModule()),
            content = {
                PlayerNotificationSettingsScreenContent(onSlotActionChange = { slot, action -> change = slot to action })
            },
            onContent = {
                onNodeWithText(getString(Res.string.notification_action_4_title)).performScrollTo().performClick()
                onNodeWithText(getString(Res.string.notification_action_shuffle)).performClick()
                assertEquals(4 to NotificationAction.SHUFFLE, change)
            }
        )
    }

    @Test
    fun compactCheckboxesExposeSlotTitleContentDescriptionAndCheckboxRole() = runComposeUiTest {
        val slotTitleResources = listOf(
            Res.string.notification_action_0_title,
            Res.string.notification_action_1_title,
            Res.string.notification_action_2_title,
            Res.string.notification_action_3_title,
            Res.string.notification_action_4_title
        )
        withKoin(
            modules = listOf(settingsModule()),
            content = { PlayerNotificationSettingsScreenContent() },
            onContent = {
                slotTitleResources.forEach { titleRes ->
                    val slotTitle = getString(titleRes)
                    val checkbox = onToggleableNodeNextTo(slotTitle)
                    checkbox.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
                    val descriptions = checkbox.fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
                    assertTrue(
                        descriptions.any { it.contains(slotTitle) },
                        "Checkbox for '$slotTitle' should expose contentDescription containing slot title, got $descriptions"
                    )
                }
            }
        )
    }
}
