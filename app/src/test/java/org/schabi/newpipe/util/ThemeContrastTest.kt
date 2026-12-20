package org.schabi.newpipe.util

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ThemeContrastTest {
    private val resDir: File by lazy {
        listOf(File("src/main/res"), File("app/src/main/res"))
            .first { it.isDirectory }
    }

    private val colors: Map<String, String> by lazy {
        val raw = mutableMapOf<String, String>()
        listOf("values/colors.xml", "values/colors_services.xml").forEach { path ->
            val doc = parseXml(File(resDir, path))
            val nodes = doc.getElementsByTagName("color")
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as Element
                raw[el.getAttribute("name")] = el.textContent.trim()
            }
        }
        raw
    }

    private val styles: Map<String, StyleDef> by lazy {
        val map = mutableMapOf<String, StyleDef>()
        listOf("values/styles.xml", "values/styles_misc.xml", "values/styles_services.xml")
            .forEach { path ->
                val doc = parseXml(File(resDir, path))
                val nodes = doc.getElementsByTagName("style")
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i) as Element
                    val name = el.getAttribute("name")
                    val parent = el.getAttribute("parent").ifEmpty { null }
                    val items = mutableMapOf<String, String>()
                    val itemNodes = el.getElementsByTagName("item")
                    for (j in 0 until itemNodes.length) {
                        val item = itemNodes.item(j) as Element
                        items[item.getAttribute("name")] = item.textContent.trim()
                    }
                    map[name] = StyleDef(name, parent, items)
                }
            }
        map
    }

    @Test
    fun `settings and file picker accent colors meet WCAG AA text contrast`() {
        val pairs = listOf(
            "LightSettingsTheme on light_background" to
                Pair(resolveStyleColor("LightSettingsTheme", "colorAccent"), "#EEEEEE"),
            "LightSettingsTheme on white" to
                Pair(resolveStyleColor("LightSettingsTheme", "colorAccent"), "#FFFFFF"),
            "DarkSettingsTheme on dark_background" to
                Pair(resolveStyleColor("DarkSettingsTheme", "colorAccent"), "#222222"),
            "DarkSettingsTheme on dark_dialog_background" to
                Pair(resolveStyleColor("DarkSettingsTheme", "colorAccent"), "#424242"),
            "BlackSettingsTheme on black_background" to
                Pair(resolveStyleColor("BlackSettingsTheme", "colorAccent"), "#000000"),
            "BlackSettingsTheme on dark_dialog_background" to
                Pair(resolveStyleColor("BlackSettingsTheme", "colorAccent"), "#424242"),
            "FilePickerThemeLight on light_background" to
                Pair(resolveStyleColor("FilePickerThemeLight", "colorAccent"), "#EEEEEE"),
            "FilePickerAlertDialogThemeLight on white" to
                Pair(resolveStyleColor("FilePickerAlertDialogThemeLight", "colorAccent"), "#FFFFFF"),
            "FilePickerThemeDark on dark_background" to
                Pair(resolveStyleColor("FilePickerThemeDark", "colorAccent"), "#222222"),
            "FilePickerAlertDialogThemeDark on dark_dialog_background" to
                Pair(
                    resolveStyleColor("FilePickerAlertDialogThemeDark", "colorAccent"),
                    "#424242"
                )
        )

        pairs.forEach { (label, pair) ->
            val ratio = contrastRatio(pair.first, pair.second)
            assertTrue(
                "$label (${pair.first} on ${pair.second}) contrast $ratio must be >= 4.5",
                ratio >= 4.5
            )
        }
    }

    @Test
    fun `Base V21 decouples colorControlActivated from colorPrimary`() {
        val baseV21 = styles["Base.V21"]
        assertNotNull(baseV21)
        assertNull(
            "Base.V21 must not bind colorControlActivated to ?attr/colorPrimary",
            baseV21!!.items["colorControlActivated"]
        )
    }

    @Test
    fun `all activated control pairs meet WCAG AA non-text contrast`() {
        val services = listOf("YouTube", "SoundCloud", "PeerTube", "media.ccc.de", "Bandcamp")
        val themeSurfaces = mapOf(
            "LightTheme" to listOf("#EEEEEE", "#FFFFFF"),
            "DarkTheme" to listOf("#222222", "#424242"),
            "BlackTheme" to listOf("#000000", "#424242")
        )

        services.forEach { service ->
            themeSurfaces.forEach { (prefix, surfaces) ->
                val styleName = "$prefix.$service"
                val activated = resolveStyleColor(styleName, "colorControlActivated")
                val customAttr = resolveStyleColor(styleName, "control_activated_color")
                assertEquals(
                    "$styleName control_activated_color must match colorControlActivated",
                    activated,
                    customAttr
                )
                surfaces.forEach { surface ->
                    val ratio = contrastRatio(activated, surface)
                    assertTrue(
                        "$styleName ($activated on $surface) contrast $ratio must be >= 3.0",
                        ratio >= 3.0
                    )
                }
            }
        }

        val otherThemes = listOf(
            "LightSettingsTheme" to listOf("#EEEEEE", "#FFFFFF"),
            "DarkSettingsTheme" to listOf("#222222", "#424242"),
            "BlackSettingsTheme" to listOf("#000000", "#424242"),
            "LightDialogTheme" to listOf("#EEEEEE"),
            "DarkDialogTheme" to listOf("#424242"),
            "LightDialogMinWidthTheme" to listOf("#EEEEEE"),
            "DarkDialogMinWidthTheme" to listOf("#424242"),
            "FilePickerThemeLight" to listOf("#EEEEEE", "#FFFFFF"),
            "FilePickerThemeDark" to listOf("#222222", "#424242"),
            "FilePickerAlertDialogThemeLight" to listOf("#EEEEEE", "#FFFFFF"),
            "FilePickerAlertDialogThemeDark" to listOf("#424242")
        )

        otherThemes.forEach { (styleName, surfaces) ->
            val activated = resolveStyleColor(styleName, "colorControlActivated")
            val customAttr = resolveStyleColor(styleName, "control_activated_color")
            assertEquals(
                "$styleName control_activated_color must match colorControlActivated",
                activated,
                customAttr
            )
            surfaces.forEach { surface ->
                val ratio = contrastRatio(activated, surface)
                assertTrue(
                    "$styleName ($activated on $surface) contrast $ratio must be >= 3.0",
                    ratio >= 3.0
                )
            }
        }
    }

    @Test
    fun `checked SwitchCompat track at 80 percent opacity meets WCAG AA non-text contrast`() {
        val doc = parseXml(File(resDir, "color/switch_track_tint.xml"))
        val items = doc.getElementsByTagName("item")
        var checkedAlpha: Double? = null
        var checkedColor: String? = null
        for (i in 0 until items.length) {
            val el = items.item(i) as Element
            if (el.getAttribute("android:state_checked") == "true") {
                checkedAlpha = el.getAttribute("android:alpha").toDouble()
                checkedColor = el.getAttribute("android:color")
            }
        }

        assertEquals("?attr/colorControlActivated", checkedColor)
        assertEquals(0.80, checkedAlpha!!, 0.001)
        assertEquals(
            "@style/SwitchCompatStyle",
            styles["Base.V21.LightTheme"]?.items?.get("switchStyle")
        )
        assertEquals(
            "@style/SwitchCompatStyle",
            styles["Base.V21.DarkTheme"]?.items?.get("switchStyle")
        )

        val lightTrack = resolveStyleColor("LightSettingsTheme", "colorControlActivated")
        val darkTrack = resolveStyleColor("DarkSettingsTheme", "colorControlActivated")
        val blackTrack = resolveStyleColor("BlackSettingsTheme", "colorControlActivated")

        val trackPairs = listOf(
            "LightSettingsTheme track on #EEEEEE" to Pair(lightTrack, "#EEEEEE"),
            "DarkSettingsTheme track on #424242" to Pair(darkTrack, "#424242"),
            "DarkSettingsTheme track on #222222" to Pair(darkTrack, "#222222"),
            "BlackSettingsTheme track on #000000" to Pair(blackTrack, "#000000")
        )

        trackPairs.forEach { (label, pair) ->
            val composited = compositeAlpha(pair.first, pair.second, checkedAlpha)
            val ratio = contrastRatio(composited, pair.second)
            assertTrue(
                "$label ($composited on ${pair.second}) contrast $ratio must be >= 3.0",
                ratio >= 3.0
            )
        }
    }

    @Test
    fun `service primary colors are the WCAG-darkened tokens`() {
        // These primaries carry white text (onPrimaryContainer in
        // ServiceTheme.kt, colorPrimaryDark toolbars), so they were
        // deliberately darkened in 98a7acd5 until white-on-primary
        // met WCAG AA 4.5:1. The previous exact-value pin predated
        // that change on a parallel branch and pinned the old,
        // failing values (#e53935 = 4.23:1, #f57c00 = 2.70:1, ...).
        // Pin the darkened tokens exactly, and assert the contrast
        // property they were darkened for, so neither can regress.
        val expected = mapOf(
            "light_youtube_primary_color" to "#d32f2f",
            "dark_youtube_primary_color" to "#992722",
            "light_soundcloud_primary_color" to "#b35900",
            "dark_soundcloud_primary_color" to "#a35300",
            "light_peertube_primary_color" to "#b84f00",
            "dark_peertube_primary_color" to "#a34700",
            "light_media_ccc_primary_color" to "#6e6e6e",
            "dark_media_ccc_primary_color" to "#595959",
            "light_bandcamp_primary_color" to "#0f7a96",
            "dark_bandcamp_primary_color" to "#0d6e87"
        )
        expected.forEach { (name, value) ->
            assertEquals(value, colors[name])
            val ratio = contrastRatio("#FFFFFF", value)
            assertTrue(
                "white on $name ($value) contrast $ratio must be >= 4.5",
                ratio >= 4.5
            )
        }
    }

    private fun resolveStyleColor(styleName: String, attrName: String): String {
        var current: String? = styleName
        while (current != null) {
            val style = styles[current] ?: break
            val value = style.items[attrName]
            if (value != null) {
                return resolveColorValue(value)
            }
            current = style.parent
        }
        error("Attribute $attrName not found in style hierarchy of $styleName")
    }

    private fun resolveColorValue(value: String): String {
        var current = value
        while (current.startsWith("@color/")) {
            val key = current.removePrefix("@color/")
            current = colors[key] ?: error("Color resource $key not found")
        }
        return current
    }

    private fun parseXml(file: File) = DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(file)

    private fun parseRgb(hex: String): IntArray {
        val clean = hex.removePrefix("#")
        val expanded = if (clean.length == 3) {
            clean.map { "$it$it" }.joinToString("")
        } else {
            clean
        }
        return intArrayOf(
            expanded.substring(0, 2).toInt(16),
            expanded.substring(2, 4).toInt(16),
            expanded.substring(4, 6).toInt(16)
        )
    }

    private fun compositeAlpha(fgHex: String, bgHex: String, alpha: Double): String {
        val fg = parseRgb(fgHex)
        val bg = parseRgb(bgHex)
        val r = (fg[0] * alpha + bg[0] * (1.0 - alpha)).toInt()
        val g = (fg[1] * alpha + bg[1] * (1.0 - alpha)).toInt()
        val b = (fg[2] * alpha + bg[2] * (1.0 - alpha)).toInt()
        return "#%02X%02X%02X".format(r, g, b)
    }

    private fun relativeLuminance(hex: String): Double {
        val rgb = parseRgb(hex).map { channel ->
            val s = channel / 255.0
            if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2]
    }

    private fun contrastRatio(fgHex: String, bgHex: String): Double {
        val l1 = relativeLuminance(fgHex)
        val l2 = relativeLuminance(bgHex)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private data class StyleDef(
        val name: String,
        val parent: String?,
        val items: Map<String, String>
    )
}
