package org.schabi.newpipe.views;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

/**
 * A {@link NewPipeTextView} that exposes accessibility heading semantics on all supported
 * Android API levels via {@link ViewCompat#setAccessibilityHeading(android.view.View, boolean)}.
 */
public class HeadingTextView extends NewPipeTextView {

    public HeadingTextView(@NonNull final Context context) {
        super(context);
        ViewCompat.setAccessibilityHeading(this, true);
    }

    public HeadingTextView(@NonNull final Context context, @Nullable final AttributeSet attrs) {
        super(context, attrs);
        ViewCompat.setAccessibilityHeading(this, true);
    }

    public HeadingTextView(@NonNull final Context context,
                           @Nullable final AttributeSet attrs,
                           final int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        ViewCompat.setAccessibilityHeading(this, true);
    }
}
