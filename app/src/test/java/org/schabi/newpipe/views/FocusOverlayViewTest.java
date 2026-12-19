package org.schabi.newpipe.views;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroupOverlay;
import android.view.ViewTreeObserver;
import android.view.Window;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicReference;

public class FocusOverlayViewTest {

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
    public void setupOverlayIsIdempotentAcrossRepeatedStartCycles() {
        final Window window = mock(Window.class);
        final ViewGroup decor = mock(ViewGroup.class);
        final ViewGroupOverlay viewOverlay = mock(ViewGroupOverlay.class);
        final ViewTreeObserver observer = mock(ViewTreeObserver.class);
        final Window.Callback baseCallback = mock(Window.Callback.class);
        final FocusOverlayView overlay = mock(FocusOverlayView.class);
        final AtomicReference<Object> tagHolder = new AtomicReference<>();

        when(window.getDecorView()).thenReturn(decor);
        when(window.getCallback()).thenReturn(baseCallback);
        when(decor.getOverlay()).thenReturn(viewOverlay);
        when(decor.getViewTreeObserver()).thenReturn(observer);
        when(decor.getTag()).thenAnswer(invocation -> tagHolder.get());
        doAnswer(invocation -> {
            tagHolder.set(invocation.getArgument(0));
            return null;
        }).when(decor).setTag(any());

        // First attachment (initial DialogFragment.onStart)
        FocusOverlayView.setupOverlay(window, overlay);
        // Second attachment (repeated onStart after stop/start)
        FocusOverlayView.setupOverlay(window, overlay);

        verify(viewOverlay, times(1)).add(overlay);
        verify(observer, times(1)).addOnScrollChangedListener(overlay);
        verify(observer, times(1)).addOnGlobalFocusChangeListener(overlay);
        verify(observer, times(1)).addOnGlobalLayoutListener(overlay);
        verify(observer, times(1)).addOnTouchModeChangeListener(overlay);
        verify(observer, times(1)).addOnDrawListener(overlay);
        verify(window, times(1)).setCallback(any(SimpleWindowCallback.class));

        // setupFocusObserver(Dialog) should also short-circuit before touching dialog context
        final Dialog dialog = mock(Dialog.class);
        when(dialog.getWindow()).thenReturn(window);
        FocusOverlayView.setupFocusObserver(dialog);

        verify(dialog, never()).getContext();
        verify(decor, never()).getWindowVisibleDisplayFrame(any());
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
}
