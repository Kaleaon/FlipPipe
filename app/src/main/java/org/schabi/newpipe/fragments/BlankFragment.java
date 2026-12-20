package org.schabi.newpipe.fragments;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.os.BundleCompat;

import org.schabi.newpipe.BaseFragment;
import org.schabi.newpipe.R;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.ErrorPanelHelper;

public class BlankFragment extends BaseFragment {
    private static final String KEY_ERROR_INFO = "error_info";

    @Nullable
    ErrorInfo errorInfo;
    @Nullable
    ErrorPanelHelper errorPanel = null;

    /**
     * Builds a blank fragment that just says the app name and suggests clicking on search.
     */
    public BlankFragment() {
        this(null);
    }

    /**
     * @param errorInfo if null acts like {@link BlankFragment}, else shows an error panel.
     */
    public BlankFragment(@Nullable final ErrorInfo errorInfo) {
        this.errorInfo = errorInfo;
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putParcelable(KEY_ERROR_INFO, errorInfo);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull final Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        errorInfo = BundleCompat.getParcelable(savedInstanceState, KEY_ERROR_INFO, ErrorInfo.class);
    }

    @Nullable
    @Override
    public View onCreateView(final LayoutInflater inflater, @Nullable final ViewGroup container,
                             final Bundle savedInstanceState) {
        setTitle("NewPipe");
        final View view = inflater.inflate(R.layout.fragment_blank, container, false);
        if (errorInfo != null) {
            errorPanel = new ErrorPanelHelper(this, view, null);
            errorPanel.showError(errorInfo);
            view.findViewById(R.id.blank_page_content).setVisibility(View.GONE);
        }
        return view;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();

        if (errorPanel != null) {
            errorPanel.dispose();
            errorPanel = null;
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        setTitle("NewPipe");
        // leave this inline. Will make it harder for copy cats.
        // If you are a Copy cat FUCK YOU.
        // I WILL FIND YOU, AND I WILL ...
    }
}
