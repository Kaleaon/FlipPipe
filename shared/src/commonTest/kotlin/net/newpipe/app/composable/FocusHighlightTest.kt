/*
 * SPDX-FileCopyrightText: 2026 Kaleaon
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.composable

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import net.newpipe.app.theme.backgroundDark
import net.newpipe.app.theme.backgroundLight
import net.newpipe.app.theme.focusRingInner
import net.newpipe.app.theme.focusRingOuter

@OptIn(ExperimentalTestApi::class)
class FocusHighlightTest {

    private fun contrastRatio(a: Color, b: Color): Float {
        val lumA = a.luminance()
        val lumB = b.luminance()
        val lighter = max(lumA, lumB)
        val darker = min(lumA, lumB)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun dualRingMaxContrast(surface: Color): Float {
        return max(
            contrastRatio(focusRingOuter, surface),
            contrastRatio(focusRingInner, surface)
        )
    }

    @Test
    fun focusRingTokensMeetWcagNonTextContrastAcrossAllSurfaces() {
        assertEquals(Color(0xFF000000), focusRingOuter)
        assertEquals(Color(0xFFFFFFFF), focusRingInner)

        val surfaces = listOf(
            backgroundLight, // Compose Light (#FFF8F7)
            backgroundDark, // Compose Dark (#1A1110)
            Color(0xFF000000), // Black theme
            Color(0xFFEEEEEE), // XML Light
            Color(0xFF222222), // XML Dark
            Color(0xFF424242), // XML Dark dialogs
            Color(0xFF767676), // Worst-case mid-gray
            Color(0xFFCD201F), // YouTube header
            Color(0xFFF47F20), // SoundCloud header
            Color(0xFF477987), // Bandcamp header
            Color(0xFFF1680D), // PeerTube header
            Color(0xFF000000) // media.ccc.de header
        )

        surfaces.forEach { surface ->
            val ratio = dualRingMaxContrast(surface)
            assertTrue(
                ratio >= 4.5f,
                "Expected dual-ring contrast >= 4.5:1 on $surface, got $ratio:1"
            )
        }
    }

    @Test
    fun focusHighlightAcceptsFocusWithoutAlteringSemantics() = runComposeUiTest {
        var clicked = false
        setContent {
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .testTag("focus_target")
                    .size(48.dp)
                    .background(Color(0xFFCD201F))
                    .focusHighlight(interactionSource)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { clicked = true }
                    )
            )
        }

        val node = onNodeWithTag("focus_target")
        node.assertIsDisplayed()
        node.requestFocus()
        node.assertIsFocused()
        node.performClick()
        assertTrue(clicked)
    }

    @Test
    fun focusHighlightDrawsTwoColorRingAndKeepsCenterTransparent() = runComposeUiTest {
        val headerRed = Color(0xFFCD201F)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                val interactionSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .testTag("ring_target")
                        .size(48.dp)
                        .background(headerRed)
                        .focusHighlight(interactionSource)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {}
                        )
                )
            }
        }

        val node = onNodeWithTag("ring_target")
        // Unfocused: entire box is headerRed
        val unfocusedPixels = node.captureToImage().toPixelMap()
        assertEquals(headerRed, unfocusedPixels[0, 24])
        assertEquals(headerRed, unfocusedPixels[2, 24])
        assertEquals(headerRed, unfocusedPixels[24, 24])

        // Focused: outer 2px is #000000, inner 2px is #FFFFFF, center stays headerRed
        node.requestFocus()
        node.assertIsFocused()
        val focusedPixels = node.captureToImage().toPixelMap()
        assertEquals(focusRingOuter, focusedPixels[0, 24])
        assertEquals(focusRingOuter, focusedPixels[1, 24])
        assertEquals(focusRingInner, focusedPixels[2, 24])
        assertEquals(focusRingInner, focusedPixels[3, 24])
        assertEquals(headerRed, focusedPixels[24, 24])
        assertEquals(focusRingInner, focusedPixels[44, 24])
        assertEquals(focusRingInner, focusedPixels[45, 24])
        assertEquals(focusRingOuter, focusedPixels[46, 24])
        assertEquals(focusRingOuter, focusedPixels[47, 24])
    }

    @Test
    fun focusControlsAcceptFocusAndClick() = runComposeUiTest {
        var textClicked = false
        var iconClicked = false
        var fabClicked = false
        var menuClicked = false

        setContent {
            Column {
                FocusTextButton(onClick = { textClicked = true }) {
                    Text("TextBtn")
                }
                FocusIconButton(
                    onClick = { iconClicked = true },
                    modifier = Modifier.testTag("icon_btn")
                ) {
                    Text("I")
                }
                FocusFloatingActionButton(
                    onClick = { fabClicked = true },
                    modifier = Modifier.testTag("fab_btn")
                ) {
                    Text("+")
                }
                FocusDropdownMenuItem(
                    text = { Text("MenuItem") },
                    onClick = { menuClicked = true }
                )
            }
        }

        onNodeWithText("TextBtn").apply {
            requestFocus()
            assertIsFocused()
            performClick()
        }
        assertTrue(textClicked)

        onNodeWithTag("icon_btn").apply {
            requestFocus()
            assertIsFocused()
            performClick()
        }
        assertTrue(iconClicked)

        onNodeWithTag("fab_btn").apply {
            requestFocus()
            assertIsFocused()
            performClick()
        }
        assertTrue(fabClicked)

        onNodeWithText("MenuItem").apply {
            requestFocus()
            assertIsFocused()
            performClick()
        }
        assertTrue(menuClicked)
    }
}
