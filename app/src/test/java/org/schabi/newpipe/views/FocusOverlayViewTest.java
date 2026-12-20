package org.schabi.newpipe.views;

import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroupOverlay;
import android.view.ViewTreeObserver;
import android.view.Window;

import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class FocusOverlayViewTest {

    private Paint rectPaint;
    private Rect focusRect;
    private Rect boundsRect;
    private Handler handler;
    private FocusOverlayView overlay;

    private Window window;
    private ViewGroup decor;
    private ViewGroupOverlay viewGroupOverlay;
    private ViewTreeObserver observer;
    private Window.Callback baseCallback;

    @Before
    public void setUp() {
        rectPaint = mock(Paint.class);
        focusRect = mock(Rect.class);
        boundsRect = mock(Rect.class);
        handler = mock(Handler.class);

        when(focusRect.width()).thenAnswer(inv -> focusRect.right - focusRect.left);
        doAnswer(inv -> {
            focusRect.left = 0;
            focusRect.top = 0;
            focusRect.right = 0;
            focusRect.bottom = 0;
            return null;
        }).when(focusRect).setEmpty();

        overlay = spy(new FocusOverlayView(rectPaint, focusRect, handler));
        doNothing().when(overlay).invalidateSelf();
        doReturn(boundsRect).when(overlay).getBounds();

        window = mock(Window.class);
        decor = mock(ViewGroup.class);
        viewGroupOverlay = mock(ViewGroupOverlay.class);
        observer = mock(ViewTreeObserver.class);
        baseCallback = mock(Window.Callback.class);

        when(window.getDecorView()).thenReturn(decor);
        when(decor.getOverlay()).thenReturn(viewGroupOverlay);
        when(decor.getViewTreeObserver()).thenReturn(observer);
        when(observer.isAlive()).thenReturn(true);
        when(window.getCallback()).thenReturn(baseCallback);
    }

    private View createShownView(final int left, final int top, final int right, final int bottom,
                                 final AtomicInteger visibleRectCalls) {
        final View view = mock(View.class);
        when(view.getWidth()).thenReturn(right - left);
        when(view.getHeight()).thenReturn(bottom - top);
        when(view.isShown()).thenReturn(true);
        when(view.getGlobalVisibleRect(any(Rect.class))).thenAnswer(inv -> {
            visibleRectCalls.incrementAndGet();
            final Rect out = inv.getArgument(0);
            out.left = left;
            out.top = top;
            out.right = right;
            out.bottom = bottom;
            return true;
        });
        return view;
    }

    @Test
    public void setupFocusObserverReturnsSafelyWhenDialogIsNull() {
        FocusOverlayView.setupFocusObserver((Dialog) null);
    }

    @Test
    public void setupFocusObserverReturnsSafelyWhenWindowIsNull() {
        final Dialog dialog = mock(Dialog.class);
        when(dialog.getWindow()).thenReturn(null);

        FocusOverlayView.setupFocusObserver(dialog);

        verify(dialog).getWindow();
        verify(dialog, never()).getContext();
    }

    @Test
    public void setupOverlayIsIdempotentAcrossRepeatedStartCyclesAndClearsTagOnDetach() {
        final AtomicReference<Object> tagHolder = new AtomicReference<>();
        when(decor.getTag()).thenAnswer(invocation -> tagHolder.get());
        doAnswer(invocation -> {
            tagHolder.set(invocation.getArgument(0));
            return null;
        }).when(decor).setTag(any());

        // First attachment (initial DialogFragment.onStart)
        FocusOverlayView.setupOverlay(window, overlay);
        // Second attachment (repeated onStart after stop/start while still attached)
        FocusOverlayView.setupOverlay(window, overlay);

        verify(viewGroupOverlay, times(1)).add(overlay);
        verify(observer, times(1)).addOnScrollChangedListener(overlay);
        verify(observer, times(1)).addOnGlobalFocusChangeListener(overlay);
        verify(observer, times(1)).addOnGlobalLayoutListener(overlay);
        verify(observer, times(1)).addOnTouchModeChangeListener(overlay);
        verify(observer, never()).addOnDrawListener(any());
        verify(window, times(1)).setCallback(any(SimpleWindowCallback.class));

        final ArgumentCaptor<View.OnAttachStateChangeListener> attachCaptor =
                ArgumentCaptor.forClass(View.OnAttachStateChangeListener.class);
        verify(decor, times(1)).addOnAttachStateChangeListener(attachCaptor.capture());

        // setupFocusObserver(Dialog) should also short-circuit before touching dialog context
        final Dialog dialog = mock(Dialog.class);
        when(dialog.getWindow()).thenReturn(window);
        FocusOverlayView.setupFocusObserver(dialog);

        verify(dialog, never()).getContext();
        verify(decor, never()).getWindowVisibleDisplayFrame(any());

        // Detaching the decor view clears the tag so a later re-attachment can set up a new overlay
        attachCaptor.getValue().onViewDetachedFromWindow(decor);
        final FocusOverlayView replacementOverlay =
                spy(new FocusOverlayView(rectPaint, focusRect, handler));
        doNothing().when(replacementOverlay).invalidateSelf();
        doReturn(boundsRect).when(replacementOverlay).getBounds();
        FocusOverlayView.setupOverlay(window, replacementOverlay);

        verify(viewGroupOverlay, times(1)).add(replacementOverlay);
    }

    @Test
    public void clearFocusObstaclesContinuesTraversingChildrenOfKeyboardNavigationCluster() {
        final ViewGroup appBarLayout = mock(ViewGroup.class);
        final ViewGroup toolbar = mock(ViewGroup.class);
        final ViewGroup actionMenuView = mock(ViewGroup.class);
        final View menuItemView = mock(View.class);

        when(appBarLayout.isKeyboardNavigationCluster()).thenReturn(true);
        when(appBarLayout.getChildCount()).thenReturn(1);
        when(appBarLayout.getChildAt(0)).thenReturn(toolbar);

        when(toolbar.isKeyboardNavigationCluster()).thenReturn(true);
        when(toolbar.getChildCount()).thenReturn(1);
        when(toolbar.getChildAt(0)).thenReturn(actionMenuView);

        when(actionMenuView.isKeyboardNavigationCluster()).thenReturn(false);
        when(actionMenuView.getChildCount()).thenReturn(1);
        when(actionMenuView.getChildAt(0)).thenReturn(menuItemView);

        FocusOverlayView.clearFocusObstacles(appBarLayout);

        verify(appBarLayout).setTouchscreenBlocksFocus(false);
        verify(appBarLayout).setKeyboardNavigationCluster(false);

        verify(toolbar).setTouchscreenBlocksFocus(false);
        verify(toolbar).setKeyboardNavigationCluster(false);

        verify(actionMenuView).setTouchscreenBlocksFocus(false);
        verify(actionMenuView, never()).setKeyboardNavigationCluster(false);
    }

    @Test
    public void doesNotImplementOrRegisterOnDrawListener() {
        assertFalse(ViewTreeObserver.OnDrawListener.class.isAssignableFrom(FocusOverlayView.class));

        when(decor.isInTouchMode()).thenReturn(false);
        FocusOverlayView.setupOverlay(window, overlay);

        verify(observer).addOnScrollChangedListener(overlay);
        verify(observer).addOnGlobalFocusChangeListener(overlay);
        verify(observer).addOnGlobalLayoutListener(overlay);
        verify(observer).addOnTouchModeChangeListener(overlay);
        verify(observer, never()).addOnDrawListener(any());
    }

    @Test
    public void touchModeInitializedFromDecorWhenFocusedChildIsNull() {
        when(decor.isInTouchMode()).thenReturn(true);
        when(decor.getFocusedChild()).thenReturn(null);

        FocusOverlayView.setupOverlay(window, overlay);

        final AtomicInteger rectCalls = new AtomicInteger();
        final View focusedView = createShownView(10, 20, 110, 70, rectCalls);

        overlay.onGlobalFocusChanged(null, focusedView);
        overlay.onGlobalLayout();
        overlay.onScrollChanged();

        final KeyEvent downEvent = mock(KeyEvent.class);
        when(downEvent.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        overlay.onKey(downEvent);

        assertEquals(0, rectCalls.get());
        verify(handler, never()).sendEmptyMessageDelayed(anyInt(), anyLong());
        verify(handler, never()).removeMessages(anyInt());
    }

    @Test
    public void touchModeTransitionClearsAndRestoresHighlight() {
        final AtomicInteger rectCalls = new AtomicInteger();
        final View focusedView = createShownView(10, 20, 110, 70, rectCalls);

        overlay.onGlobalFocusChanged(null, focusedView);
        assertEquals(1, rectCalls.get());

        final Canvas canvas = mock(Canvas.class);
        overlay.draw(canvas);
        verify(canvas, times(1)).drawRect(focusRect, rectPaint);

        reset(handler, overlay, canvas);
        doNothing().when(overlay).invalidateSelf();
        doReturn(boundsRect).when(overlay).getBounds();

        // Entering touch mode cancels pending messages, invalidates, and skips drawing.
        overlay.onTouchModeChanged(true);
        verify(handler).removeMessages(0);
        verify(overlay).invalidateSelf();
        assertEquals(1, rectCalls.get());

        overlay.draw(canvas);
        verify(canvas, never()).drawRect(any(Rect.class), any(Paint.class));

        // Leaving touch mode recalculates rect and invalidates so highlight reappears.
        reset(overlay);
        doNothing().when(overlay).invalidateSelf();
        doReturn(boundsRect).when(overlay).getBounds();

        overlay.onTouchModeChanged(false);
        assertEquals(2, rectCalls.get());
        verify(overlay).invalidateSelf();

        overlay.draw(canvas);
        verify(canvas, times(1)).drawRect(focusRect, rectPaint);
    }

    @Test
    public void deduplicatesDelayedHandlerMessagesAcrossEvents() {
        final AtomicInteger rectCalls = new AtomicInteger();
        final View focusedView = createShownView(0, 0, 80, 40, rectCalls);

        overlay.onGlobalFocusChanged(null, focusedView);
        overlay.onGlobalLayout();
        overlay.onScrollChanged();

        final KeyEvent downEvent = mock(KeyEvent.class);
        when(downEvent.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        overlay.onKey(downEvent);

        final KeyEvent upEvent = mock(KeyEvent.class);
        when(upEvent.getAction()).thenReturn(KeyEvent.ACTION_UP);
        overlay.onKey(upEvent);

        final InOrder order = inOrder(handler);
        order.verify(handler).removeMessages(0);
        order.verify(handler).sendEmptyMessageDelayed(0, 1000L);
        order.verify(handler).removeMessages(0);
        order.verify(handler).sendEmptyMessageDelayed(0, 1000L);
        order.verify(handler).removeMessages(0);
        order.verify(handler).sendEmptyMessageDelayed(0, 1000L);
        order.verify(handler).removeMessages(0);
        order.verify(handler).sendEmptyMessageDelayed(0, 100L);
        order.verifyNoMoreInteractions();
    }

    @Test
    public void measuresZeroIdleFrameTraversalsAndBoundedKeyBurstWork() {
        final AtomicInteger rectCalls = new AtomicInteger();
        final View focusedView = createShownView(5, 5, 105, 55, rectCalls);

        when(decor.isInTouchMode()).thenReturn(false);
        FocusOverlayView.setupOverlay(window, overlay);
        overlay.onGlobalFocusChanged(null, focusedView);
        assertEquals(1, rectCalls.get());

        // Simulate 60 idle frames: without OnDrawListener, draw() never triggers updateRect().
        final Canvas canvas = mock(Canvas.class);
        for (int frame = 0; frame < 60; frame++) {
            overlay.draw(canvas);
        }
        assertEquals("Idle frames must cause zero getGlobalVisibleRect calls",
                1, rectCalls.get());

        // Simulate a burst of 10 D-pad key presses; each deduplicates the delayed message.
        reset(handler);
        final KeyEvent downEvent = mock(KeyEvent.class);
        when(downEvent.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        for (int i = 0; i < 10; i++) {
            overlay.onKey(downEvent);
        }
        assertEquals(11, rectCalls.get());
        verify(handler, times(10)).removeMessages(0);
        verify(handler, times(10)).sendEmptyMessageDelayed(0, 100L);
    }

    @Test
    public void staticHandlerUpdatesRectViaWeakReference() {
        final AtomicInteger rectCalls = new AtomicInteger();
        final View focusedView = createShownView(15, 25, 115, 75, rectCalls);
        overlay.onGlobalFocusChanged(null, focusedView);
        assertEquals(1, rectCalls.get());

        final FocusOverlayView.UpdateRectHandler updateHandler =
                new FocusOverlayView.UpdateRectHandler(mock(Looper.class), overlay);
        updateHandler.handleMessage(mock(Message.class));

        assertEquals(2, rectCalls.get());
    }

    @Test
    public void detachesListenersRestoresCallbackAndIgnoresPostDetachEvents() {
        when(decor.isInTouchMode()).thenReturn(false);
        FocusOverlayView.setupOverlay(window, overlay);

        final ArgumentCaptor<Window.Callback> callbackCaptor =
                ArgumentCaptor.forClass(Window.Callback.class);
        verify(window).setCallback(callbackCaptor.capture());
        final Window.Callback wrappedCallback = callbackCaptor.getValue();
        when(window.getCallback()).thenReturn(wrappedCallback);

        final ArgumentCaptor<View.OnAttachStateChangeListener> attachCaptor =
                ArgumentCaptor.forClass(View.OnAttachStateChangeListener.class);
        verify(decor).addOnAttachStateChangeListener(attachCaptor.capture());
        final View.OnAttachStateChangeListener attachListener = attachCaptor.getValue();

        final AtomicInteger rectCalls = new AtomicInteger();
        final View focusedView = createShownView(10, 10, 90, 50, rectCalls);
        overlay.onGlobalFocusChanged(null, focusedView);
        assertEquals(1, rectCalls.get());

        reset(handler);
        attachListener.onViewDetachedFromWindow(decor);

        verify(handler).removeCallbacksAndMessages(null);
        verify(observer).removeOnScrollChangedListener(overlay);
        verify(observer).removeOnGlobalFocusChangeListener(overlay);
        verify(observer).removeOnGlobalLayoutListener(overlay);
        verify(observer).removeOnTouchModeChangeListener(overlay);
        verify(viewGroupOverlay).remove(overlay);
        verify(window).setCallback(baseCallback);
        verify(decor).removeOnAttachStateChangeListener(attachListener);

        // Post-detach callbacks must be no-ops while wrappedCallback still delegates keys.
        final KeyEvent downEvent = mock(KeyEvent.class);
        when(downEvent.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        when(baseCallback.dispatchKeyEvent(downEvent)).thenReturn(true);

        overlay.onGlobalFocusChanged(null, focusedView);
        overlay.onGlobalLayout();
        overlay.onScrollChanged();
        overlay.onTouchModeChanged(false);
        wrappedCallback.dispatchKeyEvent(downEvent);

        verify(baseCallback).dispatchKeyEvent(downEvent);
        assertEquals(1, rectCalls.get());
        verify(handler, never()).sendEmptyMessageDelayed(anyInt(), anyLong());
    }

    @Test
    public void detachSkipsDeadObserverAndPreservesReplacedWindowCallback() {
        when(decor.isInTouchMode()).thenReturn(false);
        FocusOverlayView.setupOverlay(window, overlay);

        final ArgumentCaptor<View.OnAttachStateChangeListener> attachCaptor =
                ArgumentCaptor.forClass(View.OnAttachStateChangeListener.class);
        verify(decor).addOnAttachStateChangeListener(attachCaptor.capture());
        final View.OnAttachStateChangeListener attachListener = attachCaptor.getValue();

        when(observer.isAlive()).thenReturn(false);
        final Window.Callback externalCallback = mock(Window.Callback.class);
        when(window.getCallback()).thenReturn(externalCallback);

        reset(window);
        when(window.getCallback()).thenReturn(externalCallback);

        attachListener.onViewDetachedFromWindow(decor);

        verify(observer, never()).removeOnScrollChangedListener(any());
        verify(observer, never()).removeOnGlobalFocusChangeListener(any());
        verify(observer, never()).removeOnGlobalLayoutListener(any());
        verify(observer, never()).removeOnTouchModeChangeListener(any());
        verify(window, never()).setCallback(any());
        verify(viewGroupOverlay).remove(overlay);
        verify(decor).removeOnAttachStateChangeListener(attachListener);
    }
}
