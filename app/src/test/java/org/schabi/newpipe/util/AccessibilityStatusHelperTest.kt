package org.schabi.newpipe.util

import android.view.View
import android.widget.TextView
import androidx.core.view.ViewCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock

class AccessibilityStatusHelperTest {
    private lateinit var scheduler: FakeScheduler
    private lateinit var viewAdapter: FakeViewAdapter
    private lateinit var helper: AccessibilityStatusHelper
    private lateinit var mockView: View
    private lateinit var mockTextView: TextView

    @Before
    fun setUp() {
        scheduler = FakeScheduler()
        viewAdapter = FakeViewAdapter()
        helper = AccessibilityStatusHelper(scheduler, viewAdapter)
        mockView = mock(View::class.java)
        mockTextView = mock(TextView::class.java)
    }

    @Test
    fun `updateLiveTextDebounced coalesces rapid scrub updates within 400ms`() {
        helper.updateLiveTextDebounced("seek", mockTextView, "0:10", 400L)
        scheduler.advanceBy(100L)
        helper.updateLiveTextDebounced("seek", mockTextView, "0:20", 400L)
        scheduler.advanceBy(150L)
        helper.updateLiveTextDebounced("seek", mockTextView, "0:30", 400L)

        // Visual text updated immediately, no live announcement yet
        assertEquals("0:30", viewAdapter.texts[mockTextView])
        assertEquals(0, viewAdapter.announcements.size)

        // At 400ms total elapsed, single polite announcement fires with latest text
        scheduler.advanceBy(150L)
        assertEquals(1, viewAdapter.announcements.size)
        assertEquals("0:30", viewAdapter.contentDescriptions[mockTextView])
        assertEquals(
            ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE,
            viewAdapter.liveRegions[mockTextView]
        )
    }

    @Test
    fun `announceLiveTextNow cancels pending debounce and announces final position immediately`() {
        helper.updateLiveTextDebounced("seek", mockTextView, "0:10", 400L)
        scheduler.advanceBy(100L)

        helper.announceLiveTextNow("seek", mockTextView, "0:25")
        assertEquals(1, viewAdapter.announcements.size)
        assertEquals("0:25", viewAdapter.texts[mockTextView])
        assertEquals("0:25", viewAdapter.contentDescriptions[mockTextView])

        // Advancing past original 400ms timer must not emit a duplicate announcement
        scheduler.advanceBy(500L)
        assertEquals(1, viewAdapter.announcements.size)
    }

    @Test
    fun `scheduleBufferingAnnouncement cancels if playback resumes before 500ms`() {
        viewAdapter.visibleViews.add(mockView)
        helper.scheduleBufferingAnnouncement("buffering", mockView, "Buffering", 500L)

        assertEquals(
            ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE,
            viewAdapter.liveRegions[mockView]
        )
        scheduler.advanceBy(300L)
        helper.cancelBufferingAnnouncement("buffering", mockView)

        scheduler.advanceBy(500L)
        assertTrue(viewAdapter.announcements.isEmpty())
    }

    @Test
    fun `scheduleBufferingAnnouncement announces once after 500ms of continuous buffering`() {
        viewAdapter.visibleViews.add(mockView)
        helper.scheduleBufferingAnnouncement("buffering", mockView, "Buffering", 500L)
        scheduler.advanceBy(200L)
        // Repeated call during same buffering stall must not reset or duplicate
        helper.scheduleBufferingAnnouncement("buffering", mockView, "Buffering", 500L)
        assertEquals(0, viewAdapter.announcements.size)

        scheduler.advanceBy(300L)
        assertEquals(1, viewAdapter.announcements.size)
        assertEquals("Buffering", viewAdapter.contentDescriptions[mockView])
        assertEquals(
            ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE,
            viewAdapter.liveRegions[mockView]
        )

        // Calling again while still buffering must not duplicate
        helper.scheduleBufferingAnnouncement("buffering", mockView, "Buffering", 500L)
        scheduler.advanceBy(500L)
        assertEquals(1, viewAdapter.announcements.size)
    }

    @Test
    fun `scheduleBufferingAnnouncement does not announce when view is no longer visible`() {
        viewAdapter.visibleViews.add(mockView)
        helper.scheduleBufferingAnnouncement("buffering", mockView, "Buffering", 500L)
        viewAdapter.visibleViews.remove(mockView)

        scheduler.advanceBy(500L)
        assertTrue(viewAdapter.announcements.isEmpty())
    }

    @Test
    fun `updateModeState suppresses initial hydration and announces only user-initiated changes`() {
        // Initial hydration: sets stateDescription without announcing
        helper.updateModeState("repeat", mockView, "Repeat off")
        assertEquals("Repeat off", viewAdapter.stateDescriptions[mockView])
        assertEquals(0, viewAdapter.announcements.size)

        // Non-user-initiated update: updates stateDescription without announcing
        helper.updateModeState("repeat", mockView, "Repeat one")
        assertEquals("Repeat one", viewAdapter.stateDescriptions[mockView])
        assertEquals(0, viewAdapter.announcements.size)

        // User-initiated update to same state: does not announce
        helper.markUserInitiated("repeat")
        helper.updateModeState("repeat", mockView, "Repeat one")
        assertEquals(0, viewAdapter.announcements.size)

        // User-initiated change to new state: announces once
        helper.markUserInitiated("repeat")
        helper.updateModeState("repeat", mockView, "Repeat all")
        assertEquals("Repeat all", viewAdapter.stateDescriptions[mockView])
        assertEquals(1, viewAdapter.announcements.size)
        assertEquals(
            ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE,
            viewAdapter.liveRegions[mockView]
        )

        // Subsequent non-user update does not reuse consumed user-initiated flag
        helper.updateModeState("repeat", mockView, "Repeat off")
        assertEquals(1, viewAdapter.announcements.size)
    }

    @Test
    fun `cancelAll and release clear all pending debounced tasks`() {
        viewAdapter.visibleViews.add(mockView)
        helper.updateLiveTextDebounced("seek", mockTextView, "1:00", 400L)
        helper.scheduleBufferingAnnouncement("buffering", mockView, "Buffering", 500L)

        helper.cancelAll()
        scheduler.advanceBy(1000L)
        assertTrue(viewAdapter.announcements.isEmpty())

        helper.updateLiveTextDebounced("seek", mockTextView, "2:00", 400L)
        helper.release()
        scheduler.advanceBy(1000L)
        assertTrue(viewAdapter.announcements.isEmpty())
    }

    @Test
    fun `combineStatusParts joins non-blank segments cleanly`() {
        assertEquals(
            "Network error. YouTube provides this reason:. Video unavailable",
            AccessibilityStatusHelper.combineStatusParts(
                "Network error",
                "  YouTube provides this reason:  ",
                "Video unavailable"
            )
        )
        assertEquals(
            "General error",
            AccessibilityStatusHelper.combineStatusParts("General error", null, "   ")
        )
        assertEquals(
            "",
            AccessibilityStatusHelper.combineStatusParts(null, "", "  ")
        )
    }

    private class FakeScheduler : AccessibilityStatusHelper.Scheduler {
        private data class ScheduledTask(val runnable: Runnable, val runAtMs: Long)

        private var nowMs: Long = 0L
        private val tasks = ArrayList<ScheduledTask>()

        override fun postDelayed(runnable: Runnable, delayMs: Long) {
            tasks.add(ScheduledTask(runnable, nowMs + delayMs))
        }

        override fun removeCallbacks(runnable: Runnable) {
            tasks.removeAll { it.runnable === runnable }
        }

        override fun removeAllCallbacks() {
            tasks.clear()
        }

        fun advanceBy(deltaMs: Long) {
            nowMs += deltaMs
            while (true) {
                val due = tasks
                    .filter { it.runAtMs <= nowMs }
                    .minByOrNull { it.runAtMs } ?: break
                tasks.remove(due)
                due.runnable.run()
            }
        }
    }

    private class FakeViewAdapter : AccessibilityStatusHelper.ViewAdapter {
        val liveRegions = HashMap<View, Int>()
        val stateDescriptions = HashMap<View, CharSequence?>()
        val contentDescriptions = HashMap<View, CharSequence?>()
        val texts = HashMap<TextView, CharSequence>()
        val visibleViews = HashSet<View>()
        val announcements = ArrayList<View>()

        override fun setLiveRegion(view: View, mode: Int) {
            liveRegions[view] = mode
        }

        override fun setStateDescription(view: View, stateDescription: CharSequence?) {
            stateDescriptions[view] = stateDescription
        }

        override fun setContentDescription(view: View, contentDescription: CharSequence?) {
            contentDescriptions[view] = contentDescription
        }

        override fun setText(textView: TextView, text: CharSequence) {
            texts[textView] = text
        }

        override fun isVisible(view: View): Boolean {
            return visibleViews.contains(view)
        }

        override fun sendWindowContentChanged(view: View) {
            announcements.add(view)
        }
    }
}
