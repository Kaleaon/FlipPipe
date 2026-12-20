/*
* SPDX-FileCopyrightText: 2026 Kaleaon
* SPDX-License-Identifier: GPL-3.0-or-later
*/

package net.newpipe.app.composable

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.newpipe.app.theme.focusRingInner
import net.newpipe.app.theme.focusRingOuter

private val FOCUS_RING_STROKE_WIDTH = 2.dp
private val FAB_CORNER_RADIUS = 16.dp

private fun DrawScope.drawTwoColorFocusRing(cornerRadius: Dp) {
    val strokePx = FOCUS_RING_STROKE_WIDTH.toPx()
    val halfStroke = strokePx / 2f
    val outerWidth = size.width - strokePx
    val outerHeight = size.height - strokePx
    val radiusPx = cornerRadius.toPx()

    if (outerWidth > 0f && outerHeight > 0f) {
        val outerTopLeft = Offset(halfStroke, halfStroke)
        val outerSize = Size(outerWidth, outerHeight)
        if (radiusPx > 0f) {
            val outerRadius = (radiusPx - halfStroke).coerceAtLeast(0f)
            drawRoundRect(
                color = focusRingOuter,
                topLeft = outerTopLeft,
                size = outerSize,
                cornerRadius = CornerRadius(outerRadius, outerRadius),
                style = Stroke(width = strokePx)
            )
        } else {
            drawRect(
                color = focusRingOuter,
                topLeft = outerTopLeft,
                size = outerSize,
                style = Stroke(width = strokePx)
            )
        }
    }

    val innerInset = strokePx + halfStroke
    val innerWidth = size.width - (strokePx * 3f)
    val innerHeight = size.height - (strokePx * 3f)
    if (innerWidth > 0f && innerHeight > 0f) {
        val innerTopLeft = Offset(innerInset, innerInset)
        val innerSize = Size(innerWidth, innerHeight)
        if (radiusPx > 0f) {
            val innerRadius = (radiusPx - innerInset).coerceAtLeast(0f)
            drawRoundRect(
                color = focusRingInner,
                topLeft = innerTopLeft,
                size = innerSize,
                cornerRadius = CornerRadius(innerRadius, innerRadius),
                style = Stroke(width = strokePx)
            )
        } else {
            drawRect(
                color = focusRingInner,
                topLeft = innerTopLeft,
                size = innerSize,
                style = Stroke(width = strokePx)
            )
        }
    }
}

/**
 * FlipPipe: visible D-pad focus for Compose controls. The touch ripple never
 * shows for key focus, so a focused control gets a two-color concentric ring
 * (outer 2 dp black stroke, inner 2 dp white stroke) drawn on top of its
 * content with a transparent interior. This guarantees high contrast across
 * all themes without obscuring foreground icons or text. Pass the same
 * [interactionSource] to the control's clickable, selectable or toggleable
 * modifier.
 */
@Composable
fun Modifier.focusHighlight(
    interactionSource: MutableInteractionSource,
    cornerRadius: Dp = 0.dp
): Modifier {
    val isFocused by interactionSource.collectIsFocusedAsState()
    return drawWithContent {
        drawContent()
        if (isFocused) {
            drawTwoColorFocusRing(cornerRadius)
        }
    }
}

/**
 * FlipPipe: land D-pad focus on this row when its screen first opens, so
 * the first key press moves from a known place instead of hunting for a
 * focus target. A disabled row cannot take focus; that is not an error.
 */
@Composable
fun Modifier.requestInitialFocus(enabled: Boolean = true): Modifier {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusRequester, enabled) {
        if (enabled) {
            runCatching { focusRequester.requestFocus() }
        }
    }
    return focusRequester(focusRequester)
}

/**
 * FlipPipe: [TextButton] with visible D-pad focus, for dialog and screen
 * buttons that would otherwise show nothing when key-focused.
 */
@Composable
fun FocusTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    TextButton(
        onClick = onClick,
        modifier = modifier.focusHighlight(interactionSource),
        enabled = enabled,
        interactionSource = interactionSource,
        content = content
    )
}

/**
 * FlipPipe: [IconButton] with visible D-pad focus.
 */
@Composable
fun FocusIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    IconButton(
        onClick = onClick,
        modifier = modifier.focusHighlight(interactionSource),
        enabled = enabled,
        interactionSource = interactionSource,
        content = content
    )
}

/**
 * FlipPipe: [FloatingActionButton] with visible D-pad focus. Uses the shared
 * two-color focus ring with the FAB's 16 dp corner radius so focus remains
 * high-contrast against both the opaque FAB container and surrounding surface.
 */
@Composable
fun FocusFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier.focusHighlight(
            interactionSource = interactionSource,
            cornerRadius = FAB_CORNER_RADIUS
        ),
        shape = RoundedCornerShape(FAB_CORNER_RADIUS),
        interactionSource = interactionSource,
        content = content
    )
}

/**
 * FlipPipe: [DropdownMenuItem] with visible D-pad focus, for popup menus
 * opened from the Menu key where the touch ripple never shows.
 */
@Composable
fun FocusDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    DropdownMenuItem(
        text = text,
        onClick = onClick,
        modifier = modifier.focusHighlight(interactionSource),
        interactionSource = interactionSource
    )
}
