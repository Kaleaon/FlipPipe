package org.schabi.newpipe.util

import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ColorContrastTest {
    private data class ArgbColor(
        val a: Double,
        val r: Double,
        val g: Double,
        val b: Double
    )

    @Test
    fun `download progress track pairs meet WCAG 1_4_11 non-text contrast`() {
        val colors = loadColorsXml()
        val trackPairs = listOf(
            "audio" to ("audio_already_load_color" to "audio_left_to_load_color"),
            "video" to ("video_already_load_color" to "video_left_to_load_color"),
            "subtitle" to ("subtitle_already_load_color" to "subtitle_left_to_load_color")
        )

        for ((label, pair) in trackPairs) {
            val (filledName, unfilledName) = pair
            val filled = requireColor(colors, filledName)
            val unfilled = requireColor(colors, unfilledName)
            val ratio = contrastRatio(filled, unfilled)
            assertTrue(
                String.format(
                    Locale.US,
                    "Expected %s track (%s vs %s) contrast >= %.1f:1, but was %.2f:1",
                    label,
                    filledName,
                    unfilledName,
                    MIN_NON_TEXT_CONTRAST,
                    ratio
                ),
                ratio >= MIN_NON_TEXT_CONTRAST
            )
        }
    }

    @Test
    fun `white text on download progress colors meets WCAG 1_4_3 text contrast`() {
        val colors = loadColorsXml()
        val white = parseHexColor("#FFFFFF")
        val downloadTokens = listOf(
            "audio_left_to_load_color",
            "audio_already_load_color",
            "video_left_to_load_color",
            "video_already_load_color",
            "subtitle_left_to_load_color",
            "subtitle_already_load_color"
        )

        for (token in downloadTokens) {
            val background = requireColor(colors, token)
            val ratio = contrastRatio(white, background)
            assertTrue(
                String.format(
                    Locale.US,
                    "Expected white text on %s contrast >= %.1f:1, but was %.2f:1",
                    token,
                    MIN_NORMAL_TEXT_CONTRAST,
                    ratio
                ),
                ratio >= MIN_NORMAL_TEXT_CONTRAST
            )
        }
    }

    @Test
    fun `live badge text over live badge background meets WCAG 1_4_3 on white and black backdrops`() {
        val colors = loadColorsXml()
        val textColor = requireColor(colors, "duration_text_color")
        val badgeBackground = requireColor(colors, "live_duration_background_color")
        val backdrops = listOf(
            "white" to parseHexColor("#FFFFFF"),
            "black" to parseHexColor("#000000")
        )

        for ((backdropName, backdrop) in backdrops) {
            val compositedBackground = compositeOver(badgeBackground, backdrop)
            val compositedText = compositeOver(textColor, compositedBackground)
            val ratio = contrastRatio(compositedText, compositedBackground)
            assertTrue(
                String.format(
                    Locale.US,
                    "Expected live badge contrast over %s backdrop >= %.1f:1, but was %.2f:1",
                    backdropName,
                    MIN_NORMAL_TEXT_CONTRAST,
                    ratio
                ),
                ratio >= MIN_NORMAL_TEXT_CONTRAST
            )
        }
    }

    private fun loadColorsXml(): Map<String, ArgbColor> {
        val colorsFile = listOf(
            File("src/main/res/values/colors.xml"),
            File("app/src/main/res/values/colors.xml")
        ).firstOrNull { it.isFile }
            ?: error("Could not locate app/src/main/res/values/colors.xml from ${File(".").absolutePath}")

        val document = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(colorsFile)
        val colorNodes = document.getElementsByTagName("color")
        val result = mutableMapOf<String, ArgbColor>()

        for (i in 0 until colorNodes.length) {
            val element = colorNodes.item(i) as? Element ?: continue
            val name = element.getAttribute("name")
            val value = element.textContent.trim()
            if (name.isNotEmpty() && value.startsWith("#")) {
                result[name] = parseHexColor(value)
            }
        }
        return result
    }

    private fun requireColor(colors: Map<String, ArgbColor>, name: String): ArgbColor {
        return colors[name] ?: error("Color token '$name' not found in colors.xml")
    }

    private fun parseHexColor(hex: String): ArgbColor {
        val clean = hex.removePrefix("#")
        return when (clean.length) {
            6 -> ArgbColor(
                a = 1.0,
                r = clean.substring(0, 2).toInt(16) / 255.0,
                g = clean.substring(2, 4).toInt(16) / 255.0,
                b = clean.substring(4, 6).toInt(16) / 255.0
            )

            8 -> ArgbColor(
                a = clean.substring(0, 2).toInt(16) / 255.0,
                r = clean.substring(2, 4).toInt(16) / 255.0,
                g = clean.substring(4, 6).toInt(16) / 255.0,
                b = clean.substring(6, 8).toInt(16) / 255.0
            )

            3 -> ArgbColor(
                a = 1.0,
                r = "${clean[0]}${clean[0]}".toInt(16) / 255.0,
                g = "${clean[1]}${clean[1]}".toInt(16) / 255.0,
                b = "${clean[2]}${clean[2]}".toInt(16) / 255.0
            )

            4 -> ArgbColor(
                a = "${clean[0]}${clean[0]}".toInt(16) / 255.0,
                r = "${clean[1]}${clean[1]}".toInt(16) / 255.0,
                g = "${clean[2]}${clean[2]}".toInt(16) / 255.0,
                b = "${clean[3]}${clean[3]}".toInt(16) / 255.0
            )

            else -> error("Unsupported hex color format: $hex")
        }
    }

    private fun compositeOver(foreground: ArgbColor, background: ArgbColor): ArgbColor {
        val outAlpha = foreground.a + background.a * (1.0 - foreground.a)
        if (outAlpha == 0.0) {
            return ArgbColor(0.0, 0.0, 0.0, 0.0)
        }
        val r = (foreground.r * foreground.a + background.r * background.a * (1.0 - foreground.a)) / outAlpha
        val g = (foreground.g * foreground.a + background.g * background.a * (1.0 - foreground.a)) / outAlpha
        val b = (foreground.b * foreground.a + background.b * background.a * (1.0 - foreground.a)) / outAlpha
        return ArgbColor(outAlpha, r, g, b)
    }

    private fun relativeLuminance(color: ArgbColor): Double {
        val r = linearizeChannel(color.r)
        val g = linearizeChannel(color.g)
        val b = linearizeChannel(color.b)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun linearizeChannel(channel: Double): Double {
        return if (channel <= 0.04045) {
            channel / 12.92
        } else {
            ((channel + 0.055) / 1.055).pow(2.4)
        }
    }

    private fun contrastRatio(first: ArgbColor, second: ArgbColor): Double {
        val l1 = relativeLuminance(first)
        val l2 = relativeLuminance(second)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    companion object {
        private const val MIN_NON_TEXT_CONTRAST = 3.0
        private const val MIN_NORMAL_TEXT_CONTRAST = 4.5
    }
}
