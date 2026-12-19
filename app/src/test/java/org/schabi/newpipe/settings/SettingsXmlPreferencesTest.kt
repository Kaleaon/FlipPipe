package org.schabi.newpipe.settings

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.schabi.newpipe.R

class SettingsXmlPreferencesTest {

    companion object {
        private const val NS_ANDROID = "http://schemas.android.com/apk/res/android"

        private val REMOVED_KEYS = setOf(
            "@string/show_play_with_kodi_key",
            "@string/left_gesture_control_key",
            "@string/right_gesture_control_key",
            "@string/popup_remember_size_pos_key",
            "@string/tablet_mode_key",
            "@string/peertube_instance_setup_key"
        )
    }

    @Test
    fun `video_audio_settings excludes removed touch, popup, and Kodi preferences`() {
        val keys = parsePreferenceKeys("video_audio_settings.xml")

        for (removedKey in REMOVED_KEYS) {
            assertFalse(
                "video_audio_settings.xml must not declare $removedKey",
                keys.contains(removedKey)
            )
        }
        assertTrue(keys.contains("@string/use_external_audio_player_key"))
        assertTrue(keys.contains("@string/seekbar_preview_thumbnail_key"))
        assertTrue(keys.contains("@string/resume_on_audio_focus_gain_key"))
        assertTrue(keys.contains("@string/use_inexact_seek_key"))
    }

    @Test
    fun `appearance_settings excludes tablet_mode_key`() {
        val keys = parsePreferenceKeys("appearance_settings.xml")

        for (removedKey in REMOVED_KEYS) {
            assertFalse(
                "appearance_settings.xml must not declare $removedKey",
                keys.contains(removedKey)
            )
        }
        assertTrue(keys.contains("@string/theme_key"))
        assertTrue(keys.contains("@string/list_view_mode_key"))
    }

    @Test
    fun `content_settings excludes peertube_instance_setup_key`() {
        val keys = parsePreferenceKeys("content_settings.xml")

        for (removedKey in REMOVED_KEYS) {
            assertFalse(
                "content_settings.xml must not declare $removedKey",
                keys.contains(removedKey)
            )
        }
        assertTrue(keys.contains("@string/show_channel_tabs_key"))
        assertTrue(keys.contains("@string/show_age_restricted_content"))
    }

    @Test
    fun `resetRemovedFlipPipePreferences resets enabled Kodi and tablet mode`() {
        val context = mock(Context::class.java)
        val prefs = mock(SharedPreferences::class.java)
        val editor = mock(SharedPreferences.Editor::class.java)

        `when`(context.getString(R.string.show_play_with_kodi_key))
            .thenReturn("show_play_with_kodi")
        `when`(context.getString(R.string.tablet_mode_key)).thenReturn("tablet_mode")
        `when`(context.getString(R.string.tablet_mode_off_key)).thenReturn("tablet_mode_off")

        `when`(prefs.getBoolean("show_play_with_kodi", false)).thenReturn(true)
        `when`(prefs.getString("tablet_mode", "tablet_mode_off")).thenReturn("tablet_mode_on")
        `when`(prefs.edit()).thenReturn(editor)

        NewPipeSettings.resetRemovedFlipPipePreferences(context, prefs)

        verify(editor).putBoolean("show_play_with_kodi", false)
        verify(editor).putString("tablet_mode", "tablet_mode_off")
        verify(editor).apply()
    }

    @Test
    fun `resetRemovedFlipPipePreferences is a no-op when already disabled`() {
        val context = mock(Context::class.java)
        val prefs = mock(SharedPreferences::class.java)

        `when`(context.getString(R.string.show_play_with_kodi_key))
            .thenReturn("show_play_with_kodi")
        `when`(context.getString(R.string.tablet_mode_key)).thenReturn("tablet_mode")
        `when`(context.getString(R.string.tablet_mode_off_key)).thenReturn("tablet_mode_off")

        `when`(prefs.getBoolean("show_play_with_kodi", false)).thenReturn(false)
        `when`(prefs.getString("tablet_mode", "tablet_mode_off")).thenReturn("tablet_mode_off")

        NewPipeSettings.resetRemovedFlipPipePreferences(context, prefs)

        verify(prefs, never()).edit()
    }

    private fun parsePreferenceKeys(xmlFileName: String): Set<String> {
        val xmlFile = listOf(
            File("src/main/res/xml/$xmlFileName"),
            File("app/src/main/res/xml/$xmlFileName")
        ).firstOrNull { it.isFile }
            ?: error("Could not locate $xmlFileName")

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val document = factory.newDocumentBuilder().parse(xmlFile)
        val nodes = document.getElementsByTagName("*")
        val keys = mutableSetOf<String>()
        for (i in 0 until nodes.length) {
            val element = nodes.item(i)
            val keyAttr = element.attributes?.getNamedItemNS(NS_ANDROID, "key")
            if (keyAttr != null) {
                keys.add(keyAttr.nodeValue)
            }
        }
        return keys
    }
}
