/*
* SPDX-FileCopyrightText: 2026 Kaleaon
* SPDX-License-Identifier: GPL-3.0-or-later
*/

package net.newpipe.app.composable

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * FlipPipe: visible D-pad focus for Compose rows. The touch ripple never
 * shows for key focus, so a focused row gets a container background
 * instead. Pass the same [interactionSource] to the row's clickable,
 * selectable or toggleable modifier.
 */
@Composable
fun Modifier.focusHighlight(interactionSource: MutableInteractionSource): Modifier {
    val isFocused by interactionSource.collectIsFocusedAsState()
    return background(
        if (isFocused) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        }
    )
}
