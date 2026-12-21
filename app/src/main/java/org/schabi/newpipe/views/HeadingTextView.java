package org.schabi.newpipe.views;

import android.content.Context;
import android.util.AttributeSet;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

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

    @Override
    public void onInitializeAccessibilityNodeInfo(@NonNull final AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        // ViewCompat.setAccessibilityHeading alone did not surface on the
        // node info created for this AppCompatTextView (isHeading stayed
        // false on API 35), so set it on the node explicitly as well.
        AccessibilityNodeInfoCompat.wrap(info).setHeading(true);
    }
}
