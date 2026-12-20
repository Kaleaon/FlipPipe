/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.about

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import net.newpipe.app.BuildConfig
import net.newpipe.app.model.Link
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.keypad_controls_title
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class AboutPageTest {

    @Test
    fun aboutPageExposesHeadingSemanticsOnTitlesAndNotVersion() = runComposeUiTest {
        val sampleLink = Link(
            title = "FAQ",
            description = "Frequently asked questions",
            action = "Open FAQ",
            url = "https://example.com/faq"
        )
        setContent {
            AboutPageContent(links = listOf(sampleLink))
        }

        onNodeWithText(BuildConfig.APP_NAME)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))

        onNodeWithText(BuildConfig.VERSION_NAME)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Heading))

        val keypadTitle = getString(Res.string.keypad_controls_title)
        onNode(hasScrollAction())
            .performScrollToNode(hasText(keypadTitle))
        onNodeWithText(keypadTitle)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))

        onNode(hasScrollAction())
            .performScrollToNode(hasText(sampleLink.title))
        onNodeWithText(sampleLink.title)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }
}
