/*
 * SPDX-FileCopyrightText: 2026 Kaleaon
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.keypad

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewWrapper
import net.newpipe.app.composable.TopAppBar
import net.newpipe.app.navigation.LocalNavigator
import net.newpipe.app.navigation.Navigator
import net.newpipe.app.preview.ThemePreviewProvider
import net.newpipe.app.theme.spaceSmall
import net.newpipe.app.theme.spaceXXSmall
import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.keypad_guide_title
import org.jetbrains.compose.resources.stringResource

@Composable
fun KeypadGuideScreen(navigator: Navigator = LocalNavigator.current) {
    KeypadGuideScreenContent(
        onNavigateUp = { navigator.navigateUp() }
    )
}

@Composable
fun KeypadGuideScreenContent(
    sections: List<KeypadSection> = KeypadGuideData.sections,
    onNavigateUp: () -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.keypad_guide_title),
                onNavigateUp = onNavigateUp
            )
        }
    ) { paddingValues ->
        val navPadding = WindowInsets.navigationBars.asPaddingValues()
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            contentPadding = PaddingValues(
                top = spaceSmall,
                bottom = navPadding.calculateBottomPadding() + spaceSmall
            ),
            verticalArrangement = Arrangement.spacedBy(spaceXXSmall)
        ) {
            keypadGuideItems(
                sections = sections,
                requestFirstItemFocus = true
            )
        }
    }
}

@PreviewWrapper(ThemePreviewProvider::class)
@PreviewLightDark
@Composable
private fun KeypadGuideScreenPreview() {
    KeypadGuideScreenContent()
}
