package org.schabi.newpipe.util;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.views.FilterBarEditText;

import java.util.function.Consumer;
import java.util.function.IntSupplier;

/**
 * FlipPipe: controller for the shared compact inline filter bar used by
 * local playlists, bookmarks, watch history, subscriptions, and the play queue.
 */
public final class InlineFilterBarController {
    private final View filterBar;
    private final FilterBarEditText filterEditText;
    private final View clearButton;
    @Nullable
    private final View emptyFilterView;
    @Nullable
    private final View emptyFilterClearButton;
    private final RecyclerView recyclerView;
    private final Consumer<String> onQueryChanged;
    private final IntSupplier firstMatchPositionSupplier;

    private String currentQuery = "";
    private boolean emptyFilterVisible = false;

    public InlineFilterBarController(@NonNull final View rootView,
                                     @NonNull final RecyclerView recyclerView,
                                     @NonNull final Consumer<String> onQueryChanged,
                                     @NonNull final IntSupplier firstMatchPositionSupplier) {
        this.filterBar = rootView.findViewById(R.id.filter_bar);
        this.filterEditText = rootView.findViewById(R.id.filter_edit_text);
        this.clearButton = rootView.findViewById(R.id.filter_clear_button);
        this.emptyFilterView = rootView.findViewById(R.id.empty_filter_view);
        this.emptyFilterClearButton = rootView.findViewById(R.id.empty_filter_clear_button);
        this.recyclerView = recyclerView;
        this.onQueryChanged = onQueryChanged;
        this.firstMatchPositionSupplier = firstMatchPositionSupplier;

        setupListeners();
    }

    private void setupListeners() {
        // FlipPipe: moving D-pad focus down to the list hides the keypad
        // IME, and Android will not bring it back on its own when focus
        // returns to the field (the keypad counts as a hardware
        // keyboard), leaving only raw digits / multi-tap. Re-summon it
        // whenever focus lands back on the field while the bar is open,
        // and let Center summon it too if it was dismissed in place.
        KeyHelper.installKeyboardOnClick(filterEditText);
        filterEditText.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && isOpen()) {
                KeyHelper.showKeyboardForced(filterEditText);
            }
        });
        filterEditText.setOnMoveToListListener(this::focusFirstMatchOrClear);
        filterEditText.setOnBackDismissListener(this::close);
        filterEditText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_SEARCH) {
                focusFirstMatchOrClear();
                return true;
            }
            return false;
        });
        filterEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(final CharSequence s, final int start,
                                          final int count, final int after) {
            }

            @Override
            public void onTextChanged(final CharSequence s, final int start,
                                      final int before, final int count) {
            }

            @Override
            public void afterTextChanged(final Editable s) {
                final String next = ListFilterHelper.normalizeQuery(
                        s != null ? s.toString() : "");
                if (!next.equals(currentQuery)) {
                    currentQuery = next;
                    onQueryChanged.accept(currentQuery);
                }
            }
        });

        clearButton.setOnClickListener(v -> {
            if (!currentQuery.isEmpty() || filterEditText.length() > 0) {
                clearQuery();
                KeyHelper.showKeyboardForced(filterEditText);
            } else {
                close();
            }
        });
        clearButton.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    focusFirstMatchOrClear();
                }
                return true;
            }
            return false;
        });

        if (emptyFilterClearButton != null) {
            emptyFilterClearButton.setOnClickListener(v -> {
                clearQuery();
                KeyHelper.showKeyboardForced(filterEditText);
            });
            emptyFilterClearButton.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        filterEditText.requestFocus();
                    }
                    return true;
                }
                return false;
            });
        }
    }

    /**
     * Show the inline filter bar, focus the input, and force the T9 keypad IME.
     */
    public void open() {
        filterBar.setVisibility(View.VISIBLE);
        KeyHelper.showKeyboardForced(filterEditText);
    }

    /**
     * Clear the active query while keeping the filter bar open.
     */
    public void clearQuery() {
        if (filterEditText.length() > 0) {
            filterEditText.setText("");
        } else if (!currentQuery.isEmpty()) {
            currentQuery = "";
            onQueryChanged.accept("");
        }
    }

    /**
     * Clear any active query, hide the keyboard and filter bar, and move focus
     * back to the list.
     */
    public void close() {
        hideKeyboard();
        clearQuery();
        filterBar.setVisibility(View.GONE);
        updateEmptyState(false);
        focusListFirstItem();
    }

    /**
     * Intercept Back when the filter bar is visible or a query is active.
     *
     * @return true if Back was consumed to clear and hide the filter bar
     */
    public boolean handleBackPressed() {
        if (isOpen() || isFilterActive()) {
            close();
            return true;
        }
        return false;
    }

    public boolean isOpen() {
        return filterBar.getVisibility() == View.VISIBLE;
    }

    public boolean isFilterActive() {
        return !currentQuery.isEmpty();
    }

    @NonNull
    public String getCurrentQuery() {
        return currentQuery;
    }

    /**
     * Toggle the empty-filter message and hide the list while no items match.
     *
     * @param showEmptyFilter true when a filter is active and 0 items match
     */
    public void updateEmptyState(final boolean showEmptyFilter) {
        emptyFilterVisible = showEmptyFilter;
        if (emptyFilterView != null) {
            emptyFilterView.setVisibility(showEmptyFilter ? View.VISIBLE : View.GONE);
        }
        if (showEmptyFilter) {
            recyclerView.setVisibility(View.INVISIBLE);
        } else if (recyclerView.getVisibility() == View.INVISIBLE) {
            recyclerView.setVisibility(View.VISIBLE);
        }
    }

    private void focusFirstMatchOrClear() {
        hideKeyboard();
        if (emptyFilterVisible && emptyFilterClearButton != null) {
            emptyFilterClearButton.requestFocus();
            return;
        }
        focusListFirstItem();
    }

    private void focusListFirstItem() {
        final int targetPos = firstMatchPositionSupplier.getAsInt();
        if (targetPos >= 0 && recyclerView.getAdapter() != null
                && targetPos < recyclerView.getAdapter().getItemCount()) {
            KeyHelper.focusItem(recyclerView, targetPos);
        } else {
            KeyHelper.focusFirstItem(recyclerView);
        }
    }

    private void hideKeyboard() {
        final InputMethodManager imm = (InputMethodManager) filterEditText.getContext()
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(filterEditText.getWindowToken(), 0);
        }
    }
}
