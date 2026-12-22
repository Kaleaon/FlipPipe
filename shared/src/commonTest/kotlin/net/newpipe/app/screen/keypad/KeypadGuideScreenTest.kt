/*
 * SPDX-FileCopyrightText: 2026 Kaleaon
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.keypad

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import net.newpipe.app.extensions.withKoin
import net.newpipe.app.preferences.AppearancePreferences
import net.newpipe.app.screen.about.AboutPageContent
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.keypad_guide_title
import newpipe.shared.generated.resources.keypad_key_context_menu
import newpipe.shared.generated.resources.keypad_key_cross_screen
import newpipe.shared.generated.resources.keypad_key_multitap
import newpipe.shared.generated.resources.keypad_key_play_pause
import newpipe.shared.generated.resources.keypad_key_spinner_step
import newpipe.shared.generated.resources.keypad_section_browsing_queue
import newpipe.shared.generated.resources.keypad_section_mini_popup
import newpipe.shared.generated.resources.keypad_section_navigation
import newpipe.shared.generated.resources.keypad_section_playback
import newpipe.shared.generated.resources.keypad_section_search_forms
import org.jetbrains.compose.resources.getString
import org.koin.dsl.module

@OptIn(ExperimentalTestApi::class)
class KeypadGuideScreenTest {

    private val emptySettings = module {
        single<Settings> { MapSettings() }
    }

    @Test
    fun keypadGuideHasFiveSectionsAndNoStaleTrendingReferences() = runComposeUiTest {
        assertEquals(5, KeypadGuideData.sections.size)
        for (section in KeypadGuideData.sections) {
            val title = getString(section.titleRes)
            assertFalse(
                title.contains("trending", ignoreCase = true),
                "Section title should not reference removed Trending tab: $title"
            )
            for (shortcut in section.shortcuts) {
                val key = getString(shortcut.keyRes)
                val action = getString(shortcut.actionRes)
                assertFalse(
                    key.contains("trending", ignoreCase = true) ||
                        action.contains("trending", ignoreCase = true),
                    "Shortcut should not reference removed Trending tab: $key -> $action"
                )
            }
        }
    }

    @Test
    fun keypadGuideScreenRendersTitleAndAllSections() = runComposeUiTest {
        withKoin(
            modules = listOf(emptySettings),
            content = { KeypadGuideScreenContent() },
            onContent = {
                onNodeWithText(getString(Res.string.keypad_guide_title)).assertIsDisplayed()
                val list = onNode(hasScrollAction())
                val expectedTexts = listOf(
                    getString(Res.string.keypad_section_navigation),
                    getString(Res.string.keypad_section_browsing_queue),
                    getString(Res.string.keypad_key_context_menu),
                    getString(Res.string.keypad_section_search_forms),
                    getString(Res.string.keypad_key_multitap),
                    getString(Res.string.keypad_key_spinner_step),
                    getString(Res.string.keypad_section_playback),
                    getString(Res.string.keypad_key_play_pause),
                    getString(Res.string.keypad_key_cross_screen),
                    getString(Res.string.keypad_section_mini_popup)
                )
                for (text in expectedTexts) {
                    list.performScrollToNode(hasText(text))
                    onNodeWithText(text).assertIsDisplayed()
                }
            }
        )
    }

    @Test
    fun aboutPageRendersStructuredKeypadSections() = runComposeUiTest {
        withKoin(
            modules = listOf(emptySettings),
            content = { AboutPageContent() },
            onContent = {
                val list = onNode(hasScrollAction())
                val navTitle = getString(Res.string.keypad_section_navigation)
                val browseTitle = getString(Res.string.keypad_section_browsing_queue)
                list.performScrollToNode(hasText(navTitle))
                onNodeWithText(navTitle).assertIsDisplayed()
                list.performScrollToNode(hasText(browseTitle))
                onNodeWithText(browseTitle).assertIsDisplayed()
            }
        )
    }

    @Test
    fun filterKeypadSectionsNarrowsByKeyActionAndSectionTitle() {
        val sections = KeypadGuideData.sections
        val texts = mutableMapOf<String, String>()
        for (section in sections) {
            texts[section.id] = "Section ${section.id}"
            for (shortcut in section.shortcuts) {
                texts[shortcut.id] = "Key ${shortcut.id}"
            }
        }
        assertEquals(sections, filterKeypadSections(sections, texts, "  "))

        val byShortcut = filterKeypadSections(sections, texts, "play_pause")
        assertEquals(1, byShortcut.size)
        assertEquals("playback", byShortcut[0].id)
        assertEquals(listOf("play_pause"), byShortcut[0].shortcuts.map { it.id })

        val bySection = filterKeypadSections(sections, texts, "section navigation")
        assertEquals(1, bySection.size)
        assertEquals(sections[0].shortcuts.size, bySection[0].shortcuts.size)

        assertTrue(filterKeypadSections(sections, texts, "no such shortcut").isEmpty())
    }

    @Test
    fun holdToAppendTipIsEnabledByDefault() {
        assertTrue(AppearancePreferences.DEFAULT_HOLD_TO_APPEND)
    }
}
