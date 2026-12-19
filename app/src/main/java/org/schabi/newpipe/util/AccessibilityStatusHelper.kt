package org.schabi.newpipe.util

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import java.lang.ref.WeakReference

/**
 * Centralized accessibility status announcer using polite live regions, main-thread
 * debouncing, and programmatic state descriptions compatible with API 23+ (including
 * Android 8.1 Go / API 27 through Android 15 / API 35).
 */
class AccessibilityStatusHelper internal constructor(
    private val scheduler: Scheduler,
    private val viewAdapter: ViewAdapter
) {
    constructor() : this(MainHandlerScheduler(), AndroidViewAdapter())

    internal interface Scheduler {
        fun postDelayed(runnable: Runnable, delayMs: Long)
        fun removeCallbacks(runnable: Runnable)
        fun removeAllCallbacks()
    }

    internal interface ViewAdapter {
        fun setLiveRegion(view: View, mode: Int)
        fun setStateDescription(view: View, stateDescription: CharSequence?)
        fun setContentDescription(view: View, contentDescription: CharSequence?)
        fun setText(textView: TextView, text: CharSequence)
        fun isVisible(view: View): Boolean
        fun sendWindowContentChanged(view: View)
    }

    private class MainHandlerScheduler : Scheduler {
        private val handler = Handler(Looper.getMainLooper())

        override fun postDelayed(runnable: Runnable, delayMs: Long) {
            handler.postDelayed(runnable, delayMs)
        }

        override fun removeCallbacks(runnable: Runnable) {
            handler.removeCallbacks(runnable)
        }

        override fun removeAllCallbacks() {
            handler.removeCallbacksAndMessages(null)
        }
    }

    private class AndroidViewAdapter : ViewAdapter {
        override fun setLiveRegion(view: View, mode: Int) {
            ViewCompat.setAccessibilityLiveRegion(view, mode)
        }

        override fun setStateDescription(view: View, stateDescription: CharSequence?) {
            ViewCompat.setStateDescription(view, stateDescription)
        }

        override fun setContentDescription(view: View, contentDescription: CharSequence?) {
            view.contentDescription = contentDescription
        }

        override fun setText(textView: TextView, text: CharSequence) {
            textView.text = text
        }

        override fun isVisible(view: View): Boolean {
            return view.isVisible
        }

        override fun sendWindowContentChanged(view: View) {
            view.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        }
    }

    private class PendingTextEntry(
        var viewRef: WeakReference<TextView>,
        var latestText: CharSequence,
        var runnable: Runnable
    )

    private val pendingCallbacks = HashMap<String, Runnable>()
    private val pendingTextEntries = HashMap<String, PendingTextEntry>()
    private val activeBufferingKeys = HashSet<String>()
    private val recordedModeStates = HashMap<String, CharSequence>()
    private val userInitiatedKeys = HashSet<String>()

    private var lifecycleOwnerRef: WeakReference<LifecycleOwner>? = null
    private var lifecycleObserver: LifecycleEventObserver? = null
    private var attachedViewRef: WeakReference<View>? = null
    private var attachStateChangeListener: View.OnAttachStateChangeListener? = null

    /**
     * Cancels pending announcements when the [lifecycleOwner] stops or is destroyed.
     */
    fun attachToLifecycle(lifecycleOwner: LifecycleOwner) {
        detachLifecycle()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                cancelAll()
            } else if (event == Lifecycle.Event.ON_DESTROY) {
                release()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        lifecycleOwnerRef = WeakReference(lifecycleOwner)
        lifecycleObserver = observer
    }

    /**
     * Cancels pending announcements when [view] detaches from its window.
     */
    fun attachToView(view: View) {
        detachView()
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                // No-op
            }

            override fun onViewDetachedFromWindow(v: View) {
                cancelAll()
            }
        }
        view.addOnAttachStateChangeListener(listener)
        attachedViewRef = WeakReference(view)
        attachStateChangeListener = listener
    }

    /**
     * Immediately emits a polite live-region status update on [view].
     */
    fun announcePolite(key: String, view: View, message: CharSequence?) {
        cancel(key)
        if (message.isNullOrBlank()) {
            return
        }
        viewAdapter.setLiveRegion(view, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        viewAdapter.setContentDescription(view, message)
        viewAdapter.sendWindowContentChanged(view)
    }

    /**
     * Updates [textView]'s visible text immediately while coalescing polite live-region
     * announcements so TalkBack speaks at most once per [delayMs] during rapid updates
     * (such as seek bar scrubbing).
     */
    @JvmOverloads
    fun updateLiveTextDebounced(
        key: String,
        textView: TextView,
        text: CharSequence,
        delayMs: Long = DEFAULT_SEEK_DEBOUNCE_MS
    ) {
        viewAdapter.setLiveRegion(textView, ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE)
        viewAdapter.setText(textView, text)

        val existing = pendingTextEntries[key]
        if (existing != null) {
            existing.viewRef = WeakReference(textView)
            existing.latestText = text
            return
        }

        lateinit var entry: PendingTextEntry
        val runnable = Runnable {
            pendingTextEntries.remove(key)
            pendingCallbacks.remove(key)
            val target = entry.viewRef.get() ?: return@Runnable
            viewAdapter.setLiveRegion(target, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
            viewAdapter.setContentDescription(target, entry.latestText)
            viewAdapter.sendWindowContentChanged(target)
        }
        entry = PendingTextEntry(WeakReference(textView), text, runnable)
        pendingTextEntries[key] = entry
        pendingCallbacks[key] = runnable
        scheduler.postDelayed(runnable, delayMs)
    }

    /**
     * Cancels any pending debounced update for [key] and announces [text] immediately
     * on [textView] as a polite live region.
     */
    fun announceLiveTextNow(key: String, textView: TextView, text: CharSequence) {
        cancel(key)
        viewAdapter.setLiveRegion(textView, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        viewAdapter.setText(textView, text)
        viewAdapter.setContentDescription(textView, text)
        viewAdapter.sendWindowContentChanged(textView)
    }

    /**
     * Suppresses immediate live-region speech when a buffering indicator becomes visible,
     * and schedules a polite buffering announcement after [delayMs] of continuous buffering.
     * Repeated calls during the same active buffering session do not reset or duplicate
     * the announcement.
     */
    @JvmOverloads
    fun scheduleBufferingAnnouncement(
        key: String,
        view: View,
        message: CharSequence,
        delayMs: Long = DEFAULT_BUFFERING_DEBOUNCE_MS
    ) {
        if (activeBufferingKeys.contains(key)) {
            return
        }
        activeBufferingKeys.add(key)
        viewAdapter.setLiveRegion(view, ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE)

        val viewRef = WeakReference(view)
        val runnable = Runnable {
            pendingCallbacks.remove(key)
            val target = viewRef.get() ?: return@Runnable
            if (!activeBufferingKeys.contains(key) || !viewAdapter.isVisible(target)) {
                return@Runnable
            }
            viewAdapter.setLiveRegion(target, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
            viewAdapter.setContentDescription(target, message)
            viewAdapter.sendWindowContentChanged(target)
        }
        pendingCallbacks[key] = runnable
        scheduler.postDelayed(runnable, delayMs)
    }

    /**
     * Cancels any pending buffering announcement for [key] and clears active buffering state.
     */
    fun cancelBufferingAnnouncement(key: String, view: View?) {
        activeBufferingKeys.remove(key)
        cancel(key)
        if (view != null) {
            viewAdapter.setLiveRegion(view, ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE)
        }
    }

    /**
     * Marks the next state transition for [key] as user-initiated so [updateModeState]
     * emits a polite status announcement when the state changes.
     */
    fun markUserInitiated(key: String) {
        userInitiatedKeys.add(key)
    }

    /**
     * Updates the programmatic state description on [view] via [ViewCompat.setStateDescription].
     * Emits a polite live-region announcement only when:
     * 1. A baseline state has already been recorded for [key] (suppressing initial hydration),
     * 2. [stateDescription] differs from the previous state, and
     * 3. The change was marked user-initiated via [markUserInitiated].
     */
    fun updateModeState(key: String, view: View, stateDescription: CharSequence) {
        viewAdapter.setStateDescription(view, stateDescription)

        val previousState = recordedModeStates.put(key, stateDescription)
        val wasUserInitiated = userInitiatedKeys.remove(key)

        if (previousState != null && wasUserInitiated && previousState != stateDescription) {
            viewAdapter.setLiveRegion(view, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
            viewAdapter.sendWindowContentChanged(view)
        }
    }

    /**
     * Cancels any pending debounced callback associated with [key].
     */
    fun cancel(key: String) {
        pendingTextEntries.remove(key)
        val runnable = pendingCallbacks.remove(key)
        if (runnable != null) {
            scheduler.removeCallbacks(runnable)
        }
    }

    /**
     * Cancels all pending debounced callbacks and resets transient buffering/user-intent flags.
     */
    fun cancelAll() {
        scheduler.removeAllCallbacks()
        pendingCallbacks.clear()
        pendingTextEntries.clear()
        activeBufferingKeys.clear()
        userInitiatedKeys.clear()
    }

    /**
     * Cancels all pending callbacks, clears recorded state, and detaches lifecycle and view listeners.
     */
    fun release() {
        cancelAll()
        recordedModeStates.clear()
        detachLifecycle()
        detachView()
    }

    private fun detachLifecycle() {
        val owner = lifecycleOwnerRef?.get()
        val observer = lifecycleObserver
        if (owner != null && observer != null) {
            owner.lifecycle.removeObserver(observer)
        }
        lifecycleOwnerRef = null
        lifecycleObserver = null
    }

    private fun detachView() {
        val view = attachedViewRef?.get()
        val listener = attachStateChangeListener
        if (view != null && listener != null) {
            view.removeOnAttachStateChangeListener(listener)
        }
        attachedViewRef = null
        attachStateChangeListener = null
    }

    companion object {
        const val DEFAULT_SEEK_DEBOUNCE_MS: Long = 400L
        const val DEFAULT_BUFFERING_DEBOUNCE_MS: Long = 500L

        /**
         * Combines non-blank status segments into a single concise announcement string.
         */
        @JvmStatic
        fun combineStatusParts(vararg parts: CharSequence?): String {
            val builder = StringBuilder()
            for (part in parts) {
                val trimmed = part?.toString()?.trim()
                if (!trimmed.isNullOrEmpty()) {
                    if (builder.isNotEmpty()) {
                        builder.append(". ")
                    }
                    builder.append(trimmed)
                }
            }
            return builder.toString()
        }
    }
}
