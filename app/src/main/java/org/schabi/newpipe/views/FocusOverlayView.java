/*
 * Copyright 2019 Alexander Rvachev <rvacheva@nxt.ru>
 * FocusOverlayView.java is part of NewPipe
 *
 * License: GPL-3.0+
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.schabi.newpipe.views;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.VisibleForTesting;

import org.schabi.newpipe.R;

import java.lang.ref.WeakReference;

public final class FocusOverlayView extends Drawable implements
        ViewTreeObserver.OnGlobalFocusChangeListener,
        ViewTreeObserver.OnGlobalLayoutListener,
        ViewTreeObserver.OnScrollChangedListener,
        ViewTreeObserver.OnTouchModeChangeListener {

    private static final int MSG_UPDATE_RECT = 0;
    private static final long DELAY_LAYOUT_MS = 1000;
    private static final long DELAY_KEY_MS = 100;

    private static final Object FOCUS_OVERLAY_TAG = new Object();

    private boolean isInTouchMode;
    private boolean detached;

    private final Rect focusRect;

    private final Paint rectPaint;

    private final Handler animator;

    private WeakReference<View> focused;

    @VisibleForTesting
    static final class UpdateRectHandler extends Handler {
        private final WeakReference<FocusOverlayView> overlayRef;

        UpdateRectHandler(final Looper looper, final FocusOverlayView overlay) {
            super(looper);
            this.overlayRef = new WeakReference<>(overlay);
        }

        @Override
        public void handleMessage(@NonNull final Message msg) {
            final FocusOverlayView overlay = overlayRef.get();
            if (overlay != null) {
                overlay.updateRect();
            }
        }
    }

    public FocusOverlayView(final Context context) {
        this.focusRect = new Rect();
        this.rectPaint = new Paint();
        this.animator = new UpdateRectHandler(Looper.getMainLooper(), this);
        rectPaint.setStyle(Paint.Style.STROKE);
        // FlipPipe: upstream's 2px white stroke is invisible on light
        // themes at flip-phone density; use the red accent (visible on
        // light and dark) at a density-scaled width.
        rectPaint.setStrokeWidth(2 * context.getResources().getDisplayMetrics().density);
        rectPaint.setColor(context.getResources()
                .getColor(R.color.light_settings_accent_color));
    }

    @VisibleForTesting
    FocusOverlayView(final Paint rectPaint, final Rect focusRect, final Handler animator) {
        this.rectPaint = rectPaint;
        this.focusRect = focusRect;
        this.animator = animator;
    }

    @Override
    public void onGlobalFocusChanged(final View oldFocus, final View newFocus) {
        if (detached) {
            return;
        }

        if (newFocus != null) {
            focused = new WeakReference<>(newFocus);
        } else {
            focused = null;
        }

        updateRect();

        scheduleDelayedUpdate(DELAY_LAYOUT_MS);
    }

    private boolean updateRect() {
        if (isInTouchMode || detached) {
            return false;
        }

        final View focusedView = focused == null ? null : this.focused.get();

        final int l = focusRect.left;
        final int r = focusRect.right;
        final int t = focusRect.top;
        final int b = focusRect.bottom;

        if (focusedView != null && isShown(focusedView)) {
            focusedView.getGlobalVisibleRect(focusRect);
        }

        if (shouldClearFocusRect(focusedView, focusRect)) {
            focusRect.setEmpty();
        }

        if (l != focusRect.left || r != focusRect.right
                || t != focusRect.top || b != focusRect.bottom) {
            invalidateSelf();
            return true;
        }
        return false;
    }

    private void scheduleDelayedUpdate(final long delayMs) {
        if (isInTouchMode || detached) {
            return;
        }

        animator.removeMessages(MSG_UPDATE_RECT);
        animator.sendEmptyMessageDelayed(MSG_UPDATE_RECT, delayMs);
    }

    private void detach() {
        detached = true;
        animator.removeCallbacksAndMessages(null);
        focused = null;
    }

    private boolean isShown(@NonNull final View view) {
        return view.getWidth() != 0 && view.getHeight() != 0 && view.isShown();
    }

    @Override
    public void onScrollChanged() {
        if (detached) {
            return;
        }

        updateRect();

        scheduleDelayedUpdate(DELAY_LAYOUT_MS);
    }

    @Override
    public void onGlobalLayout() {
        if (detached) {
            return;
        }

        updateRect();

        scheduleDelayedUpdate(DELAY_LAYOUT_MS);
    }

    @Override
    public void onTouchModeChanged(final boolean inTouchMode) {
        if (detached) {
            return;
        }

        this.isInTouchMode = inTouchMode;

        if (inTouchMode) {
            animator.removeMessages(MSG_UPDATE_RECT);
            invalidateSelf();
        } else {
            if (!updateRect()) {
                invalidateSelf();
            }
        }
    }

    public void setCurrentFocus(final View newFocus) {
        if (detached || newFocus == null) {
            return;
        }

        this.isInTouchMode = newFocus.isInTouchMode();

        onGlobalFocusChanged(null, newFocus);
    }

    @Override
    public void draw(@NonNull final Canvas canvas) {
        if (!detached && !isInTouchMode && focusRect.width() != 0) {
            canvas.drawRect(focusRect, rectPaint);
        }
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSPARENT;
    }

    @Override
    public void setAlpha(final int alpha) {
    }

    @Override
    public void setColorFilter(final ColorFilter colorFilter) {
    }

    /*
     * When any view in the player looses it's focus (after setVisibility(GONE)) the focus gets
     * added to the whole fragment which has a width and height equal to the window frame.
     * The easiest way to avoid the unneeded frame is to skip highlighting of rect that is
     * equal to the overlayView bounds
     * */
    private boolean shouldClearFocusRect(@Nullable final View focusedView, final Rect focusedRect) {
        return focusedView == null || focusedRect.equals(getBounds());
    }

    public static void setupFocusObserver(@Nullable final Dialog dialog) {
        if (dialog == null) {
            return;
        }

        final Window window = dialog.getWindow();
        if (window == null) {
            return;
        }

        final View decor = window.getDecorView();
        if (FOCUS_OVERLAY_TAG.equals(decor.getTag())) {
            return;
        }

        final Rect displayRect = new Rect();
        decor.getWindowVisibleDisplayFrame(displayRect);

        final FocusOverlayView overlay = new FocusOverlayView(dialog.getContext());
        overlay.setBounds(0, 0, displayRect.width(), displayRect.height());

        setupOverlay(window, overlay);
    }

    public static void setupFocusObserver(final Activity activity) {
        final Rect displayRect = new Rect();

        final Window window = activity.getWindow();
        final View decor = window.getDecorView();
        decor.getWindowVisibleDisplayFrame(displayRect);

        final FocusOverlayView overlay = new FocusOverlayView(activity);
        overlay.setBounds(0, 0, displayRect.width(), displayRect.height());

        setupOverlay(window, overlay);
    }

    @VisibleForTesting
    static void setupOverlay(final Window window, final FocusOverlayView overlay) {
        final ViewGroup decor = (ViewGroup) window.getDecorView();
        if (FOCUS_OVERLAY_TAG.equals(decor.getTag())) {
            return;
        }

        decor.getOverlay().add(overlay);

        fixFocusHierarchy(decor);

        overlay.isInTouchMode = decor.isInTouchMode();

        final ViewTreeObserver observer = decor.getViewTreeObserver();
        observer.addOnScrollChangedListener(overlay);
        observer.addOnGlobalFocusChangeListener(overlay);
        observer.addOnGlobalLayoutListener(overlay);
        observer.addOnTouchModeChangeListener(overlay);

        overlay.setCurrentFocus(decor.getFocusedChild());

        // Some key presses don't actually move focus, but still result in movement on screen.
        // For example, MovementMethod of TextView may cause requestRectangleOnScreen() due to
        // some "focusable" spans, which in turn causes CoordinatorLayout to "scroll" it's children.
        // Unfortunately many such forms of "scrolling" do not count as scrolling for purpose
        // of dispatching ViewTreeObserver callbacks, so we have to intercept them by directly
        // receiving keys from Window.
        final Window.Callback baseCallback = window.getCallback();
        final Window.Callback wrappedCallback = baseCallback == null
                ? null
                : new SimpleWindowCallback(baseCallback) {
                    @Override
                    public boolean dispatchKeyEvent(final KeyEvent event) {
                        final boolean res = super.dispatchKeyEvent(event);
                        if (!overlay.detached) {
                            overlay.onKey(event);
                        }
                        return res;
                    }
                };
        if (wrappedCallback != null) {
            window.setCallback(wrappedCallback);
        }

        decor.setTag(FOCUS_OVERLAY_TAG);

        decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull final View v) {
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull final View v) {
                overlay.detach();

                final ViewTreeObserver currentObserver = decor.getViewTreeObserver();
                if (currentObserver.isAlive()) {
                    currentObserver.removeOnScrollChangedListener(overlay);
                    currentObserver.removeOnGlobalFocusChangeListener(overlay);
                    currentObserver.removeOnGlobalLayoutListener(overlay);
                    currentObserver.removeOnTouchModeChangeListener(overlay);
                } else if (observer.isAlive()) {
                    observer.removeOnScrollChangedListener(overlay);
                    observer.removeOnGlobalFocusChangeListener(overlay);
                    observer.removeOnGlobalLayoutListener(overlay);
                    observer.removeOnTouchModeChangeListener(overlay);
                }

                decor.getOverlay().remove(overlay);

                if (wrappedCallback != null && window.getCallback() == wrappedCallback) {
                    window.setCallback(baseCallback);
                }

                if (FOCUS_OVERLAY_TAG.equals(decor.getTag())) {
                    decor.setTag(null);
                }

                decor.removeOnAttachStateChangeListener(this);
            }
        });
    }

    @VisibleForTesting
    void onKey(@Nullable final KeyEvent event) {
        if (detached || event == null || event.getAction() != KeyEvent.ACTION_DOWN) {
            return;
        }

        updateRect();

        scheduleDelayedUpdate(DELAY_KEY_MS);
    }

    private static void fixFocusHierarchy(final View decor) {
        // During Android 8 development some dumb ass decided, that action bar has to be
        // a keyboard focus cluster. Unfortunately, keyboard clusters do not work for primary
        // auditory of key navigation — Android TV users (Android TV remotes do not have
        // keyboard META key for moving between clusters). We have to fix this unfortunate accident
        // While we are at it, let's deal with touchscreenBlocksFocus too.

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }

        if (!(decor instanceof ViewGroup)) {
            return;
        }

        clearFocusObstacles((ViewGroup) decor);
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    static void clearFocusObstacles(final ViewGroup viewGroup) {
        viewGroup.setTouchscreenBlocksFocus(false);

        if (viewGroup.isKeyboardNavigationCluster()) {
            viewGroup.setKeyboardNavigationCluster(false);
        }

        final int childCount = viewGroup.getChildCount();

        for (int i = 0; i < childCount; ++i) {
            final View view = viewGroup.getChildAt(i);

            if (view instanceof ViewGroup) {
                clearFocusObstacles((ViewGroup) view);
            }
        }
    }
}
