/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.settings

import android.content.Context
import android.content.Intent
import net.newpipe.app.platform.UpdateActions
import org.schabi.newpipe.UpdateActivity

class ComposeUpdateActions(private val context: Context) : UpdateActions {

    // FlipPipe: open the in-app updater (check, download, install)
    // instead of only posting a notification with a browser link.
    override fun checkForUpdates() {
        val intent = Intent(context, UpdateActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
