package org.schabi.newpipe.fragments;

import static org.schabi.newpipe.ktx.ViewUtils.animate;

import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.os.BundleCompat;
import androidx.fragment.app.Fragment;

import org.schabi.newpipe.BaseFragment;
import org.schabi.newpipe.R;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.ErrorPanelHelper;
import org.schabi.newpipe.error.ErrorUtil;
import org.schabi.newpipe.util.InfoCache;
import org.schabi.newpipe.util.KeyHelper;

import java.util.concurrent.atomic.AtomicBoolean;

public abstract class BaseStateFragment<I> extends BaseFragment implements ViewContract<I> {
    private static final String KEY_WAS_LOADING = "was_loading";
    private static final String KEY_LAST_PANEL_ERROR = "last_panel_error";

    protected AtomicBoolean wasLoading = new AtomicBoolean();
    protected AtomicBoolean isLoading = new AtomicBoolean();

    @Nullable
    protected View emptyStateView;
    @Nullable
    protected TextView emptyStateMessageView;
    @Nullable
    protected TextView emptyStateHintView;
    @Nullable
    protected Button emptyStatePrimaryButton;
    @Nullable
    protected Button emptyStateSecondaryButton;
    @Nullable
    private ProgressBar loadingProgressBar;

    private ErrorPanelHelper errorPanelHelper;
    @Nullable
    protected ErrorInfo lastPanelError = null;

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_WAS_LOADING, wasLoading.get());
        outState.putParcelable(KEY_LAST_PANEL_ERROR, lastPanelError);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull final Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        wasLoading.set(savedInstanceState.getBoolean(KEY_WAS_LOADING, wasLoading.get()));
        lastPanelError = BundleCompat.getParcelable(
                savedInstanceState, KEY_LAST_PANEL_ERROR, ErrorInfo.class);
    }

    @Override
    public void onViewCreated(@NonNull final View rootView, final Bundle savedInstanceState) {
        super.onViewCreated(rootView, savedInstanceState);
        doInitialLoadLogic();
    }

    @Override
    public void onPause() {
        super.onPause();
        wasLoading.set(isLoading.get());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (lastPanelError != null) {
            showError(lastPanelError);
        }
        if (emptyStateView != null && emptyStateView.getVisibility() == View.VISIBLE) {
            focusEmptyStatePrimaryActionIfUnfocused();
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Init
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);
        emptyStateView = rootView.findViewById(R.id.empty_state_view);
        emptyStateMessageView = rootView.findViewById(R.id.empty_state_message);
        emptyStateHintView = rootView.findViewById(R.id.empty_state_hint);
        emptyStatePrimaryButton = rootView.findViewById(R.id.empty_state_primary_action);
        emptyStateSecondaryButton = rootView.findViewById(R.id.empty_state_secondary_action);
        loadingProgressBar = rootView.findViewById(R.id.loading_progress_bar);
        errorPanelHelper = new ErrorPanelHelper(this, rootView, this::onRetryButtonClicked);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (errorPanelHelper != null) {
            errorPanelHelper.dispose();
        }
        emptyStateView = null;
        emptyStateMessageView = null;
        emptyStateHintView = null;
        emptyStatePrimaryButton = null;
        emptyStateSecondaryButton = null;
    }

    protected void configureEmptyState(
            @StringRes final int titleRes,
            @StringRes final int hintRes,
            @StringRes final int primaryActionRes,
            @Nullable final View.OnClickListener primaryClickListener,
            @StringRes final int secondaryActionRes,
            @Nullable final View.OnClickListener secondaryClickListener) {
        if (emptyStateMessageView != null && titleRes != 0) {
            emptyStateMessageView.setText(titleRes);
        }
        if (emptyStateHintView != null) {
            if (hintRes != 0) {
                emptyStateHintView.setText(hintRes);
                emptyStateHintView.setVisibility(View.VISIBLE);
            } else {
                emptyStateHintView.setVisibility(View.GONE);
            }
        }
        if (emptyStatePrimaryButton != null) {
            if (primaryActionRes != 0 && primaryClickListener != null) {
                emptyStatePrimaryButton.setText(primaryActionRes);
                emptyStatePrimaryButton.setOnClickListener(primaryClickListener);
                emptyStatePrimaryButton.setVisibility(View.VISIBLE);
            } else {
                emptyStatePrimaryButton.setOnClickListener(null);
                emptyStatePrimaryButton.setVisibility(View.GONE);
            }
        }
        if (emptyStateSecondaryButton != null) {
            if (secondaryActionRes != 0 && secondaryClickListener != null) {
                emptyStateSecondaryButton.setText(secondaryActionRes);
                emptyStateSecondaryButton.setOnClickListener(secondaryClickListener);
                emptyStateSecondaryButton.setVisibility(View.VISIBLE);
            } else {
                emptyStateSecondaryButton.setOnClickListener(null);
                emptyStateSecondaryButton.setVisibility(View.GONE);
            }
        }
    }

    protected void focusEmptyStatePrimaryActionIfUnfocused() {
        if (!isResumed() || emptyStateView == null || emptyStatePrimaryButton == null
                || emptyStatePrimaryButton.getVisibility() != View.VISIBLE) {
            return;
        }
        final View rootView = getView();
        if (rootView != null && rootView.findFocus() != null) {
            return;
        }
        KeyHelper.focusViewIfUnfocused(activity, emptyStatePrimaryButton);
    }

    protected void onRetryButtonClicked() {
        reloadContent();
    }

    public void reloadContent() {
        startLoading(true);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Load
    //////////////////////////////////////////////////////////////////////////*/

    protected void doInitialLoadLogic() {
        startLoading(true);
    }

    protected void startLoading(final boolean forceLoad) {
        if (DEBUG) {
            Log.d(TAG, "startLoading() called with: forceLoad = [" + forceLoad + "]");
        }
        showLoading();
        isLoading.set(true);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void showLoading() {
        if (emptyStateView != null) {
            animate(emptyStateView, false, 150);
        }
        if (loadingProgressBar != null) {
            animate(loadingProgressBar, true, 400);
        }
        hideErrorPanel();
    }

    @Override
    public void hideLoading() {
        if (emptyStateView != null) {
            animate(emptyStateView, false, 150);
        }
        if (loadingProgressBar != null) {
            animate(loadingProgressBar, false, 0);
        }
        hideErrorPanel();
    }

    @Override
    public void showEmptyState() {
        isLoading.set(false);
        if (emptyStateView != null) {
            animate(emptyStateView, true, 200);
            focusEmptyStatePrimaryActionIfUnfocused();
        }
        if (loadingProgressBar != null) {
            animate(loadingProgressBar, false, 0);
        }
        hideErrorPanel();
    }

    @Override
    public void handleResult(final I result) {
        if (DEBUG) {
            Log.d(TAG, "handleResult() called with: result = [" + result + "]");
        }
        hideLoading();
    }

    @Override
    public void handleError() {
        isLoading.set(false);
        InfoCache.getInstance().clearCache();
        if (emptyStateView != null) {
            animate(emptyStateView, false, 150);
        }
        if (loadingProgressBar != null) {
            animate(loadingProgressBar, false, 0);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Error handling
    //////////////////////////////////////////////////////////////////////////*/

    public final void showError(final ErrorInfo errorInfo) {
        handleError();

        if (isDetached() || isRemoving()) {
            if (DEBUG) {
                Log.w(TAG, "showError() is detached or removing = [" + errorInfo + "]");
            }
            return;
        }

        errorPanelHelper.showError(errorInfo);
        lastPanelError = errorInfo;
    }

    public final void showTextError(@NonNull final String errorString) {
        handleError();

        if (isDetached() || isRemoving()) {
            if (DEBUG) {
                Log.w(TAG, "showTextError() is detached or removing = [" + errorString + "]");
            }
            return;
        }

        errorPanelHelper.showTextError(errorString);
    }

    protected void setEmptyStateMessage(@StringRes final int text) {
        if (emptyStateMessageView != null) {
            emptyStateMessageView.setText(text);
        }
    }

    public final void hideErrorPanel() {
        errorPanelHelper.hide();
        lastPanelError = null;
    }

    public final boolean isErrorPanelVisible() {
        return errorPanelHelper.isVisible();
    }

    /**
     * Directly calls {@link ErrorUtil#showSnackbar(Fragment, ErrorInfo)}, that shows a snackbar if
     * a valid view can be found, otherwise creates an error report notification.
     *
     * @param errorInfo The error information
     */
    public void showSnackBarError(final ErrorInfo errorInfo) {
        if (DEBUG) {
            Log.d(TAG, "showSnackBarError() called with: errorInfo = [" + errorInfo + "]");
        }
        ErrorUtil.showSnackbar(this, errorInfo);
    }
}
