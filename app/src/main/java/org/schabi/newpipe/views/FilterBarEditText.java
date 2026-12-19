package org.schabi.newpipe.views;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * FlipPipe: single-line EditText for the inline list filter bar.
 * Handles D-pad Down (to jump to the first matching row) in
 * {@link #dispatchKeyEvent(KeyEvent)} so it does not collide with
 * {@link org.schabi.newpipe.util.KeyHelper#installMultiTap}'s
 * {@link OnKeyListener}, and intercepts Back in {@link #onKeyPreIme(int, KeyEvent)}
 * so a single Back press clears and dismisses the filter bar even while the
 * T9 IME is active.
 */
public class FilterBarEditText extends NewPipeEditText {
    @Nullable
    private Runnable onMoveToListListener;
    @Nullable
    private Runnable onBackDismissListener;

    public FilterBarEditText(@NonNull final Context context) {
        super(context);
    }

    public FilterBarEditText(@NonNull final Context context,
                             @Nullable final AttributeSet attrs) {
        super(context, attrs);
    }

    public FilterBarEditText(@NonNull final Context context,
                             @Nullable final AttributeSet attrs,
                             final int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setOnMoveToListListener(@Nullable final Runnable listener) {
        this.onMoveToListListener = listener;
    }

    public void setOnBackDismissListener(@Nullable final Runnable listener) {
        this.onBackDismissListener = listener;
    }

    @Override
    public boolean dispatchKeyEvent(@NonNull final KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN
                && onMoveToListListener != null) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                onMoveToListListener.run();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyPreIme(final int keyCode, @NonNull final KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && onBackDismissListener != null) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                onBackDismissListener.run();
            }
            return true;
        }
        return super.onKeyPreIme(keyCode, event);
    }
}
