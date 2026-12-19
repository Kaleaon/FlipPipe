package org.schabi.newpipe.util;

import android.view.KeyEvent;

import org.junit.Before;
import org.junit.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class KeyHelperMultiTapTest {

    private AtomicLong clock;
    private KeyHelper.MultiTapHandler handler;
    private FakeTarget target;

    @Before
    public void setUp() {
        clock = new AtomicLong(1000L);
        handler = new KeyHelper.MultiTapHandler(clock::get);
        target = new FakeTarget("");
    }

    @Test
    public void testEndOfStringCyclingAndWrapAround() {
        // Key 2 cycles: a -> b -> c -> 2 -> a
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("a", target.getText());
        assertEquals(1, target.getSelectionStart());

        clock.addAndGet(200L);
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("b", target.getText());
        assertEquals(1, target.getSelectionStart());

        clock.addAndGet(200L);
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("c", target.getText());
        assertEquals(1, target.getSelectionStart());

        clock.addAndGet(200L);
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("2", target.getText());
        assertEquals(1, target.getSelectionStart());

        clock.addAndGet(200L);
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("a", target.getText());
        assertEquals(1, target.getSelectionStart());
    }

    @Test
    public void testMidStringCyclingPreservesCursor() {
        target.setTextAndSelection("hello", 2, 2); // he|llo

        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("heallo", target.getText());
        assertEquals(3, target.getSelectionStart());
        assertEquals(3, target.getSelectionEnd());

        clock.addAndGet(300L);
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("hebllo", target.getText());
        assertEquals(3, target.getSelectionStart());
        assertEquals(3, target.getSelectionEnd());

        // Different digit inserts at current mid-string cursor without jumping to end
        clock.addAndGet(300L);
        assertTrue(pressDigit(KeyEvent.KEYCODE_3));
        assertEquals("hebdllo", target.getText());
        assertEquals(4, target.getSelectionStart());
        assertEquals(4, target.getSelectionEnd());
    }

    @Test
    public void testSelectionReplacement() {
        target.setTextAndSelection("hello", 1, 4); // h[ell]o

        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("hao", target.getText());
        assertEquals(2, target.getSelectionStart());
        assertEquals(2, target.getSelectionEnd());

        // Subsequent tap within timeout cycles the newly inserted character in place
        clock.addAndGet(250L);
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("hbo", target.getText());
        assertEquals(2, target.getSelectionStart());
        assertEquals(2, target.getSelectionEnd());
    }

    @Test
    public void testReversedSelectionReplacement() {
        target.setTextAndSelection("hello", 4, 1);

        assertTrue(pressDigit(KeyEvent.KEYCODE_3));
        assertEquals("hdo", target.getText());
        assertEquals(2, target.getSelectionStart());
        assertEquals(2, target.getSelectionEnd());
    }

    @Test
    public void testNegativeSelectionClampedToZero() {
        target.setTextAndSelection("abc", -1, -1);

        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("aabc", target.getText());
        assertEquals(1, target.getSelectionStart());
        assertEquals(1, target.getSelectionEnd());
    }

    @Test
    public void testTimeoutExpiryStartsFreshCharacter() {
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("a", target.getText());
        assertEquals(1, target.getSelectionStart());

        // Exactly at timeout boundary (>= MULTI_TAP_TIMEOUT_MS) commits and inserts new char
        clock.addAndGet(KeyHelper.MULTI_TAP_TIMEOUT_MS);
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("aa", target.getText());
        assertEquals(2, target.getSelectionStart());
    }

    @Test
    public void testNonDigitKeyResetsCycling() {
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("a", target.getText());

        clock.addAndGet(100L);
        assertFalse(handler.handleKey(target, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_DOWN));

        clock.addAndGet(100L);
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("aa", target.getText());
        assertEquals(2, target.getSelectionStart());
    }

    @Test
    public void testCursorMovementResetsCycling() {
        target.setTextAndSelection("xy", 2, 2);
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("xya", target.getText());
        assertEquals(3, target.getSelectionStart());

        // Cursor moved externally without a key event
        target.setSelection(1);
        clock.addAndGet(200L);
        assertTrue(pressDigit(KeyEvent.KEYCODE_2));
        assertEquals("xaya", target.getText());
        assertEquals(2, target.getSelectionStart());
    }

    @Test
    public void testNumpadDigitsAndActionUpConsumed() {
        assertTrue(pressDigit(KeyEvent.KEYCODE_NUMPAD_7));
        assertEquals("p", target.getText());

        // ACTION_UP is consumed without mutating text or resetting state
        assertTrue(handler.handleKey(target, KeyEvent.KEYCODE_NUMPAD_7, KeyEvent.ACTION_UP));
        assertEquals("p", target.getText());

        clock.addAndGet(200L);
        assertTrue(pressDigit(KeyEvent.KEYCODE_NUMPAD_7));
        assertEquals("q", target.getText());
        assertEquals(1, target.getSelectionStart());
    }

    private boolean pressDigit(final int keyCode) {
        return handler.handleKey(target, keyCode, KeyEvent.ACTION_DOWN);
    }

    private static final class FakeTarget implements KeyHelper.MultiTapTarget {
        private final StringBuilder buffer;
        private int selStart;
        private int selEnd;

        FakeTarget(final String initial) {
            this.buffer = new StringBuilder(initial);
            this.selStart = initial.length();
            this.selEnd = initial.length();
        }

        void setTextAndSelection(final String text, final int start, final int end) {
            buffer.setLength(0);
            buffer.append(text);
            selStart = start;
            selEnd = end;
        }

        String getText() {
            return buffer.toString();
        }

        @Override
        public int length() {
            return buffer.length();
        }

        @Override
        public int getSelectionStart() {
            return selStart;
        }

        @Override
        public int getSelectionEnd() {
            return selEnd;
        }

        @Override
        public void replace(final int start, final int end, final CharSequence text) {
            buffer.replace(start, end, text.toString());
        }

        @Override
        public void setSelection(final int index) {
            selStart = index;
            selEnd = index;
        }
    }
}
