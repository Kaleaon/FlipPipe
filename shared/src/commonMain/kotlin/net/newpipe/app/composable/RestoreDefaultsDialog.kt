/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.composable

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.cancel
import newpipe.shared.generated.resources.ok
import newpipe.shared.generated.resources.restore_defaults
import newpipe.shared.generated.resources.restore_defaults_confirmation
import org.jetbrains.compose.resources.stringResource

@Composable
fun RestoreDefaultsDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(Res.string.restore_defaults)) },
        text = { Text(text = stringResource(Res.string.restore_defaults_confirmation)) },
        confirmButton = {
            FocusTextButton(onClick = onConfirm) {
                Text(text = stringResource(Res.string.ok))
            }
        },
        dismissButton = {
            // FlipPipe: a destructive confirmation starts focus on Cancel
            FocusTextButton(
                onClick = onDismiss,
                modifier = Modifier.requestInitialFocus()
            ) {
                Text(text = stringResource(Res.string.cancel))
            }
        }
    )
}
