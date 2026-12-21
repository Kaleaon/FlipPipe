/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.about

import kotlin.test.Test
import kotlin.test.assertEquals
import net.newpipe.app.model.Developer
import net.newpipe.app.model.Library

class LicensePageTest {

    private val libraries = listOf(
        Library(
            id = "exoplayer",
            name = "ExoPlayer",
            developers = listOf(Developer(name = "Google")),
            licenses = listOf("Apache-2.0")
        ),
        Library(
            id = "newpipeextractor",
            name = "NewPipeExtractor",
            developers = listOf(Developer(name = "NewPipe e.V.")),
            licenses = listOf("GPL-3.0-or-later")
        )
    )

    @Test
    fun blankQueryKeepsEveryLibrary() {
        assertEquals(libraries, filterLibraries(libraries, "  "))
    }

    @Test
    fun queryMatchesNameDeveloperAndLicense() {
        assertEquals(
            listOf(libraries[0]),
            filterLibraries(libraries, "exo")
        )
        assertEquals(
            listOf(libraries[1]),
            filterLibraries(libraries, "newpipe e.v.")
        )
        assertEquals(
            listOf(libraries[0]),
            filterLibraries(libraries, "apache")
        )
        assertEquals(
            emptyList(),
            filterLibraries(libraries, "no such library")
        )
    }
}
