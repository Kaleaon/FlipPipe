/*
* SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
* SPDX-License-Identifier: GPL-3.0-or-later
*/

package net.newpipe.app.screen.settings

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ContentSettingsScreenTest {

    @Test
    fun matchesContentSettingNarrowsByTitle() {
        assertTrue(matchesContentSetting("Show comments", "  "))
        assertTrue(matchesContentSetting("Show comments", "comment"))
        assertTrue(matchesContentSetting("Image quality", "QUALITY"))
        assertFalse(matchesContentSetting("Show comments", "quality"))
    }
}
