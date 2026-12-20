package org.schabi.newpipe.util

import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.schabi.newpipe.MainActivity

class KeyHelperContextAndPopupShortcutTest {

    private fun mockKeyEvent(
        action: Int = KeyEvent.ACTION_DOWN,
        repeatCount: Int = 0,
        shiftPressed: Boolean = false
    ): KeyEvent {
        val event = mock(KeyEvent::class.java)
        `when`(event.action).thenReturn(action)
        `when`(event.repeatCount).thenReturn(repeatCount)
        `when`(event.isShiftPressed).thenReturn(shiftPressed)
        return event
    }

    @Test
    fun `isContextKey accepts Menu, Star, and Shift+F10 on initial press`() {
        assertTrue(KeyHelper.isContextKey(KeyEvent.KEYCODE_MENU, mockKeyEvent()))
        assertTrue(KeyHelper.isContextKey(KeyEvent.KEYCODE_STAR, mockKeyEvent()))
        assertTrue(
            KeyHelper.isContextKey(
                KeyEvent.KEYCODE_F10,
                mockKeyEvent(shiftPressed = true)
            )
        )
    }

    @Test
    fun `isContextKey rejects unshifted F10, key up, and repeats`() {
        assertFalse(
            KeyHelper.isContextKey(
                KeyEvent.KEYCODE_F10,
                mockKeyEvent(shiftPressed = false)
            )
        )
        assertFalse(
            KeyHelper.isContextKey(
                KeyEvent.KEYCODE_MENU,
                mockKeyEvent(action = KeyEvent.ACTION_UP)
            )
        )
        assertFalse(
            KeyHelper.isContextKey(
                KeyEvent.KEYCODE_STAR,
                mockKeyEvent(repeatCount = 1)
            )
        )
    }

    @Test
    fun `isDeleteKey accepts Del and Forward Del on initial press`() {
        assertTrue(KeyHelper.isDeleteKey(KeyEvent.KEYCODE_DEL, mockKeyEvent()))
        assertTrue(KeyHelper.isDeleteKey(KeyEvent.KEYCODE_FORWARD_DEL, mockKeyEvent()))
        assertFalse(
            KeyHelper.isDeleteKey(
                KeyEvent.KEYCODE_FORWARD_DEL,
                mockKeyEvent(repeatCount = 1)
            )
        )
        assertFalse(
            KeyHelper.isDeleteKey(
                KeyEvent.KEYCODE_DEL,
                mockKeyEvent(action = KeyEvent.ACTION_UP)
            )
        )
    }

    @Test
    fun `MainActivity isPopupShortcutKey matches standard popup shortcuts only`() {
        assertTrue(MainActivity.isPopupShortcutKey(KeyEvent.KEYCODE_ESCAPE))
        assertTrue(MainActivity.isPopupShortcutKey(KeyEvent.KEYCODE_FORWARD_DEL))
        assertTrue(MainActivity.isPopupShortcutKey(KeyEvent.KEYCODE_P))
        assertTrue(MainActivity.isPopupShortcutKey(KeyEvent.KEYCODE_Z))
        assertFalse(MainActivity.isPopupShortcutKey(KeyEvent.KEYCODE_A))
        assertFalse(MainActivity.isPopupShortcutKey(KeyEvent.KEYCODE_DPAD_CENTER))
    }
}
