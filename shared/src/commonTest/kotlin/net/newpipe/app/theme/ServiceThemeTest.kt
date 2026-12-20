/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import net.newpipe.app.Constants.KEY_STREAMING_SERVICE
import net.newpipe.app.extensions.withKoin
import org.koin.dsl.module

@OptIn(ExperimentalTestApi::class)
class ServiceThemeTest {

    @Test
    fun testDefaultServiceIsYouTube() = runComposeUiTest {
        val emptySettings = module {
            single<Settings> { MapSettings() }
        }

        withKoin(
            modules = listOf(emptySettings),
            content = {
                assertEquals(currentService(), Service.YOUTUBE)
            }
        )
    }

    @Test
    fun testServiceSwitchingWorks() = runComposeUiTest {
        val settings = module {
            single<Settings> {
                MapSettings(KEY_STREAMING_SERVICE to "PeerTube")
            }
        }

        withKoin(
            modules = listOf(settings),
            content = {
                assertNotEquals(currentService(), Service.YOUTUBE)
                assertEquals(currentService(), Service.PEERTUBE)
            }
        )
    }

    @Test
    fun testAllServiceSchemesMeetWcagMinimumContrast() {
        val minimumContrastRatio = 4.5
        for (service in Service.entries) {
            val lightRatio = wcagContrastRatio(
                service.lightScheme.onPrimaryContainer,
                service.lightScheme.primaryContainer
            )
            assertTrue(
                lightRatio >= minimumContrastRatio,
                "${service.serviceName} lightScheme contrast ratio $lightRatio is below $minimumContrastRatio"
            )

            val darkRatio = wcagContrastRatio(
                service.darkScheme.onPrimaryContainer,
                service.darkScheme.primaryContainer
            )
            assertTrue(
                darkRatio >= minimumContrastRatio,
                "${service.serviceName} darkScheme contrast ratio $darkRatio is below $minimumContrastRatio"
            )
        }
    }

    private fun wcagContrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val c = channel.toDouble()
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }
}
