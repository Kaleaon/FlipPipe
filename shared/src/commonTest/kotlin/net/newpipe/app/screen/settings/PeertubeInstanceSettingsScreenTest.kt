/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import net.newpipe.app.model.PeertubeInstance

class PeertubeInstanceSettingsScreenTest {

    private val tilvids = PeertubeInstance(name = "Tilvids", url = "https://tilvids.com")
    private val educative = PeertubeInstance(
        name = "Action Éducative",
        url = "https://tube-action-educative.apps.education.fr/"
    )

    @Test
    fun blankQueryKeepsEveryInstance() {
        val instances = listOf(tilvids, educative)
        assertEquals(instances, filterInstances(instances, "  "))
    }

    @Test
    fun queryMatchesNameCaseInsensitively() {
        val instances = listOf(tilvids, educative)
        assertEquals(listOf(tilvids), filterInstances(instances, "tilv"))
        assertEquals(emptyList(), filterInstances(instances, "no such instance"))
    }

    @Test
    fun queryMatchesUrlCaseInsensitively() {
        val instances = listOf(tilvids, educative)
        assertEquals(listOf(educative), filterInstances(instances, "EDUCATION.FR"))
    }
}
