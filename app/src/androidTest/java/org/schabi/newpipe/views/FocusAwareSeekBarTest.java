package org.schabi.newpipe.views;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.SeekBar;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.MediumTest;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Instrumented tests for {@link FocusAwareSeekBar}.
 */
@MediumTest
@RunWith(AndroidJUnit4.class)
public class FocusAwareSeekBarTest {
    private static final long WAIT_TIMEOUT_MS =
            FocusAwareSeekBar.DPAD_SEEK_COMMIT_DELAY_MS + 2000L;
    private static final long NO_FIRE_WAIT_MS =
            FocusAwareSeekBar.DPAD_SEEK_COMMIT_DELAY_MS + 200L;

    private TestableFocusAwareSeekBar seekBar;
    private RecordingSeekBarChangeListener listener;

    @Before
    public void setUp() {
        final Context themedContext = new ContextThemeWrapper(
                ApplicationProvider.getApplicationContext(),
                androidx.appcompat.R.style.Theme_AppCompat);
        listener = new RecordingSeekBarChangeListener();
        runOnMainSync(() -> {
            seekBar = new TestableFocusAwareSeekBar(themedContext);
            seekBar.setMax(100);
            seekBar.setKeyProgressIncrement(10);
            seekBar.setProgress(20);
            seekBar.setOnSeekBarChangeListener(listener);
        });
    }

    @After
    public void tearDown() {
        runOnMainSync(() -> seekBar.simulateDetach());
    }

    @Test
    public void singleDpadStepAutoCommitsAfterDebounce() throws InterruptedException {
        runOnMainSync(() -> tapKey(KeyEvent.KEYCODE_DPAD_RIGHT));

        assertEquals(1, listener.startCount.get());
        assertEquals(0, listener.stopCount.get());

        assertTrue("Expected onStopTrackingTouch after debounce",
                listener.stopLatch.await(WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS));
        assertEquals(1, listener.startCount.get());
        assertEquals(1, listener.stopCount.get());
        assertEquals(30, seekBar.getProgress());
    }

    @Test
    public void rapidRepeatedTapsBatchIntoSingleCommit() throws InterruptedException {
        runOnMainSync(() -> tapKey(KeyEvent.KEYCODE_DPAD_RIGHT));
        Thread.sleep(100L);
        assertEquals(0, listener.stopCount.get());

        runOnMainSync(() -> tapKey(KeyEvent.KEYCODE_DPAD_RIGHT));
        Thread.sleep(100L);
        assertEquals(0, listener.stopCount.get());

        runOnMainSync(() -> tapKey(KeyEvent.KEYCODE_DPAD_RIGHT));

        assertTrue("Expected batched onStopTrackingTouch after final tap",
                listener.stopLatch.await(WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS));
        assertEquals(1, listener.startCount.get());
        assertEquals(1, listener.stopCount.get());
        assertEquals(50, seekBar.getProgress());
    }

    @Test
    public void keyUpAtBoundaryRefreshesDebounceAndCommits() throws InterruptedException {
        runOnMainSync(() -> {
            seekBar.setProgress(90);
            // First step reaches max (100) and starts seeking
            seekBar.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,
                    new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
            // Additional press at max does not change progress, then key release refreshes timer
            seekBar.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,
                    new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
            seekBar.onKeyUp(KeyEvent.KEYCODE_DPAD_RIGHT,
                    new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT));
        });

        assertTrue("Expected onStopTrackingTouch after keyUp at max boundary",
                listener.stopLatch.await(WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS));
        assertEquals(1, listener.startCount.get());
        assertEquals(1, listener.stopCount.get());
        assertEquals(100, seekBar.getProgress());
    }

    @Test
    public void confirmKeyCommitsImmediatelyOnce() throws InterruptedException {
        runOnMainSync(() -> {
            tapKey(KeyEvent.KEYCODE_DPAD_RIGHT);
            seekBar.onKeyDown(KeyEvent.KEYCODE_DPAD_CENTER,
                    new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
        });

        assertEquals(1, listener.startCount.get());
        assertEquals(1, listener.stopCount.get());

        Thread.sleep(NO_FIRE_WAIT_MS);
        runOnMainSync(() -> { });

        assertEquals(1, listener.stopCount.get());
    }

    @Test
    public void focusLossCommitsImmediatelyOnce() throws InterruptedException {
        runOnMainSync(() -> {
            tapKey(KeyEvent.KEYCODE_DPAD_RIGHT);
            seekBar.simulateFocusLoss();
        });

        assertEquals(1, listener.startCount.get());
        assertEquals(1, listener.stopCount.get());

        Thread.sleep(NO_FIRE_WAIT_MS);
        runOnMainSync(() -> { });

        assertEquals(1, listener.stopCount.get());
    }

    @Test
    public void detachCancelsPendingDebounceCommit() throws InterruptedException {
        runOnMainSync(() -> {
            tapKey(KeyEvent.KEYCODE_DPAD_RIGHT);
            seekBar.simulateDetach();
        });

        assertEquals(1, listener.startCount.get());
        assertEquals(0, listener.stopCount.get());

        Thread.sleep(NO_FIRE_WAIT_MS);
        runOnMainSync(() -> { });

        assertEquals(0, listener.stopCount.get());
    }

    @Test
    public void replacingListenerCancelsPendingDebounceCommit() throws InterruptedException {
        final RecordingSeekBarChangeListener newListener = new RecordingSeekBarChangeListener();
        runOnMainSync(() -> {
            tapKey(KeyEvent.KEYCODE_DPAD_RIGHT);
            seekBar.setOnSeekBarChangeListener(newListener);
        });

        Thread.sleep(NO_FIRE_WAIT_MS);
        runOnMainSync(() -> { });

        assertEquals(0, listener.stopCount.get());
        assertEquals(0, newListener.stopCount.get());
    }

    private void tapKey(final int keyCode) {
        seekBar.onKeyDown(keyCode, new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
        seekBar.onKeyUp(keyCode, new KeyEvent(KeyEvent.ACTION_UP, keyCode));
    }

    private static void runOnMainSync(final Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
    }

    private static final class RecordingSeekBarChangeListener
            implements SeekBar.OnSeekBarChangeListener {
        final AtomicInteger startCount = new AtomicInteger();
        final AtomicInteger stopCount = new AtomicInteger();
        final CountDownLatch stopLatch = new CountDownLatch(1);

        @Override
        public void onProgressChanged(final SeekBar seekBar, final int progress,
                                      final boolean fromUser) {
            // No-op
        }

        @Override
        public void onStartTrackingTouch(final SeekBar seekBar) {
            startCount.incrementAndGet();
        }

        @Override
        public void onStopTrackingTouch(final SeekBar seekBar) {
            stopCount.incrementAndGet();
            stopLatch.countDown();
        }
    }

    private static final class TestableFocusAwareSeekBar extends FocusAwareSeekBar {
        private final Handler mainHandler = new Handler(Looper.getMainLooper());
        private boolean inTouchMode;

        TestableFocusAwareSeekBar(final Context context) {
            super(context);
        }

        @Override
        public boolean isInTouchMode() {
            return inTouchMode;
        }

        @Override
        public boolean postDelayed(final Runnable action, final long delayMillis) {
            return mainHandler.postDelayed(action, delayMillis);
        }

        @Override
        public boolean removeCallbacks(final Runnable action) {
            mainHandler.removeCallbacks(action);
            return true;
        }

        void simulateFocusLoss() {
            onFocusChanged(false, View.FOCUS_DOWN, null);
        }

        void simulateDetach() {
            onDetachedFromWindow();
        }
    }
}
