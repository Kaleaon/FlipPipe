package org.schabi.newpipe.fragments.list.search;

import static androidx.recyclerview.widget.ItemTouchHelper.Callback.makeMovementFlags;
import static org.schabi.newpipe.extractor.utils.Utils.isBlank;
import static org.schabi.newpipe.ktx.ViewUtils.animate;
import static org.schabi.newpipe.util.ExtractorHelper.showMetaInfoInTextView;
import static java.util.Arrays.asList;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.Html;
import android.text.Layout;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.AlignmentSpan;
import android.text.style.CharacterStyle;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;
import androidx.collection.SparseArrayCompat;
import androidx.core.content.ContextCompat;
import androidx.core.text.HtmlCompat;
import androidx.core.view.MenuProvider;
import androidx.core.view.SoftwareKeyboardControllerCompat;
import androidx.lifecycle.Lifecycle;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.databinding.FragmentSearchBinding;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.ErrorUtil;
import org.schabi.newpipe.error.ReCaptchaActivity;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.MetaInfo;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.StreamingService;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.search.SearchExtractor;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.peertube.linkHandler.PeertubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.fragments.BackPressable;
import org.schabi.newpipe.fragments.list.BaseListFragment;
import org.schabi.newpipe.ktx.AnimationType;
import org.schabi.newpipe.ktx.ExceptionUtils;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.settings.NewPipeSettings;
import org.schabi.newpipe.util.Constants;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.McpControl;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.ServiceHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import io.reactivex.rxjava3.subjects.PublishSubject;

public class SearchFragment extends BaseListFragment<SearchInfo, ListExtractor.InfoItemsPage<?>>
        implements BackPressable {
    /*//////////////////////////////////////////////////////////////////////////
    // Search
    //////////////////////////////////////////////////////////////////////////*/

    /**
     * The suggestions will only be fetched from network if the query meet this threshold (>=).
     * (local ones will be fetched regardless of the length)
     */
    private static final int THRESHOLD_NETWORK_SUGGESTION = 1;

    /**
     * How much time have to pass without emitting a item (i.e. the user stop typing)
     * to fetch/show the suggestions, in milliseconds.
     */
    private static final int SUGGESTIONS_DEBOUNCE = 120; //ms

    // FlipPipe: menu id for playing all search results; the content
    // filter items below use small sequential ids starting at 0.
    private static final int MENU_PLAY_RESULTS_BACKGROUND = 1000;
    private static final int MENU_ENQUEUE_RESULTS = 1001;
    private static final int MENU_SHUFFLE_RESULTS = 1002;
    private static final int MENU_ENQUEUE_NEXT_RESULTS = 1003;
    private static final int MENU_PLAY_SHORTEST_RESULTS = 1004;
    private static final int MENU_SHUFFLE_SHORTEST_RESULTS = 1005;
    private static final int MENU_ENQUEUE_SHORTEST_RESULTS = 1006;
    private static final int MENU_ENQUEUE_NEXT_SHORTEST_RESULTS = 1007;
    private static final int MENU_PLAY_LONGEST_RESULTS = 1008;
    private static final int MENU_SHUFFLE_LONGEST_RESULTS = 1009;
    private static final int MENU_ENQUEUE_LONGEST_RESULTS = 1010;
    private static final int MENU_ENQUEUE_NEXT_LONGEST_RESULTS = 1011;
    private final PublishSubject<String> suggestionPublisher = PublishSubject.create();

    private static final String KEY_FILTER_ITEM_CHECKED_ID = "filter_item_checked_id";
    private static final String KEY_SERVICE_ID = "service_id";
    private static final String KEY_SEARCH_STRING = "search_string";
    private static final String KEY_CONTENT_FILTER = "content_filter";
    private static final String KEY_SORT_FILTER = "sort_filter";
    private static final String KEY_LAST_SEARCHED_STRING = "last_searched_string";
    private static final String KEY_SEARCH_SUGGESTION = "search_suggestion";
    private static final String KEY_IS_CORRECTED_SEARCH = "is_corrected_search";
    private static final String KEY_WAS_SEARCH_FOCUSED = "was_search_focused";

    int filterItemCheckedId = -1;

    protected int serviceId = Constants.NO_SERVICE_ID;

    // these three represents the current search query
    String searchString;

    /**
     * No content filter should add like contentFilter = all
     * be aware of this when implementing an extractor.
     */
    String[] contentFilter = new String[0];

    String sortFilter;

    // these represents the last search
    String lastSearchedString;

    String searchSuggestion;

    boolean isCorrectedSearch;

    MetaInfo[] metaInfo;

    boolean wasSearchFocused = false;

    private final SparseArrayCompat<String> menuItemToFilterName = new SparseArrayCompat<>();
    private final Map<String, TextView> filterChipViews = new LinkedHashMap<>();
    private final List<TextView> orderedFilterChipViews = new ArrayList<>();
    @Nullable
    private Menu optionsMenu;
    private StreamingService service;
    @Nullable
    private Page nextPage;
    private boolean showLocalSuggestions = true;
    private boolean showRemoteSuggestions = true;

    private Disposable searchDisposable;
    private Disposable suggestionDisposable;
    private final CompositeDisposable disposables = new CompositeDisposable();

    private SuggestionListAdapter suggestionListAdapter;
    private HistoryRecordManager historyRecordManager;

    /*//////////////////////////////////////////////////////////////////////////
    // Views
    //////////////////////////////////////////////////////////////////////////*/

    private FragmentSearchBinding searchBinding;

    private View searchToolbarContainer;
    private EditText searchEditText;
    private View searchClear;

    private boolean suggestionsPanelVisible = false;

    // FlipPipe multi-tap fallback state (see onSearchKey).
    private final KeyHelper.MultiTapHandler multiTapHandler = new KeyHelper.MultiTapHandler();
    private boolean isMultiTapEditing = false;
    private final Runnable commitMultiTapSuggestions = () -> {
        if (searchEditText != null) {
            suggestionPublisher.onNext(getSearchEditString().trim());
        }
    };

    /*////////////////////////////////////////////////////////////////////////*/

    /**
     * TextWatcher to remove rich-text formatting on the search EditText when pasting content
     * from the clipboard.
     */
    private TextWatcher textWatcher;

    public static SearchFragment getInstance(final int serviceId, final String searchString) {
        final SearchFragment searchFragment = new SearchFragment();
        searchFragment.setQuery(serviceId, searchString, new String[0], "");

        if (!TextUtils.isEmpty(searchString)) {
            searchFragment.setSearchOnResume();
        }

        return searchFragment;
    }

    /**
     * Set wasLoading to true so when the fragment onResume is called, the initial search is done.
     */
    private void setSearchOnResume() {
        wasLoading.set(true);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Fragment's LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onAttach(@NonNull final Context context) {
        super.onAttach(context);

        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        showLocalSuggestions = NewPipeSettings.showLocalSearchSuggestions(activity, prefs);
        showRemoteSuggestions = NewPipeSettings.showRemoteSearchSuggestions(activity, prefs);

        if (serviceId != Constants.NO_SERVICE_ID
                && (contentFilter == null || contentFilter.length == 0)) {
            final String persistedFilter =
                    NewPipeSettings.getSearchContentFilter(context, prefs, serviceId);
            if (!TextUtils.isEmpty(persistedFilter)) {
                contentFilter = new String[] {persistedFilter};
            }
        }

        suggestionListAdapter = new SuggestionListAdapter();
        historyRecordManager = new HistoryRecordManager(context);
    }

    @Override
    public View onCreateView(final LayoutInflater inflater, @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_search, container, false);
    }

    @Override
    public void onViewCreated(@NonNull final View rootView, final Bundle savedInstanceState) {
        searchBinding = FragmentSearchBinding.bind(rootView);
        super.onViewCreated(rootView, savedInstanceState);

        updateService();
        restorePersistedFilter();
        initFilterChips();
        updateSearchHint();
        showSearchOnStart();
        initSearchListeners();
        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull final Menu menu,
                                     @NonNull final MenuInflater inflater) {
                populateOptionsMenu(menu);
            }

            @Override
            public void onPrepareMenu(@NonNull final Menu menu) {
                updateActionBar();
            }

            @Override
            public boolean onMenuItemSelected(@NonNull final MenuItem item) {
                return handleMenuItemSelected(item);
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
        McpControl.setCurrentScreen("SearchFragment");
        McpControl.log("search", "opened, query=\""
                + String.valueOf(searchString) + "\"");
    }

    private void updateService() {
        try {
            service = NewPipe.getService(serviceId);
        } catch (final Exception e) {
            ErrorUtil.showUiErrorSnackbar(this, "Getting service for id " + serviceId, e);
        }
    }

    @Override
    public void onStart() {
        if (DEBUG) {
            Log.d(TAG, "onStart() called");
        }
        super.onStart();

        updateService();
    }

    @Override
    public void onPause() {
        super.onPause();
        McpControl.log("search", "paused, query=\""
                + String.valueOf(searchString) + "\"");

        wasSearchFocused = searchEditText.hasFocus();

        if (searchDisposable != null) {
            searchDisposable.dispose();
        }
        if (suggestionDisposable != null) {
            suggestionDisposable.dispose();
        }
        disposables.clear();
        hideKeyboardSearch();
    }

    @Override
    public void onResume() {
        if (DEBUG) {
            Log.d(TAG, "onResume() called");
        }
        super.onResume();

        if (suggestionDisposable == null || suggestionDisposable.isDisposed()) {
            initSuggestionObserver();
        }

        if (!TextUtils.isEmpty(searchString)) {
            if (wasLoading.getAndSet(false)) {
                search(searchString, contentFilter, sortFilter);
                return;
            } else if (infoListAdapter.getItemsList().isEmpty()) {
                if (savedState == null) {
                    search(searchString, contentFilter, sortFilter);
                    return;
                } else if (!isLoading.get() && !wasSearchFocused && lastPanelError == null) {
                    infoListAdapter.clearStreamItemList();
                    showEmptyState();
                }
            }
        }

        handleSearchSuggestion();

        showMetaInfoInTextView(metaInfo == null ? null : Arrays.asList(metaInfo),
                searchBinding.searchMetaInfoTextView, searchBinding.searchMetaInfoSeparator,
                disposables);

        if (TextUtils.isEmpty(searchString) || wasSearchFocused) {
            showKeyboardSearch();
            showSuggestionsPanel();
        } else {
            hideKeyboardSearch();
            hideSuggestionsPanel();
        }
        wasSearchFocused = false;
    }

    @Override
    public void onDestroyView() {
        if (DEBUG) {
            Log.d(TAG, "onDestroyView() called");
        }
        unsetSearchListeners();
        optionsMenu = null;
        filterChipViews.clear();
        orderedFilterChipViews.clear();

        searchBinding = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (searchDisposable != null) {
            searchDisposable.dispose();
        }
        if (suggestionDisposable != null) {
            suggestionDisposable.dispose();
        }
        disposables.clear();
    }

    @Override
    public void onActivityResult(final int requestCode, final int resultCode, final Intent data) {
        if (requestCode == ReCaptchaActivity.RECAPTCHA_REQUEST) {
            if (resultCode == Activity.RESULT_OK
                    && !TextUtils.isEmpty(searchString)) {
                search(searchString, contentFilter, sortFilter);
            } else {
                Log.e(TAG, "ReCaptcha failed");
            }
        } else {
            Log.e(TAG, "Request code from activity not supported [" + requestCode + "]");
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Init
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        searchBinding.suggestionsList.setAdapter(suggestionListAdapter);
        // animations are just strange and useless, since the suggestions keep changing too much
        searchBinding.suggestionsList.setItemAnimator(null);
        new ItemTouchHelper(new ItemTouchHelper.Callback() {
            @Override
            public int getMovementFlags(@NonNull final RecyclerView recyclerView,
                                        @NonNull final RecyclerView.ViewHolder viewHolder) {
                return getSuggestionMovementFlags(viewHolder);
            }

            @Override
            public boolean onMove(@NonNull final RecyclerView recyclerView,
                                  @NonNull final RecyclerView.ViewHolder viewHolder,
                                  @NonNull final RecyclerView.ViewHolder viewHolder1) {
                return false;
            }

            @Override
            public void onSwiped(@NonNull final RecyclerView.ViewHolder viewHolder, final int i) {
                onSuggestionItemSwiped(viewHolder);
            }
        }).attachToRecyclerView(searchBinding.suggestionsList);

        searchToolbarContainer = activity.findViewById(R.id.toolbar_search_container);
        searchEditText = searchToolbarContainer.findViewById(R.id.toolbar_search_edit_text);
        searchClear = searchToolbarContainer.findViewById(R.id.toolbar_search_clear);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // State Saving
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void writeTo(final Queue<Object> objectsToSave) {
        super.writeTo(objectsToSave);
        objectsToSave.add(nextPage);
        objectsToSave.add(metaInfo);
    }

    @Override
    public void readFrom(@NonNull final Queue<Object> savedObjects) throws Exception {
        super.readFrom(savedObjects);
        nextPage = (Page) savedObjects.poll();
        metaInfo = (MetaInfo[]) savedObjects.poll();
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle bundle) {
        searchString = searchEditText != null
                ? getSearchEditString().trim()
                : searchString;
        super.onSaveInstanceState(bundle);
        bundle.putInt(KEY_FILTER_ITEM_CHECKED_ID, filterItemCheckedId);
        bundle.putInt(KEY_SERVICE_ID, serviceId);
        bundle.putString(KEY_SEARCH_STRING, searchString);
        bundle.putStringArray(KEY_CONTENT_FILTER, contentFilter);
        bundle.putString(KEY_SORT_FILTER, sortFilter);
        bundle.putString(KEY_LAST_SEARCHED_STRING, lastSearchedString);
        bundle.putString(KEY_SEARCH_SUGGESTION, searchSuggestion);
        bundle.putBoolean(KEY_IS_CORRECTED_SEARCH, isCorrectedSearch);
        bundle.putBoolean(KEY_WAS_SEARCH_FOCUSED, wasSearchFocused);
    }

    @Override
    protected void onRestoreInstanceState(@NonNull final Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        filterItemCheckedId = savedInstanceState.getInt(
                KEY_FILTER_ITEM_CHECKED_ID, filterItemCheckedId);
        serviceId = savedInstanceState.getInt(KEY_SERVICE_ID, serviceId);
        searchString = savedInstanceState.getString(KEY_SEARCH_STRING);
        final String[] restoredContentFilter =
                savedInstanceState.getStringArray(KEY_CONTENT_FILTER);
        if (restoredContentFilter != null) {
            contentFilter = restoredContentFilter;
        }
        sortFilter = savedInstanceState.getString(KEY_SORT_FILTER);
        lastSearchedString = savedInstanceState.getString(KEY_LAST_SEARCHED_STRING);
        searchSuggestion = savedInstanceState.getString(KEY_SEARCH_SUGGESTION);
        isCorrectedSearch = savedInstanceState.getBoolean(
                KEY_IS_CORRECTED_SEARCH, isCorrectedSearch);
        wasSearchFocused = savedInstanceState.getBoolean(KEY_WAS_SEARCH_FOCUSED, wasSearchFocused);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Init's
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void reloadContent() {
        if (!TextUtils.isEmpty(searchString) || (searchEditText != null
                && !isSearchEditBlank())) {
            search(!TextUtils.isEmpty(searchString)
                    ? searchString
                    : getSearchEditString(), this.contentFilter, "");
        } else {
            if (searchEditText != null) {
                searchEditText.setText("");
                showKeyboardSearch();
            }
            hideErrorPanel();
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Menu
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    protected void updateActionBar() {
        if (activity == null) {
            return;
        }
        final ActionBar supportActionBar = activity.getSupportActionBar();
        if (supportActionBar != null) {
            supportActionBar.setDisplayShowTitleEnabled(false);
            supportActionBar.setDisplayHomeAsUpEnabled(true);
        }
    }

    private void populateOptionsMenu(@NonNull final Menu menu) {
        // FlipPipe: play every loaded search result as a background
        // queue, like Play All on a playlist; results could only be
        // opened one at a time before.
        menu.add(0, MENU_PLAY_RESULTS_BACKGROUND, 0,
                        R.string.search_play_all_background)
                .setIcon(R.drawable.ic_playlist_play)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or append every loaded result to the current
        // queue instead of replacing it.
        menu.add(0, MENU_ENQUEUE_RESULTS, 1,
                        R.string.search_enqueue_all)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or insert every loaded result right after the
        // current track.
        menu.add(0, MENU_ENQUEUE_NEXT_RESULTS, 2,
                        R.string.search_enqueue_next)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or shuffle-play every loaded result, like 9 on a
        // play button.
        menu.add(0, MENU_SHUFFLE_RESULTS, 3,
                        R.string.search_shuffle_background)
                .setIcon(R.drawable.ic_shuffle)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or play the twenty-five shortest results,
        // shortest first, for a quick listen; live/unknown
        // durations are left out.
        menu.add(0, MENU_PLAY_SHORTEST_RESULTS, 4,
                        R.string.search_play_shortest)
                .setIcon(R.drawable.ic_playlist_play)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or shuffle-play that same shortest set.
        menu.add(0, MENU_SHUFFLE_SHORTEST_RESULTS, 5,
                        R.string.search_shuffle_shortest)
                .setIcon(R.drawable.ic_shuffle)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or append that same shortest set to the queue.
        menu.add(0, MENU_ENQUEUE_SHORTEST_RESULTS, 6,
                        R.string.search_enqueue_shortest)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or insert that same shortest set right after
        // the current track.
        menu.add(0, MENU_ENQUEUE_NEXT_SHORTEST_RESULTS, 7,
                        R.string.search_enqueue_next_shortest)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or play the twenty-five longest results,
        // longest first, for settling in; live/unknown durations
        // are left out.
        menu.add(0, MENU_PLAY_LONGEST_RESULTS, 8,
                        R.string.search_play_longest)
                .setIcon(R.drawable.ic_playlist_play)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or shuffle-play that same longest set.
        menu.add(0, MENU_SHUFFLE_LONGEST_RESULTS, 9,
                        R.string.search_shuffle_longest)
                .setIcon(R.drawable.ic_shuffle)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or append that same longest set to the queue.
        menu.add(0, MENU_ENQUEUE_LONGEST_RESULTS, 10,
                        R.string.search_enqueue_longest)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
        // FlipPipe: or insert that same longest set right after
        // the current track.
        menu.add(0, MENU_ENQUEUE_NEXT_LONGEST_RESULTS, 11,
                        R.string.search_enqueue_next_longest)
                .setIcon(R.drawable.ic_playlist_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);

        optionsMenu = menu;
        menuItemToFilterName.clear();
        int itemId = 0;
        boolean isFirstItem = true;
        final Context c = getContext();

        if (service == null) {
            Log.w(TAG, "onCreateMenu() called with null service");
            updateService();
        }
        if (service == null) {
            // FlipPipe: a null service here used to crash the search
            // screen outright, which looks like a flash back to the
            // previous page after the crash restart. Skip the filter
            // menu instead and record it for MCP diagnostics.
            McpControl.log("error", "search menu with null service");
            return;
        }

        final String activeFilter = getActiveFilterKey();
        for (final String filter : service.getSearchQHFactory().getAvailableContentFilter()) {
            if (filter.equals(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)) {
                menu.add(2,
                        itemId++,
                        0,
                        getStyledHeader("YouTube"));
                menu.add(2,
                        itemId++,
                        1,
                        getStyledHeader("YouTube Music"));
            } else if (filter.equals(PeertubeSearchQueryHandlerFactory.SEPIA_VIDEOS)) {
                menu.add(2,
                        itemId++,
                        0,
                        getStyledHeader("Search"));
                menu.add(2,
                        itemId++,
                        1,
                        getStyledHeader("Sepia Search"));
            }
            final int currentItemId = itemId++;
            menuItemToFilterName.put(currentItemId, filter);
            final MenuItem item = menu.add(1,
                    currentItemId,
                    1,
                    ServiceHelper.getTranslatedFilterString(filter, c));
            if (activeFilter != null && activeFilter.equals(filter)) {
                filterItemCheckedId = currentItemId;
            }
            if (isFirstItem) {
                item.setChecked(true);
                isFirstItem = false;
            }
        }
        menu.setGroupCheckable(1, true, true);

        restoreFilterChecked(menu, filterItemCheckedId);
    }

    private SpannableString getStyledHeader(final String title) {
        final SpannableString styledTitle = new SpannableString(title);
        styledTitle.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(), 0);
        styledTitle.setSpan(new ForegroundColorSpan(Color.GRAY), 0, title.length(), 0);
        styledTitle.setSpan(new AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                0, title.length(), 0);
        return styledTitle;
    }

    private boolean handleMenuItemSelected(@NonNull final MenuItem item) {
        if (item.getItemId() == MENU_PLAY_RESULTS_BACKGROUND
                || item.getItemId() == MENU_ENQUEUE_RESULTS
                || item.getItemId() == MENU_ENQUEUE_NEXT_RESULTS
                || item.getItemId() == MENU_SHUFFLE_RESULTS
                || item.getItemId() == MENU_PLAY_SHORTEST_RESULTS
                || item.getItemId() == MENU_SHUFFLE_SHORTEST_RESULTS
                || item.getItemId() == MENU_ENQUEUE_SHORTEST_RESULTS
                || item.getItemId() == MENU_ENQUEUE_NEXT_SHORTEST_RESULTS
                || item.getItemId() == MENU_PLAY_LONGEST_RESULTS
                || item.getItemId() == MENU_SHUFFLE_LONGEST_RESULTS
                || item.getItemId() == MENU_ENQUEUE_LONGEST_RESULTS
                || item.getItemId() == MENU_ENQUEUE_NEXT_LONGEST_RESULTS) {
            List<StreamInfoItem> streams = infoListAdapter.getItemsList().stream()
                    .filter(StreamInfoItem.class::isInstance)
                    .map(StreamInfoItem.class::cast)
                    .collect(Collectors.toList());
            if (item.getItemId() == MENU_PLAY_SHORTEST_RESULTS
                    || item.getItemId() == MENU_SHUFFLE_SHORTEST_RESULTS
                    || item.getItemId() == MENU_ENQUEUE_SHORTEST_RESULTS
                    || item.getItemId() == MENU_ENQUEUE_NEXT_SHORTEST_RESULTS) {
                // FlipPipe: the twenty-five shortest known durations,
                // shortest first, title tiebreak; live/unknown out.
                streams = streams.stream()
                        .filter(stream -> stream.getDuration() > 0)
                        .sorted(Comparator
                                .comparingLong(StreamInfoItem::getDuration)
                                .thenComparing(stream ->
                                        stream.getName()
                                                .toLowerCase(Locale.ROOT)))
                        .limit(25)
                        .collect(Collectors.toList());
            } else if (item.getItemId() == MENU_PLAY_LONGEST_RESULTS
                    || item.getItemId() == MENU_SHUFFLE_LONGEST_RESULTS
                    || item.getItemId() == MENU_ENQUEUE_LONGEST_RESULTS
                    || item.getItemId() == MENU_ENQUEUE_NEXT_LONGEST_RESULTS) {
                // FlipPipe: the twenty-five longest known durations,
                // longest first, title tiebreak; live/unknown out.
                streams = streams.stream()
                        .filter(stream -> stream.getDuration() > 0)
                        .sorted(Comparator
                                .comparingLong(StreamInfoItem::getDuration)
                                .reversed()
                                .thenComparing(stream ->
                                        stream.getName()
                                                .toLowerCase(Locale.ROOT)))
                        .limit(25)
                        .collect(Collectors.toList());
            }
            if (!streams.isEmpty()) {
                if (item.getItemId() == MENU_ENQUEUE_RESULTS
                        || item.getItemId() == MENU_ENQUEUE_SHORTEST_RESULTS
                        || item.getItemId() == MENU_ENQUEUE_LONGEST_RESULTS) {
                    NavigationHelper.enqueueOnPlayer(requireContext(),
                            new SinglePlayQueue(streams, 0));
                } else if (item.getItemId() == MENU_ENQUEUE_NEXT_RESULTS
                        || item.getItemId() == MENU_ENQUEUE_NEXT_SHORTEST_RESULTS
                        || item.getItemId() == MENU_ENQUEUE_NEXT_LONGEST_RESULTS) {
                    NavigationHelper.enqueueNextOnPlayer(requireContext(),
                            new SinglePlayQueue(streams, 0));
                } else if (item.getItemId() == MENU_SHUFFLE_RESULTS
                        || item.getItemId() == MENU_SHUFFLE_SHORTEST_RESULTS
                        || item.getItemId() == MENU_SHUFFLE_LONGEST_RESULTS) {
                    KeyHelper.shufflePlayInBackground(requireContext(),
                            new SinglePlayQueue(streams, 0));
                } else {
                    NavigationHelper.playOnBackgroundPlayer(requireContext(),
                            new SinglePlayQueue(streams, 0), false);
                }
            }
            return true;
        }
        final String filterName = menuItemToFilterName.get(item.getItemId());
        if (filterName == null) {
            return false;
        }
        filterItemCheckedId = item.getItemId();
        item.setChecked(true);
        selectContentFilter(filterName, true);
        return true;
    }

    private void restoreFilterChecked(final Menu menu, final int itemId) {
        if (itemId != -1) {
            final MenuItem item = menu.findItem(itemId);
            if (item == null) {
                return;
            }

            item.setChecked(true);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Search
    //////////////////////////////////////////////////////////////////////////*/

    private void showSearchOnStart() {
        if (DEBUG) {
            Log.d(TAG, "showSearchOnStart() called, searchQuery → "
                    + searchString
                    + ", lastSearchedQuery → "
                    + lastSearchedString);
        }
        searchEditText.setText(searchString);

        if (TextUtils.isEmpty(searchString)
                || isSearchEditBlank()) {
            searchToolbarContainer.setTranslationX(100);
            searchToolbarContainer.setAlpha(0.0f);
            searchToolbarContainer.setVisibility(View.VISIBLE);
            searchToolbarContainer.animate()
                    .translationX(0)
                    .alpha(1.0f)
                    .setDuration(200)
                    .setInterpolator(new DecelerateInterpolator()).start();
        } else {
            searchToolbarContainer.setTranslationX(0);
            searchToolbarContainer.setAlpha(1.0f);
            searchToolbarContainer.setVisibility(View.VISIBLE);
        }
    }

    private void initSearchListeners() {
        if (DEBUG) {
            Log.d(TAG, "initSearchListeners() called");
        }
        searchClear.setOnClickListener(v -> {
            if (DEBUG) {
                Log.d(TAG, "onClick() called with: v = [" + v + "]");
            }
            if (isSearchEditBlank()) {
                // FlipPipe: upstream closes search here. On the
                // keypad, Center on the clear button is easily a
                // mistaken submit press, and jumping to the main
                // page reads as "flash, back to the previous page".
                // Stay in search and put focus back in the field;
                // Back is the way out.
                McpControl.log("search", "clear pressed on blank field, staying");
                showKeyboardSearch();
                return;
            }

            cancelPendingMultiTapSuggestions();
            multiTapHandler.reset();
            searchBinding.correctSuggestion.setVisibility(View.GONE);

            searchEditText.setText("");
            suggestionListAdapter.submitList(null);
            showKeyboardSearch();
        });

        TooltipCompat.setTooltipText(searchClear, getString(R.string.clear));

        searchEditText.setOnClickListener(v -> {
            if (DEBUG) {
                Log.d(TAG, "onClick() called with: v = [" + v + "]");
            }
            if ((showLocalSuggestions || showRemoteSuggestions) && !isErrorPanelVisible()) {
                showSuggestionsPanel();
            }
            // FlipPipe: upstream only summoned the keyboard on TV, where
            // there is no touch to tap the field with. A flip phone is
            // the same: Center on the focused field must bring up the
            // keypad IME, or there is no way back into text entry after
            // navigating down to the suggestions.
            showKeyboardSearch();
        });

        searchEditText.setOnKeyListener((v, keyCode, event) -> onSearchKey(keyCode, event));

        searchEditText.setOnFocusChangeListener((final View v, final boolean hasFocus) -> {
            if (DEBUG) {
                Log.d(TAG, "onFocusChange() called with: "
                        + "v = [" + v + "], hasFocus = [" + hasFocus + "]");
            }
            if ((showLocalSuggestions || showRemoteSuggestions)
                    && hasFocus && !isErrorPanelVisible()) {
                showSuggestionsPanel();
            }
        });

        suggestionListAdapter.setListener(new SuggestionListAdapter.OnSuggestionItemSelected() {
            @Override
            public void onSuggestionItemSelected(final SuggestionItem item) {
                search(item.query, new String[0], "");
                searchEditText.setText(item.query);
            }

            @Override
            public void onSuggestionItemInserted(final SuggestionItem item) {
                searchEditText.setText(item.query);
                searchEditText.setSelection(searchEditText.getText().length());
            }

            @Override
            public void onSuggestionItemLongClick(final SuggestionItem item) {
                if (item.fromHistory) {
                    showDeleteSuggestionDialog(item);
                }
            }
        });

        if (textWatcher != null) {
            searchEditText.removeTextChangedListener(textWatcher);
        }
        textWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(final CharSequence s, final int start,
                                          final int count, final int after) {
                // Do nothing, old text is already clean
            }

            @Override
            public void onTextChanged(final CharSequence s, final int start,
                                      final int before, final int count) {
                // Changes are handled in afterTextChanged; CharSequence cannot be changed here.
            }

            @Override
            public void afterTextChanged(final Editable s) {
                // Remove rich text formatting
                for (final CharacterStyle span : s.getSpans(0, s.length(), CharacterStyle.class)) {
                    s.removeSpan(span);
                }

                final String newText = getSearchEditString().trim();
                if (!isMultiTapEditing) {
                    cancelPendingMultiTapSuggestions();
                    suggestionPublisher.onNext(newText);
                }
            }
        };
        searchEditText.addTextChangedListener(textWatcher);
        searchEditText.setOnEditorActionListener(
                (final TextView v, final int actionId, final KeyEvent event) -> {
                    if (DEBUG) {
                        Log.d(TAG, "onEditorAction() called with: v = [" + v + "], "
                                + "actionId = [" + actionId + "], event = [" + event + "]");
                    }
                    if (actionId == EditorInfo.IME_ACTION_PREVIOUS) {
                        hideKeyboardSearch();
                    } else if (actionId == EditorInfo.IME_ACTION_SEARCH
                            || (event != null
                            && (event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                            || event.getKeyCode() == KeyEvent.KEYCODE_NUMPAD_ENTER))) {
                        searchEditText.setText(getSearchEditString().trim());
                        search(getSearchEditString(), new String[0], "");
                        return true;
                    }
                    return false;
                });

        if (suggestionDisposable == null || suggestionDisposable.isDisposed()) {
            initSuggestionObserver();
        }
    }

    private void unsetSearchListeners() {
        if (DEBUG) {
            Log.d(TAG, "unsetSearchListeners() called");
        }
        cancelPendingMultiTapSuggestions();
        multiTapHandler.reset();
        searchClear.setOnClickListener(null);
        searchClear.setOnLongClickListener(null);
        searchClear.setNextFocusDownId(R.id.search_filter_bar);
        searchEditText.setOnClickListener(null);
        searchEditText.setOnKeyListener(null);
        searchEditText.setOnFocusChangeListener(null);
        searchEditText.setOnEditorActionListener(null);
        searchEditText.setNextFocusDownId(R.id.search_filter_bar);

        if (textWatcher != null) {
            searchEditText.removeTextChangedListener(textWatcher);
        }
        textWatcher = null;
    }

    private void showSuggestionsPanel() {
        if (DEBUG) {
            Log.d(TAG, "showSuggestionsPanel() called");
        }
        suggestionsPanelVisible = true;
        animate(searchBinding.suggestionsPanel, true, 200,
                AnimationType.LIGHT_SLIDE_AND_ALPHA);
        updateChipFocusTargets();
    }

    private void hideSuggestionsPanel() {
        if (DEBUG) {
            Log.d(TAG, "hideSuggestionsPanel() called");
        }
        suggestionsPanelVisible = false;
        animate(searchBinding.suggestionsPanel, false, 200,
                AnimationType.LIGHT_SLIDE_AND_ALPHA);
        updateChipFocusTargets();
    }

    /**
     * FlipPipe multi-tap fallback. When a keypad IME (TT9) is active it
     * consumes digit keys before the app sees them, so this only runs
     * when no IME claimed the key - exactly the failure Joe hit on the
     * Schok, where search typed digits only. Repeated presses of a key
     * cycle its letters (2 = a/b/c/2, 0 = space/0, 1 = punctuation/1);
     * a pause or a different key commits the character. Search is
     * case-insensitive, so no caps handling is needed.
     *
     * @param keyCode the key code of the pressed key
     * @param event   the key event
     * @return true if the key was consumed as multi-tap input
     */
    private boolean onSearchKey(final int keyCode, final KeyEvent event) {
        if (event == null) {
            return false;
        }
        // FlipPipe: Center (or Enter, where a keypad has one) runs the
        // search. Without this there is no keypad submit path at all
        // when the IME never activates: the editor action only fires
        // from an active IME, the Schok has no Enter key, Center only
        // re-summoned the keyboard, and remote suggestions - the other
        // submit route - are off by default, so a typed query could
        // never be searched (Joe's Dec 18 report). A blank field keeps
        // the old behaviour: the click summons the keyboard.
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            cancelPendingMultiTapSuggestions();
            multiTapHandler.reset();
            if (isSearchEditBlank()) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                searchEditText.setText(getSearchEditString().trim());
                search(getSearchEditString(), new String[0], "");
            }
            return true;
        }
        final boolean handled;
        isMultiTapEditing = true;
        try {
            handled = multiTapHandler.onKey(searchEditText, keyCode, event);
        } finally {
            isMultiTapEditing = false;
        }
        if (handled) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                scheduleMultiTapSuggestions();
            }
            return true;
        }
        return false;
    }

    private void scheduleMultiTapSuggestions() {
        if (searchEditText != null) {
            searchEditText.removeCallbacks(commitMultiTapSuggestions);
            searchEditText.postDelayed(
                    commitMultiTapSuggestions, KeyHelper.MULTI_TAP_TIMEOUT_MS);
        }
    }

    private void cancelPendingMultiTapSuggestions() {
        if (searchEditText != null) {
            searchEditText.removeCallbacks(commitMultiTapSuggestions);
        }
    }

    private void showKeyboardSearch() {
        if (DEBUG) {
            Log.d(TAG, "showKeyboardSearch() called");
        }
        // FlipPipe: a flip phone's keypad counts as a hardware keyboard,
        // so Android suppresses implicit soft-IME show requests and the
        // T9 IME never activates - digit keys then reach the field raw
        // and search types numbers only (Joe's Schok report). Post until
        // the field is attached, focus it, and force the IME show.
        searchEditText.post(() -> {
            if (searchEditText == null) {
                return;
            }
            searchEditText.requestFocus();
            final Context context = getContext();
            if (context == null) {
                new SoftwareKeyboardControllerCompat(searchEditText).show();
                return;
            }
            final InputMethodManager imm = (InputMethodManager)
                    context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(searchEditText, InputMethodManager.SHOW_FORCED);
            }
        });
    }

    private void hideKeyboardSearch() {
        if (DEBUG) {
            Log.d(TAG, "hideKeyboardSearch() called");
        }
        cancelPendingMultiTapSuggestions();
        multiTapHandler.reset();
        final Context context = getContext();
        final InputMethodManager imm = context == null ? null : (InputMethodManager)
                context.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && searchEditText.getWindowToken() != null) {
            imm.hideSoftInputFromWindow(searchEditText.getWindowToken(), 0);
        } else {
            new SoftwareKeyboardControllerCompat(searchEditText).hide();
        }
        searchEditText.clearFocus();
    }

    private void showDeleteSuggestionDialog(final SuggestionItem item) {
        if (activity == null || historyRecordManager == null || searchEditText == null) {
            return;
        }
        final String query = item.query;
        // FlipPipe: focus Cancel, so Center cannot delete by accident.
        KeyHelper.focusDialogButton(new AlertDialog.Builder(activity)
                .setTitle(query)
                .setMessage(R.string.delete_item_search_history)
                .setCancelable(true)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    final Disposable onDelete = historyRecordManager.deleteSearchHistory(query)
                            .observeOn(AndroidSchedulers.mainThread())
                            .subscribe(
                                    howManyDeleted -> suggestionPublisher
                                            .onNext(getSearchEditString()),
                                    throwable -> showSnackBarError(new ErrorInfo(throwable,
                                            UserAction.DELETE_FROM_HISTORY,
                                            "Deleting item failed")));
                    disposables.add(onDelete);
                })
                .show(), DialogInterface.BUTTON_NEGATIVE);
    }

    @Override
    public boolean onBackPressed() {
        if (suggestionsPanelVisible) {
            // FlipPipe: upstream only swallowed Back once results
            // existed, so during typing one Back press (the Schok's
            // right softkey, easily hit meaning delete or dismiss
            // the keyboard) popped the whole search screen back to
            // the previous page. First Back now just dismisses the
            // suggestions/keyboard and stays in search; a second
            // Back leaves, as expected.
            hideSuggestionsPanel();
            hideKeyboardSearch();
            if (!infoListAdapter.getItemsList().isEmpty() && !isLoading.get()) {
                searchEditText.setText(lastSearchedString);
            }
            McpControl.log("search", "back dismissed suggestions, staying");
            return true;
        }
        McpControl.log("search", "back leaving search");
        return false;
    }


    private Observable<List<SuggestionItem>> getLocalSuggestionsObservable(
            final String query, final int similarQueryLimit) {
        return historyRecordManager
                .getRelatedSearches(query, similarQueryLimit, 25)
                .toObservable()
                .map(searchHistoryEntries ->
                        searchHistoryEntries.stream()
                                .map(entry -> new SuggestionItem(true, entry))
                                .collect(Collectors.toList()));
    }

    private Observable<List<SuggestionItem>> getRemoteSuggestionsObservable(final String query) {
        return ExtractorHelper
                .suggestionsFor(serviceId, query)
                .toObservable()
                .map(strings -> {
                    final List<SuggestionItem> result = new ArrayList<>();
                    for (final String entry : strings) {
                        result.add(new SuggestionItem(false, entry));
                    }
                    return result;
                });
    }

    private void initSuggestionObserver() {
        if (DEBUG) {
            Log.d(TAG, "initSuggestionObserver() called");
        }
        if (suggestionDisposable != null) {
            suggestionDisposable.dispose();
        }

        suggestionDisposable = suggestionPublisher
                .debounce(SUGGESTIONS_DEBOUNCE, TimeUnit.MILLISECONDS)
                .startWithItem(searchString == null ? "" : searchString)
                .switchMap(query -> {
                    // Only show remote suggestions if they are enabled in settings and
                    // the query length is at least THRESHOLD_NETWORK_SUGGESTION
                    final boolean shallShowRemoteSuggestionsNow = showRemoteSuggestions
                            && query.length() >= THRESHOLD_NETWORK_SUGGESTION;

                    if (showLocalSuggestions && shallShowRemoteSuggestionsNow) {
                        return Observable.zip(
                                getLocalSuggestionsObservable(query, 3),
                                getRemoteSuggestionsObservable(query),
                                (local, remote) -> {
                                    remote.removeIf(remoteItem -> local.stream().anyMatch(
                                            localItem -> localItem.equals(remoteItem)));
                                    local.addAll(remote);
                                    return local;
                                })
                                .materialize();
                    } else if (showLocalSuggestions) {
                        return getLocalSuggestionsObservable(query, 25)
                                .materialize();
                    } else if (shallShowRemoteSuggestionsNow) {
                        return getRemoteSuggestionsObservable(query)
                                .materialize();
                    } else {
                        return Single.fromCallable(Collections::<SuggestionItem>emptyList)
                                .toObservable()
                                .materialize();
                    }
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        listNotification -> {
                            if (listNotification.isOnNext()) {
                                if (listNotification.getValue() != null) {
                                    handleSuggestions(listNotification.getValue());
                                }
                            } else if (listNotification.isOnError()
                                    && listNotification.getError() != null
                                    && !ExceptionUtils.isInterruptedCaused(
                                    listNotification.getError())) {
                                showSnackBarError(new ErrorInfo(listNotification.getError(),
                                        UserAction.GET_SUGGESTIONS, searchString, serviceId));
                            }
                        }, throwable -> showSnackBarError(new ErrorInfo(
                                throwable, UserAction.GET_SUGGESTIONS, searchString, serviceId)));
    }

    @Override
    protected void doInitialLoadLogic() {
        // no-op
    }

    /**
     * Perform a search.
     * @param theSearchString the trimmed search string
     * @param theContentFilter the content filter to use. FIXME: unused param
     * @param theSortFilter FIXME: unused param
     */
    private void search(@NonNull final String theSearchString,
                        final String[] theContentFilter,
                        final String theSortFilter) {
        if (DEBUG) {
            Log.d(TAG, "search() called with: query = [" + theSearchString + "]");
        }
        if (theSearchString.isEmpty()) {
            return;
        }
        cancelPendingMultiTapSuggestions();
        multiTapHandler.reset();

        // Check if theSearchString is a URL which can be opened by NewPipe directly
        // and open it if possible.
        try {
            final StreamingService streamingService = NewPipe.getServiceByUrl(theSearchString);
            showLoading();
            disposables.add(Observable
                    .fromCallable(() -> NavigationHelper.getIntentByLink(activity,
                            streamingService, theSearchString))
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(intent -> {
                        getFM().popBackStackImmediate();
                        activity.startActivity(intent);
                    }, throwable -> showTextError(getString(R.string.unsupported_url))));
            return;
        } catch (final Exception ignored) {
            // Exception occurred, it's not a url
        }

        // prepare search
        lastSearchedString = this.searchString;
        this.searchString = theSearchString;
        infoListAdapter.clearStreamItemList();
        hideSuggestionsPanel();
        showMetaInfoInTextView(null, searchBinding.searchMetaInfoTextView,
                searchBinding.searchMetaInfoSeparator, disposables);
        hideKeyboardSearch();

        // store search query if search history is enabled
        disposables.add(historyRecordManager.onSearched(serviceId, theSearchString)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        ignored -> {
                        },
                        throwable -> showSnackBarError(new ErrorInfo(throwable, UserAction.SEARCHED,
                                theSearchString, serviceId))
                ));

        // load search results
        McpControl.log("search", "submitted \"" + theSearchString + "\"");
        suggestionPublisher.onNext(theSearchString);
        startLoading(false);
    }

    @Override
    public void startLoading(final boolean forceLoad) {
        super.startLoading(forceLoad);
        disposables.clear();
        if (searchDisposable != null) {
            searchDisposable.dispose();
        }
        searchDisposable = ExtractorHelper.searchFor(serviceId,
                searchString,
                Arrays.asList(contentFilter),
                sortFilter)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doOnEvent((searchResult, throwable) -> isLoading.set(false))
                .subscribe(this::handleResult, this::onItemError);

    }

    @Override
    protected void loadMoreItems() {
        if (!Page.isValid(nextPage)) {
            return;
        }
        isLoading.set(true);
        showListFooter(true);
        if (searchDisposable != null) {
            searchDisposable.dispose();
        }
        searchDisposable = ExtractorHelper.getMoreSearchItems(
                serviceId,
                searchString,
                asList(contentFilter),
                sortFilter,
                nextPage)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doOnEvent((nextItemsResult, throwable) -> isLoading.set(false))
                .subscribe(this::handleNextItems, this::onItemError);
    }

    @Override
    protected boolean hasMoreItems() {
        return Page.isValid(nextPage);
    }

    @Override
    protected void onItemSelected(final InfoItem selectedItem) {
        super.onItemSelected(selectedItem);
        hideKeyboardSearch();
    }

    private void onItemError(final Throwable exception) {
        McpControl.log("error", "search failed: "
                + exception.getClass().getSimpleName()
                + ": " + String.valueOf(exception.getMessage()));
        if (exception instanceof SearchExtractor.NothingFoundException) {
            infoListAdapter.clearStreamItemList();
            showEmptyState();
        } else {
            showError(new ErrorInfo(exception, UserAction.SEARCHED, searchString, serviceId,
                    getOpenInBrowserUrlForErrors()));
        }
    }

    @Nullable
    private String getOpenInBrowserUrlForErrors() {
        if (TextUtils.isEmpty(searchString)) {
            return null;
        }
        try {
            return service.getSearchQHFactory().getUrl(searchString,
                    Arrays.asList(contentFilter), sortFilter);
        } catch (final NullPointerException | ParsingException ignored) {
            return null;
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Utils
    //////////////////////////////////////////////////////////////////////////*/

    private void restorePersistedFilter() {
        if (service == null || activity == null) {
            return;
        }
        final String[] availableFilters =
                service.getSearchQHFactory().getAvailableContentFilter();
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        final String currentOrPersisted = getActiveFilterKey() != null
                ? getActiveFilterKey()
                : NewPipeSettings.getSearchContentFilter(activity, prefs, serviceId);
        final String resolved = SearchFilterHelper.resolveInitialFilter(
                serviceId, availableFilters, currentOrPersisted);
        if (resolved != null) {
            contentFilter = new String[] {resolved};
            syncOverflowMenuChecked(resolved);
        }
    }

    private void initFilterChips() {
        if (searchBinding == null) {
            return;
        }
        searchBinding.searchFilterChips.removeAllViews();
        filterChipViews.clear();
        orderedFilterChipViews.clear();

        if (service == null || getContext() == null) {
            searchBinding.searchFilterBar.setVisibility(View.GONE);
            updateChipFocusTargets();
            return;
        }

        final String[] availableFilters =
                service.getSearchQHFactory().getAvailableContentFilter();
        final List<String> orderedFilters =
                SearchFilterHelper.orderContentFilters(serviceId, availableFilters);
        if (!SearchFilterHelper.shouldShowFilterBar(orderedFilters)) {
            searchBinding.searchFilterBar.setVisibility(View.GONE);
            updateChipFocusTargets();
            return;
        }

        final LayoutInflater inflater = LayoutInflater.from(getContext());
        final Context context = getContext();
        for (final String filter : orderedFilters) {
            final TextView chip = (TextView) inflater.inflate(
                    R.layout.item_search_filter_chip, searchBinding.searchFilterChips, false);
            chip.setId(View.generateViewId());
            chip.setText(ServiceHelper.getTranslatedFilterString(filter, context));
            chip.setTag(filter);
            chip.setNextFocusUpId(R.id.toolbar_search_edit_text);
            chip.setOnClickListener(v -> selectContentFilter(filter, true));
            chip.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    scrollChipIntoView(v);
                }
            });
            searchBinding.searchFilterChips.addView(chip);
            filterChipViews.put(filter, chip);
            orderedFilterChipViews.add(chip);
        }

        final int chipCount = orderedFilterChipViews.size();
        for (int i = 0; i < chipCount; i++) {
            final TextView chip = orderedFilterChipViews.get(i);
            chip.setNextFocusLeftId(i > 0
                    ? orderedFilterChipViews.get(i - 1).getId()
                    : chip.getId());
            chip.setNextFocusRightId(i < chipCount - 1
                    ? orderedFilterChipViews.get(i + 1).getId()
                    : chip.getId());
        }

        searchBinding.searchFilterBar.setVisibility(View.VISIBLE);
        updateChipSelection(getActiveFilterKey());
        updateChipFocusTargets();
    }

    private void selectContentFilter(@NonNull final String filterKey,
                                     final boolean triggerSearch) {
        contentFilter = new String[] {filterKey};

        if (activity != null) {
            final SharedPreferences prefs =
                    PreferenceManager.getDefaultSharedPreferences(activity);
            NewPipeSettings.setSearchContentFilter(activity, prefs, serviceId, filterKey);
        }

        updateSearchHint();
        updateChipSelection(filterKey);
        syncOverflowMenuChecked(filterKey);
        updateChipFocusTargets();

        if (triggerSearch && !TextUtils.isEmpty(searchString)) {
            search(searchString, contentFilter, sortFilter);
        }
    }

    private void updateSearchHint() {
        if (service == null || searchEditText == null || getContext() == null) {
            return;
        }
        final String activeFilter = getActiveFilterKey();
        final boolean isNotFiltered = TextUtils.isEmpty(activeFilter)
                || YoutubeSearchQueryHandlerFactory.ALL.equals(activeFilter);
        if (isNotFiltered) {
            searchEditText.setHint(
                    getString(R.string.search_with_service_name,
                            service.getServiceInfo().getName()));
        } else {
            searchEditText.setHint(getString(R.string.search_with_service_name_and_filter,
                    service.getServiceInfo().getName(),
                    ServiceHelper.getTranslatedFilterString(activeFilter, getContext())));
        }
    }

    private void updateChipSelection(@Nullable final String activeFilter) {
        if (getContext() == null || filterChipViews.isEmpty()) {
            return;
        }
        final int selectedTextColor = ContextCompat.getColor(getContext(), R.color.white);
        final int defaultTextColor = resolveDefaultChipTextColor(getContext());
        View activeChip = null;

        for (final Map.Entry<String, TextView> entry : filterChipViews.entrySet()) {
            final boolean selected = entry.getKey().equals(activeFilter);
            final TextView chip = entry.getValue();
            chip.setSelected(selected);
            chip.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
            chip.setTextColor(selected ? selectedTextColor : defaultTextColor);
            if (selected) {
                activeChip = chip;
            }
        }
        if (activeChip != null) {
            scrollChipIntoView(activeChip);
        }
    }

    private int resolveDefaultChipTextColor(@NonNull final Context context) {
        final TypedArray attrs = context.obtainStyledAttributes(
                new int[] {android.R.attr.textColorPrimary});
        try {
            return attrs.getColor(0, ContextCompat.getColor(context, R.color.black));
        } finally {
            attrs.recycle();
        }
    }

    private void scrollChipIntoView(@NonNull final View chip) {
        if (searchBinding == null) {
            return;
        }
        searchBinding.searchFilterBar.post(() -> {
            if (searchBinding == null) {
                return;
            }
            final int scrollWidth = searchBinding.searchFilterBar.getWidth();
            if (scrollWidth <= 0) {
                return;
            }
            final int targetX = Math.max(0,
                    chip.getLeft() - (scrollWidth - chip.getWidth()) / 2);
            searchBinding.searchFilterBar.smoothScrollTo(targetX, 0);
        });
    }

    private void syncOverflowMenuChecked(@Nullable final String activeFilter) {
        if (activeFilter == null) {
            return;
        }
        for (int i = 0; i < menuItemToFilterName.size(); i++) {
            if (activeFilter.equals(menuItemToFilterName.valueAt(i))) {
                filterItemCheckedId = menuItemToFilterName.keyAt(i);
                if (optionsMenu != null) {
                    restoreFilterChecked(optionsMenu, filterItemCheckedId);
                }
                return;
            }
        }
    }

    private void updateChipFocusTargets() {
        if (searchBinding == null) {
            return;
        }
        final int contentTargetId = getContentFocusTargetId();
        final boolean barVisible = searchBinding.searchFilterBar.getVisibility() == View.VISIBLE
                && !orderedFilterChipViews.isEmpty();

        if (barVisible) {
            final View activeChip = getActiveChipView();
            final int activeChipId = activeChip != null
                    ? activeChip.getId()
                    : orderedFilterChipViews.get(0).getId();
            if (searchEditText != null) {
                searchEditText.setNextFocusDownId(activeChipId);
            }
            if (searchClear != null) {
                searchClear.setNextFocusDownId(activeChipId);
            }
            for (final TextView chip : orderedFilterChipViews) {
                chip.setNextFocusDownId(contentTargetId);
            }
            searchBinding.correctSuggestion.setNextFocusUpId(activeChipId);
        } else {
            if (searchEditText != null) {
                searchEditText.setNextFocusDownId(contentTargetId);
            }
            if (searchClear != null) {
                searchClear.setNextFocusDownId(contentTargetId);
            }
            searchBinding.correctSuggestion.setNextFocusUpId(R.id.toolbar_search_edit_text);
        }
    }

    private int getContentFocusTargetId() {
        if (suggestionsPanelVisible) {
            return R.id.suggestions_list;
        }
        if (searchBinding != null
                && searchBinding.correctSuggestion.getVisibility() == View.VISIBLE) {
            return R.id.correct_suggestion;
        }
        return R.id.items_list;
    }

    @Nullable
    private String getActiveFilterKey() {
        if (contentFilter != null && contentFilter.length > 0
                && !TextUtils.isEmpty(contentFilter[0])) {
            return contentFilter[0];
        }
        return null;
    }

    @Nullable
    private View getActiveChipView() {
        final String activeFilter = getActiveFilterKey();
        if (activeFilter != null) {
            return filterChipViews.get(activeFilter);
        }
        return null;
    }

    private void setQuery(final int theServiceId,
                          final String theSearchString,
                          final String[] theContentFilter,
                          final String theSortFilter) {
        serviceId = theServiceId;
        searchString = theSearchString;
        contentFilter = theContentFilter;
        sortFilter = theSortFilter;
    }

    private String getSearchEditString() {
        return searchEditText.getText().toString();
    }

    private boolean isSearchEditBlank() {
        return isBlank(getSearchEditString());
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Suggestion Results
    //////////////////////////////////////////////////////////////////////////*/

    public void handleSuggestions(@NonNull final List<SuggestionItem> suggestions) {
        if (DEBUG) {
            Log.d(TAG, "handleSuggestions() called with: suggestions = [" + suggestions + "]");
        }
        suggestionListAdapter.submitList(suggestions,
                () -> {
                    if (searchBinding != null) {
                        searchBinding.suggestionsList.scrollToPosition(0);
                    }
                });

        if (suggestionsPanelVisible && isErrorPanelVisible()) {
            hideLoading();
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Contract
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void hideLoading() {
        super.hideLoading();
        showListFooter(false);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Search Results
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void handleResult(@NonNull final SearchInfo result) {
        // FlipPipe: record the outcome, not just the submit, so the
        // MCP event log can tell "searched, got nothing" apart from
        // "query never submitted" when Joe reads it back.
        McpControl.log("search", "results " + result.getRelatedItems().size()
                + " for \"" + searchString + "\""
                + (result.getErrors().isEmpty() ? ""
                        : ", errors " + result.getErrors().size()
                                + " first " + result.getErrors().get(0)
                                        .getClass().getSimpleName()));
        final List<Throwable> exceptions = result.getErrors();
        if (!exceptions.isEmpty()
                && !(exceptions.size() == 1
                && exceptions.get(0) instanceof SearchExtractor.NothingFoundException)) {
            showSnackBarError(new ErrorInfo(result.getErrors(), UserAction.SEARCHED,
                    searchString, serviceId, getOpenInBrowserUrlForErrors()));
        }

        searchSuggestion = result.getSearchSuggestion();
        if (searchSuggestion != null) {
            searchSuggestion = searchSuggestion.trim();
        }
        isCorrectedSearch = result.isCorrectedSearch();

        // List<MetaInfo> cannot be bundled without creating some containers
        metaInfo = result.getMetaInfo().toArray(new MetaInfo[0]);
        showMetaInfoInTextView(result.getMetaInfo(), searchBinding.searchMetaInfoTextView,
                searchBinding.searchMetaInfoSeparator, disposables);

        handleSearchSuggestion();

        lastSearchedString = searchString;
        nextPage = result.getNextPage();

        if (infoListAdapter.getItemsList().isEmpty()) {
            if (!result.getRelatedItems().isEmpty()) {
                infoListAdapter.addInfoItemList(result.getRelatedItems());
            } else {
                infoListAdapter.clearStreamItemList();
                showEmptyState();
                return;
            }
        }

        super.handleResult(result);
    }

    private void handleSearchSuggestion() {
        if (TextUtils.isEmpty(searchSuggestion)) {
            searchBinding.correctSuggestion.setVisibility(View.GONE);
        } else {
            final String helperText = getString(isCorrectedSearch
                    ? R.string.search_showing_result_for
                    : R.string.did_you_mean);

            final String highlightedSearchSuggestion =
                    "<b><i>" + Html.escapeHtml(searchSuggestion) + "</i></b>";
            final String text = String.format(helperText, highlightedSearchSuggestion);
            searchBinding.correctSuggestion.setText(HtmlCompat.fromHtml(text,
                    HtmlCompat.FROM_HTML_MODE_LEGACY));

            searchBinding.correctSuggestion.setOnClickListener(v -> {
                searchBinding.correctSuggestion.setVisibility(View.GONE);
                search(searchSuggestion, contentFilter, sortFilter);
                searchEditText.setText(searchSuggestion);
            });

            searchBinding.correctSuggestion.setOnLongClickListener(v -> {
                searchEditText.setText(searchSuggestion);
                searchEditText.setSelection(searchSuggestion.length());
                showKeyboardSearch();
                return true;
            });

            // FlipPipe: no long-press on a flip phone; Menu or * on the
            // focused suggestion runs the long-press action (put the
            // suggestion into the search box for editing).
            searchBinding.correctSuggestion.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN
                        && (keyCode == KeyEvent.KEYCODE_MENU
                        || keyCode == KeyEvent.KEYCODE_STAR)) {
                    return v.performLongClick();
                }
                return false;
            });

            searchBinding.correctSuggestion.setVisibility(View.VISIBLE);
        }
        updateChipFocusTargets();
    }

    @Override
    public void handleNextItems(final ListExtractor.InfoItemsPage<?> result) {
        McpControl.log("search", "more results " + result.getItems().size()
                + (result.getErrors().isEmpty() ? ""
                        : ", errors " + result.getErrors().size()));
        showListFooter(false);
        infoListAdapter.addInfoItemList(result.getItems());

        if (!result.getErrors().isEmpty()) {
            // nextPage should be non-null at this point, because it refers to the page
            // whose results are handled here, but let's check it anyway
            if (nextPage == null) {
                showSnackBarError(new ErrorInfo(result.getErrors(), UserAction.SEARCHED,
                        "\"" + searchString + "\" → nextPage == null", serviceId,
                        getOpenInBrowserUrlForErrors()));
            } else {
                showSnackBarError(new ErrorInfo(result.getErrors(), UserAction.SEARCHED,
                        "\"" + searchString + "\" → pageUrl: " + nextPage.getUrl() + ", "
                                + "pageIds: " + nextPage.getIds() + ", "
                                + "pageCookies: " + nextPage.getCookies(),
                        serviceId, getOpenInBrowserUrlForErrors()));
            }
        }

        // keep the reassignment of nextPage after the error handling to ensure that nextPage
        // still holds the correct value during the error handling
        nextPage = result.getNextPage();
        super.handleNextItems(result);
    }

    @Override
    public void handleError() {
        super.handleError();
        hideSuggestionsPanel();
        hideKeyboardSearch();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Suggestion item touch helper
    //////////////////////////////////////////////////////////////////////////*/

    public int getSuggestionMovementFlags(@NonNull final RecyclerView.ViewHolder viewHolder) {
        final int position = viewHolder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) {
            return 0;
        }

        final SuggestionItem item = suggestionListAdapter.getCurrentList().get(position);
        return item.fromHistory ? makeMovementFlags(0,
                ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) : 0;
    }

    public void onSuggestionItemSwiped(@NonNull final RecyclerView.ViewHolder viewHolder) {
        final int position = viewHolder.getBindingAdapterPosition();
        final String query = suggestionListAdapter.getCurrentList().get(position).query;
        final Disposable onDelete = historyRecordManager.deleteSearchHistory(query)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        howManyDeleted -> suggestionPublisher
                                .onNext(getSearchEditString()),
                        throwable -> showSnackBarError(new ErrorInfo(throwable,
                                UserAction.DELETE_FROM_HISTORY, "Deleting item failed")));
        disposables.add(onDelete);
    }
}
