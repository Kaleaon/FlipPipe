/*
 * SPDX-FileCopyrightText: 2026 Kaleaon
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.keypad

import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import net.newpipe.app.composable.focusHighlight
import net.newpipe.app.composable.requestInitialFocus
import net.newpipe.app.theme.spaceLarge
import net.newpipe.app.theme.spaceSmall
import net.newpipe.app.theme.spaceXSmall
import org.jetbrains.compose.resources.stringResource

/**
 * Renders the structured keypad guide sections inside a [LazyListScope].
 * Each shortcut row is D-pad focusable with a visible focus highlight so
 * keypad users can scroll smoothly through every section.
 */
fun LazyListScope.keypadGuideItems(
    sections: List<KeypadSection> = KeypadGuideData.sections,
    requestFirstItemFocus: Boolean = false
) {
    sections.forEachIndexed { sectionIndex, section ->
        item(key = "keypad_section_${section.id}") {
            if (sectionIndex > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = spaceLarge, vertical = spaceXSmall)
                )
            }
            Text(
                text = stringResource(section.titleRes),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = spaceLarge,
                        end = spaceLarge,
                        top = spaceSmall,
                        bottom = spaceXSmall
                    )
            )
        }

        itemsIndexed(
            items = section.shortcuts,
            key = { _, shortcut -> "keypad_shortcut_${shortcut.id}" }
        ) { shortcutIndex, shortcut ->
            KeypadShortcutRow(
                shortcut = shortcut,
                requestInitialFocus = requestFirstItemFocus &&
                    sectionIndex == 0 &&
                    shortcutIndex == 0
            )
        }
    }
}

@Composable
private fun KeypadShortcutRow(
    shortcut: KeypadShortcut,
    requestInitialFocus: Boolean
) {
    val interactionSource = remember(shortcut.id) { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .requestInitialFocus(requestInitialFocus)
            .focusHighlight(interactionSource)
            .focusable(interactionSource = interactionSource)
            .padding(horizontal = spaceLarge, vertical = spaceXSmall)
    ) {
        Text(
            text = stringResource(shortcut.keyRes),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(shortcut.actionRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
