package org.schabi.newpipe.player;

import static org.schabi.newpipe.QueueItemMenuUtil.openPopupMenu;
import static org.schabi.newpipe.QueueItemMenuUtil.toggleFavorite;
import static org.schabi.newpipe.player.helper.PlayerHelper.formatSpeed;

import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.ServiceConnection;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.exoplayer2.PlaybackParameters;
import com.google.android.material.snackbar.Snackbar;

import org.schabi.newpipe.R;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.databinding.ActivityPlayerQueueControlBinding;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.fragments.OnScrollBelowItemsListener;
import org.schabi.newpipe.local.dialog.PlaylistDialog;
import org.schabi.newpipe.player.event.PlayerEventListener;
import org.schabi.newpipe.player.helper.PlaybackParameterDialog;
import org.schabi.newpipe.player.helper.PlayerHelper;
import org.schabi.newpipe.player.mediaitem.MediaItemTag;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueueAdapter;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;
import org.schabi.newpipe.player.playqueue.PlayQueueItemBuilder;
import org.schabi.newpipe.player.playqueue.PlayQueueItemHolder;
import org.schabi.newpipe.player.playqueue.PlayQueueItemTouchCallback;
import org.schabi.newpipe.player.playqueue.PlayQueueSnapshotStore;
import org.schabi.newpipe.player.sponsorblock.SponsorBlockSegment;
import org.schabi.newpipe.player.sponsorblock.SponsorBlockSettings;
import org.schabi.newpipe.player.ui.PlaybackControlAccessibilityHelper;
import org.schabi.newpipe.util.AccessibilityStatusHelper;
import org.schabi.newpipe.util.InlineFilterBarController;
import org.schabi.newpipe.util.KeyHelper;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.PermissionHelper;
import org.schabi.newpipe.util.QueuePickerHelper;
import org.schabi.newpipe.util.ServiceHelper;
import org.schabi.newpipe.util.ThemeHelper;
import org.schabi.newpipe.views.FocusOverlayView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;

public final class PlayQueueActivity extends AppCompatActivity
        implements PlayerEventListener, SeekBar.OnSeekBarChangeListener,
        View.OnClickListener, PlaybackParameterDialog.Callback {

    private static final String TAG = PlayQueueActivity.class.getSimpleName();

    private static final int SMOOTH_SCROLL_MAXIMUM_DISTANCE = 80;
    private static final int UNDO_SNACKBAR_DURATION_MS = 5000;

    private static final int MENU_ID_AUDIO_TRACK = 71;
    private static final int SPONSORBLOCK_UNDO_DURATION_MS = 5000;

    private static final String A11Y_KEY_SEEK = "play_queue_seek";
    private static final String A11Y_KEY_BUFFERING = "play_queue_buffering";
    private static final String A11Y_KEY_REPEAT = "play_queue_repeat";
    private static final String A11Y_KEY_SHUFFLE = "play_queue_shuffle";

    private static final List<QueueDialogAction> SORT_UPCOMING_ACTIONS = buildSortUpcomingActions();
    private static final List<QueueDialogAction> CLEAN_UP_QUEUE_ACTIONS =
            buildCleanUpQueueActions();
    private static final List<QueueDialogAction> REORDER_UPCOMING_DIALOG_ACTIONS =
            buildReorderUpcomingDialogActions();

    private static final int[] SLEEP_TIMER_PRESETS_MINUTES = {15, 30, 45, 60, 90};
    private static final long SLEEP_TIMER_REFRESH_INTERVAL_MS = 1000L;

    private final AccessibilityStatusHelper accessibilityStatusHelper =
            new AccessibilityStatusHelper();

    private Player player;
    @Nullable
    private PlayerService playerService;
    @Nullable
    private Disposable restoreCheckDisposable;

    private boolean serviceBound;
    private ServiceConnection serviceConnection;

    private boolean seeking;
    private boolean isActivityResumed;

    private final Handler sleepTimerUiHandler = new Handler(Looper.getMainLooper());
    private final Runnable sleepTimerUiRunnable = new Runnable() {
        @Override
        public void run() {
            updateSleepTimerIndicator();
            if (isActivityResumed && player != null && player.getSleepTimerRemainingMs() > 0L) {
                sleepTimerUiHandler.postDelayed(this, SLEEP_TIMER_REFRESH_INTERVAL_MS);
            }
        }
    };

    /**
     * The calculated max width for {@code R.id.queue_total_duration}
     * used to set a fixed width for the TextView to prevent {@code R.id.artist_name}
     * from resetting to left when updating the duration text. */
    private int queueDurationWidth;

    ////////////////////////////////////////////////////////////////////////////
    // Views
    ////////////////////////////////////////////////////////////////////////////

    private ActivityPlayerQueueControlBinding queueControlBinding;

    private ItemTouchHelper itemTouchHelper;

    private Menu menu;

    private InlineFilterBarController filterBarController;

    @Nullable
    private PlayQueueAdapter playQueueAdapter;

    @Nullable
    private Snackbar undoSnackbar;

    private final CompositeDisposable disposables = new CompositeDisposable();

    ////////////////////////////////////////////////////////////////////////////
    // Activity Lifecycle
    ////////////////////////////////////////////////////////////////////////////

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // FlipPipe: volume keys always drive the music stream here.
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        ThemeHelper.setTheme(this, ServiceHelper.getSelectedServiceId(this));

        queueControlBinding = ActivityPlayerQueueControlBinding.inflate(getLayoutInflater());
        setContentView(queueControlBinding.getRoot());
        accessibilityStatusHelper.attachToLifecycle(this);
        accessibilityStatusHelper.attachToView(queueControlBinding.getRoot());
        // FlipPipe: visible D-pad focus on the queue screen, as elsewhere.
        FocusOverlayView.setupFocusObserver(this);

        setSupportActionBar(queueControlBinding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.title_activity_play_queue);
        }

        filterBarController = new InlineFilterBarController(
                queueControlBinding.getRoot(), queueControlBinding.playQueue,
                this::onFilterQueryChanged, () -> 0
        );

        serviceConnection = getServiceConnection();
        bind();
    }

    @Override
    public void onBackPressed() {
        if (filterBarController != null && filterBarController.handleBackPressed()) {
            return;
        }
        super.onBackPressed();
    }

    private boolean isFilterActive() {
        return filterBarController != null && filterBarController.isFilterActive();
    }

    private void onFilterQueryChanged(final String query) {
        if (playQueueAdapter != null) {
            playQueueAdapter.setFilterQuery(query);
        }
        updateEmptyFilterState();
    }

    private void updateEmptyFilterState() {
        if (filterBarController == null) {
            return;
        }
        final boolean showEmptyFilter = playQueueAdapter != null
                && playQueueAdapter.isFilterActive()
                && !playQueueAdapter.getItems().isEmpty()
                && playQueueAdapter.getDisplayedItemCount() == 0;
        filterBarController.updateEmptyState(showEmptyFilter);
    }

    @Override
    public boolean onCreateOptionsMenu(final Menu m) {
        this.menu = m;
        getMenuInflater().inflate(R.menu.menu_play_queue, m);
        getMenuInflater().inflate(R.menu.menu_play_queue_bg, m);
        buildAudioTrackMenu();
        onMaybeMuteChanged();
        // to avoid null reference
        if (player != null) {
            onPlaybackParameterChanged(player.getPlaybackParameters());
        }
        return true;
    }

    // Allow to setup visibility of menuItems
    @Override
    public boolean onPrepareOptionsMenu(final Menu m) {
        final boolean hasPlayer = player != null;
        for (int i = 0; i < m.size(); i++) {
            final MenuItem item = m.getItem(i);
            final int id = item.getItemId();
            if (id != R.id.action_settings && id != R.id.action_system_audio) {
                item.setVisible(hasPlayer);
            }
        }
        if (hasPlayer) {
            menu.findItem(R.id.action_switch_popup).setVisible(!player.popupPlayerSelected());
            menu.findItem(R.id.action_switch_background).setVisible(!player.audioPlayerSelected());
            buildAudioTrackMenu();
        }
        return super.onPrepareOptionsMenu(m);
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        final int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            finish();
            return true;
        } else if (itemId == R.id.action_settings) {
            NavigationHelper.openSettings(this);
            return true;
        } else if (itemId == R.id.action_filter) {
            if (filterBarController != null) {
                filterBarController.open();
            }
            return true;
        } else if (itemId == R.id.action_sleep_timer) {
            openSleepTimerDialog();
            return true;
        } else if (itemId == R.id.action_jump_to_playing) {
            jumpToPlaying();
            return true;
        } else if (itemId == R.id.action_sort_upcoming_picker) {
            openSortUpcomingPicker();
            return true;
        } else if (itemId == R.id.action_clean_up_queue_picker) {
            openCleanUpQueuePicker();
            return true;
        } else if (itemId == R.id.action_reorder_upcoming_picker) {
            openReorderUpcomingPicker();
            return true;
        } else if (itemId == R.id.action_append_playlist) {
            PlaylistDialog.showForPlayQueue(player, getSupportFragmentManager());
            return true;
        } else if (itemId == R.id.action_playback_speed) {
            openPlaybackParameterDialog();
            return true;
        } else if (itemId == R.id.action_mute) {
            player.toggleMute();
            return true;
        } else if (itemId == R.id.action_system_audio) {
            startActivity(new Intent(Settings.ACTION_SOUND_SETTINGS));
            return true;
        } else if (itemId == R.id.action_switch_main) {
            this.player.setRecovery();
            NavigationHelper.playOnMainPlayer(this, player.getPlayQueue(), true);
            return true;
        } else if (itemId == R.id.action_switch_popup) {
            if (PermissionHelper.isPopupEnabledElseAsk(this)) {
                this.player.setRecovery();
                NavigationHelper.playOnPopupPlayer(this, player.getPlayQueue(), true);
            }
            return true;
        } else if (itemId == R.id.action_switch_background) {
            this.player.setRecovery();
            NavigationHelper.playOnBackgroundPlayer(this, player.getPlayQueue(), true);
            return true;
        }

        if (item.getGroupId() == MENU_ID_AUDIO_TRACK) {
            onAudioTrackClick(item.getItemId());
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void openSleepTimerDialog() {
        if (player == null) {
            return;
        }
        final CharSequence[] options = new CharSequence[SLEEP_TIMER_PRESETS_MINUTES.length + 2];
        options[0] = getString(R.string.sleep_timer_option_off);
        for (int i = 0; i < SLEEP_TIMER_PRESETS_MINUTES.length; i++) {
            options[i + 1] = getString(R.string.sleep_timer_option_minutes,
                    SLEEP_TIMER_PRESETS_MINUTES[i]);
        }
        final int endOfTrackIndex = options.length - 1;
        options[endOfTrackIndex] = getString(R.string.sleep_timer_end_of_track);

        int checkedItem = 0;
        if (player.isSleepTimerEndOfTrack()) {
            checkedItem = endOfTrackIndex;
        } else if (player.getSleepTimerRemainingMs() > 0L) {
            final int activeMinutes = player.getSleepTimerMinutes();
            for (int i = 0; i < SLEEP_TIMER_PRESETS_MINUTES.length; i++) {
                if (SLEEP_TIMER_PRESETS_MINUTES[i] == activeMinutes) {
                    checkedItem = i + 1;
                    break;
                }
            }
        }

        new AlertDialog.Builder(this).setTitle(R.string.sleep_timer)
                .setSingleChoiceItems(options, checkedItem, (dialog, which) -> {
                    if (player != null) {
                        if (which == 0) {
                            player.cancelSleepTimer();
                        } else if (which == endOfTrackIndex) {
                            player.setSleepTimerEndOfTrack();
                        } else {
                            player.setSleepTimerMinutes(SLEEP_TIMER_PRESETS_MINUTES[which - 1]);
                        }
                        updateSleepTimerIndicator();
                        updateSleepTimerRefreshLoop();
                    }
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void openSortUpcomingPicker() {
        openActionPickerForDialogActions(
                R.string.sort_upcoming_picker_title, SORT_UPCOMING_ACTIONS);
    }

    private void openCleanUpQueuePicker() {
        openActionPickerForDialogActions(
                R.string.clean_up_queue_picker_title, CLEAN_UP_QUEUE_ACTIONS);
    }

    private void openReorderUpcomingPicker() {
        final List<QueuePickerHelper.ActionItem> items = new ArrayList<>();
        items.add(new QueuePickerHelper.ActionItem(
                R.string.reverse_upcoming, this::reverseUpcoming));
        for (final QueueDialogAction action : REORDER_UPCOMING_DIALOG_ACTIONS) {
            items.add(new QueuePickerHelper.ActionItem(
                    action.titleRes, () -> openQueueActionDialog(action)));
        }
        QueuePickerHelper.showActionPicker(this, R.string.reorder_upcoming_picker_title, items);
    }

    private void openActionPickerForDialogActions(
            @StringRes final int titleRes, final List<QueueDialogAction> actions) {
        final List<QueuePickerHelper.ActionItem> items = new ArrayList<>(actions.size());
        for (final QueueDialogAction action : actions) {
            items.add(new QueuePickerHelper.ActionItem(
                    action.titleRes, () -> openQueueActionDialog(action)));
        }
        QueuePickerHelper.showActionPicker(this, titleRes, items);
    }

    private static List<QueueDialogAction> buildSortUpcomingActions() {
        return Collections.unmodifiableList(Arrays.asList(new QueueDialogAction(
                        R.string.sort_upcoming, R.string.sort_upcoming_message,
                        R.string.sort, R.string.upcoming_sorted,
                        R.string.upcoming_already_sorted, PlayQueue::sortUpcomingByTitle),
                new QueueDialogAction(R.string.sort_upcoming_title_desc,
                        R.string.sort_upcoming_title_desc_message, R.string.sort,
                        R.string.upcoming_sorted, R.string.upcoming_already_sorted,
                        PlayQueue::sortUpcomingByTitleDescending),
                new QueueDialogAction(R.string.sort_upcoming_artist,
                        R.string.sort_upcoming_artist_message, R.string.sort,
                        R.string.upcoming_sorted_artist,
                        R.string.upcoming_already_sorted, PlayQueue::sortUpcomingByArtist),
                new QueueDialogAction(R.string.sort_upcoming_artist_desc,
                        R.string.sort_upcoming_artist_desc_message, R.string.sort,
                        R.string.upcoming_sorted_artist, R.string.upcoming_already_sorted,
                        PlayQueue::sortUpcomingByArtistDescending),
                new QueueDialogAction(R.string.sort_upcoming_duration,
                        R.string.sort_upcoming_duration_message, R.string.sort,
                        R.string.upcoming_sorted_duration, R.string.upcoming_already_sorted,
                        PlayQueue::sortUpcomingByDuration),
                new QueueDialogAction(R.string.sort_upcoming_duration_desc,
                        R.string.sort_upcoming_duration_desc_message, R.string.sort,
                        R.string.upcoming_sorted_duration, R.string.upcoming_already_sorted,
                        PlayQueue::sortUpcomingByDurationDescending),
                new QueueDialogAction(R.string.sort_upcoming_service,
                        R.string.sort_upcoming_service_message, R.string.sort,
                        R.string.upcoming_sorted_service, R.string.upcoming_already_sorted,
                        PlayQueue::sortUpcomingByService),
                new QueueDialogAction(R.string.sort_upcoming_service_desc,
                        R.string.sort_upcoming_service_desc_message, R.string.sort,
                        R.string.upcoming_sorted_service, R.string.upcoming_already_sorted,
                        PlayQueue::sortUpcomingByServiceDescending),
                new QueueDialogAction(R.string.sort_upcoming_type,
                        R.string.sort_upcoming_type_message, R.string.sort,
                        R.string.upcoming_sorted_type, R.string.upcoming_already_sorted,
                        PlayQueue::sortUpcomingByType), new QueueDialogAction(
                        R.string.sort_upcoming_type_desc, R.string.sort_upcoming_type_desc_message,
                        R.string.sort, R.string.upcoming_sorted_type,
                        R.string.upcoming_already_sorted, PlayQueue::sortUpcomingByTypeDescending)
        ));
    }

    private static List<QueueDialogAction> buildCleanUpQueueActions() {
        final Predicate<PlayQueue> hasMultipleTracks = queue -> queue.size() > 1;
        return Collections.unmodifiableList(Arrays.asList(
                new QueueDialogAction(R.string.remove_duplicates,
                        R.string.remove_duplicates_queue_message, R.string.remove,
                        R.string.duplicates_removed, R.string.no_duplicates_in_queue,
                        PlayQueue::removeDuplicates)
                        .requireQueue(hasMultipleTracks, false), new QueueDialogAction(
                        R.string.remove_duplicate_titles, R.string.remove_duplicate_titles_message,
                        R.string.remove, R.string.duplicate_titles_removed,
                        R.string.no_duplicate_titles_in_queue, PlayQueue::removeDuplicateTitles),
                // No still-loading guard: fetches append after current, trimming before it is safe.
                new QueueDialogAction(R.string.remove_played,
                        R.string.remove_played_message, R.string.remove, R.string.played_removed,
                        R.string.no_played_in_queue, PlayQueue::removePlayed)
                        .requireQueue(queue -> queue.getIndex() > 0, true)
                        .allowIncomplete(),
                new QueueDialogAction(
                        R.string.remove_upcoming, R.string.remove_upcoming_message,
                        R.string.remove, R.string.upcoming_removed, R.string.no_upcoming_in_queue,
                        PlayQueue::removeUpcoming)
                        .requireQueue(queue -> queue.getIndex() < queue.size() - 1, true),
                new QueueDialogAction(R.string.remove_short_tracks,
                        R.string.remove_short_tracks_message, R.string.remove,
                        R.string.short_tracks_removed, R.string.no_short_tracks_in_queue,
                        PlayQueue::removeShortTracks).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.remove_medium_tracks,
                        R.string.remove_medium_tracks_message, R.string.remove,
                        R.string.medium_tracks_removed, R.string.no_medium_tracks_in_queue,
                        PlayQueue::removeMediumTracks).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.remove_long_tracks,
                        R.string.remove_long_tracks_message, R.string.remove,
                        R.string.long_tracks_removed, R.string.no_long_tracks_in_queue,
                        PlayQueue::removeLongTracks).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_longer_than_current,
                        R.string.remove_longer_than_current_message, R.string.remove,
                        R.string.longer_than_current_removed,
                        R.string.no_longer_than_current_in_queue,
                        PlayQueue::removeLongerThanCurrent)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_shorter_than_current,
                        R.string.remove_shorter_than_current_message, R.string.remove,
                        R.string.shorter_than_current_removed,
                        R.string.no_shorter_than_current_in_queue,
                        PlayQueue::removeShorterThanCurrent)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_live_tracks, R.string.remove_live_tracks_message,
                        R.string.remove, R.string.live_tracks_removed,
                        R.string.no_live_tracks_in_queue,
                        PlayQueue::removeLiveTracks)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_failed_tracks, R.string.remove_failed_tracks_message,
                        R.string.remove, R.string.failed_tracks_removed,
                        R.string.no_failed_tracks_in_queue,
                        PlayQueue::removeFailedTracks)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_auto_queued_tracks,
                        R.string.remove_auto_queued_tracks_message, R.string.remove,
                        R.string.auto_queued_tracks_removed,
                        R.string.no_auto_queued_tracks_in_queue,
                        PlayQueue::removeAutoQueuedTracks)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_chosen_tracks, R.string.remove_chosen_tracks_message,
                        R.string.remove, R.string.chosen_tracks_removed,
                        R.string.no_chosen_tracks_in_queue,
                        PlayQueue::removeChosenTracks)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_local_tracks, R.string.remove_local_tracks_message,
                        R.string.remove, R.string.local_tracks_removed,
                        R.string.no_local_tracks_in_queue,
                        PlayQueue::removeLocalTracks)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_streamed_tracks,
                        R.string.remove_streamed_tracks_message,
                        R.string.remove,
                        R.string.streamed_tracks_removed,
                        R.string.no_streamed_tracks_in_queue,
                        PlayQueue::removeStreamedTracks)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.keep_current_artist,
                        R.string.keep_current_artist_message,
                        R.string.remove,
                        R.string.other_artists_removed,
                        R.string.no_other_artists_in_queue,
                        PlayQueue::keepOnlyCurrentArtist)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_current_artist,
                        R.string.remove_current_artist_message,
                        R.string.remove,
                        R.string.current_artist_removed,
                        R.string.no_current_artist_in_queue,
                        PlayQueue::removeCurrentArtist)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.keep_current_service,
                        R.string.keep_current_service_message,
                        R.string.remove,
                        R.string.other_services_removed,
                        R.string.no_other_services_in_queue,
                        PlayQueue::keepOnlyCurrentService)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_current_service,
                        R.string.remove_current_service_message,
                        R.string.remove,
                        R.string.current_service_removed,
                        R.string.no_current_service_in_queue,
                        PlayQueue::removeCurrentService)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.keep_current_duration,
                        R.string.keep_current_duration_message,
                        R.string.remove,
                        R.string.other_durations_removed,
                        R.string.no_other_durations_in_queue,
                        PlayQueue::keepOnlyCurrentDuration)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_current_duration,
                        R.string.remove_current_duration_message,
                        R.string.remove,
                        R.string.current_duration_removed,
                        R.string.no_current_duration_in_queue,
                        PlayQueue::removeCurrentDuration)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.keep_current_title,
                        R.string.keep_current_title_message,
                        R.string.remove,
                        R.string.other_titles_removed,
                        R.string.no_other_titles_in_queue,
                        PlayQueue::keepOnlyCurrentTitle)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_current_title,
                        R.string.remove_current_title_message,
                        R.string.remove,
                        R.string.current_title_removed,
                        R.string.no_current_title_in_queue,
                        PlayQueue::removeCurrentTitle)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.keep_current_type,
                        R.string.keep_current_type_message,
                        R.string.remove,
                        R.string.other_types_removed,
                        R.string.no_other_types_in_queue,
                        PlayQueue::keepOnlyCurrentType)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.remove_current_type,
                        R.string.remove_current_type_message,
                        R.string.remove,
                        R.string.current_type_removed,
                        R.string.no_current_type_in_queue,
                        PlayQueue::removeCurrentType)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.keep_one_per_artist,
                        R.string.keep_one_per_artist_message,
                        R.string.remove,
                        R.string.one_per_artist_removed,
                        R.string.already_one_per_artist,
                        PlayQueue::keepOneTrackPerArtist),
                new QueueDialogAction(
                        R.string.keep_one_per_service,
                        R.string.keep_one_per_service_message,
                        R.string.remove,
                        R.string.one_per_service_removed,
                        R.string.already_one_per_service,
                        PlayQueue::keepOneTrackPerService),
                new QueueDialogAction(
                        R.string.keep_one_per_duration,
                        R.string.keep_one_per_duration_message,
                        R.string.remove,
                        R.string.one_per_duration_removed,
                        R.string.already_one_per_duration,
                        PlayQueue::keepOneTrackPerDuration),
                new QueueDialogAction(
                        R.string.keep_one_per_type,
                        R.string.keep_one_per_type_message,
                        R.string.remove,
                        R.string.one_per_type_removed,
                        R.string.already_one_per_type,
                        PlayQueue::keepOneTrackPerType),
                new QueueDialogAction(
                        R.string.clear_queue_keep_current,
                        R.string.clear_queue_keep_current_message,
                        R.string.clear,
                        PlayQueue::removeAllExceptCurrent)
                        .requireQueue(hasMultipleTracks, false)
                        .afterMutation(Player::markSnapshotCleared)
        ));
    }

    private static List<QueueDialogAction> buildReorderUpcomingDialogActions() {
        final Predicate<PlayQueue> hasMultipleTracks = queue -> queue.size() > 1;
        return Collections.unmodifiableList(Arrays.asList(
                new QueueDialogAction(R.string.shuffle_upcoming,
                        R.string.shuffle_upcoming_message, R.string.shuffle,
                        R.string.upcoming_shuffled, R.string.no_upcoming_to_shuffle,
                        PlayQueue::shuffleUpcoming),
                new QueueDialogAction(R.string.spread_upcoming_artists,
                        R.string.spread_upcoming_artists_message, R.string.move,
                        R.string.upcoming_artists_spread,
                        R.string.upcoming_artists_already_spread,
                        PlayQueue::spreadUpcomingArtists),
                new QueueDialogAction(R.string.spread_upcoming_services,
                        R.string.spread_upcoming_services_message, R.string.move,
                        R.string.upcoming_services_spread,
                        R.string.upcoming_services_already_spread,
                        PlayQueue::spreadUpcomingServices),
                new QueueDialogAction(R.string.spread_upcoming_durations,
                        R.string.spread_upcoming_durations_message, R.string.move,
                        R.string.upcoming_durations_spread,
                        R.string.upcoming_durations_already_spread,
                        PlayQueue::spreadUpcomingDurations),
                new QueueDialogAction(
                        R.string.spread_upcoming_titles,
                        R.string.spread_upcoming_titles_message,
                        R.string.move,
                        R.string.upcoming_titles_spread,
                        R.string.upcoming_titles_already_spread,
                        PlayQueue::spreadUpcomingTitles),
                new QueueDialogAction(
                        R.string.spread_upcoming_types,
                        R.string.spread_upcoming_types_message,
                        R.string.move,
                        R.string.upcoming_types_spread,
                        R.string.upcoming_types_already_spread,
                        PlayQueue::spreadUpcomingTypes),
                new QueueDialogAction(
                        R.string.group_upcoming_artists,
                        R.string.group_upcoming_artists_message,
                        R.string.move,
                        R.string.upcoming_artists_grouped,
                        R.string.upcoming_artists_already_grouped,
                        PlayQueue::groupUpcomingArtists),
                new QueueDialogAction(
                        R.string.group_upcoming_services,
                        R.string.group_upcoming_services_message,
                        R.string.move,
                        R.string.upcoming_services_grouped,
                        R.string.upcoming_services_already_grouped,
                        PlayQueue::groupUpcomingServices),
                new QueueDialogAction(
                        R.string.group_upcoming_durations,
                        R.string.group_upcoming_durations_message,
                        R.string.move,
                        R.string.upcoming_durations_grouped,
                        R.string.upcoming_durations_already_grouped,
                        PlayQueue::groupUpcomingDurations),
                new QueueDialogAction(
                        R.string.group_upcoming_titles,
                        R.string.group_upcoming_titles_message,
                        R.string.move,
                        R.string.upcoming_titles_grouped,
                        R.string.upcoming_titles_already_grouped,
                        PlayQueue::groupUpcomingTitles),
                new QueueDialogAction(
                        R.string.group_upcoming_types,
                        R.string.group_upcoming_types_message,
                        R.string.move,
                        R.string.upcoming_types_grouped,
                        R.string.upcoming_types_already_grouped,
                        PlayQueue::groupUpcomingTypes),
                new QueueDialogAction(R.string.current_artist_next,
                        R.string.current_artist_next_message, R.string.move,
                        R.string.current_artist_moved_next, R.string.no_current_artist_next,
                        PlayQueue::moveCurrentArtistNext).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.current_artist_last,
                        R.string.current_artist_last_message, R.string.move,
                        R.string.current_artist_moved_last, R.string.no_current_artist_last,
                        PlayQueue::moveCurrentArtistLast).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.current_service_next,
                        R.string.current_service_next_message, R.string.move,
                        R.string.current_service_moved_next, R.string.no_current_service_next,
                        PlayQueue::moveCurrentServiceNext).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.current_service_last,
                        R.string.current_service_last_message, R.string.move,
                        R.string.current_service_moved_last, R.string.no_current_service_last,
                        PlayQueue::moveCurrentServiceLast).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.current_duration_next,
                        R.string.current_duration_next_message,
                        R.string.move,
                        R.string.current_duration_moved_next,
                        R.string.no_current_duration_next,
                        PlayQueue::moveCurrentDurationNext)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.current_duration_last, R.string.current_duration_last_message,
                        R.string.move, R.string.current_duration_moved_last,
                        R.string.no_current_duration_last, PlayQueue::moveCurrentDurationLast)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.current_title_next, R.string.current_title_next_message,
                        R.string.move, R.string.current_title_moved_next,
                        R.string.no_current_title_next, PlayQueue::moveCurrentTitleNext)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.current_title_last, R.string.current_title_last_message,
                        R.string.move, R.string.current_title_moved_last,
                        R.string.no_current_title_last, PlayQueue::moveCurrentTitleLast)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.current_type_next, R.string.current_type_next_message,
                        R.string.move, R.string.current_type_moved_next,
                        R.string.no_current_type_next, PlayQueue::moveCurrentTypeNext)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.current_type_last, R.string.current_type_last_message,
                        R.string.move, R.string.current_type_moved_last,
                        R.string.no_current_type_last, PlayQueue::moveCurrentTypeLast)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.local_tracks_next, R.string.local_tracks_next_message,
                        R.string.move, R.string.local_tracks_moved_next,
                        R.string.no_local_tracks_next, PlayQueue::moveLocalTracksNext)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.streamed_tracks_next, R.string.streamed_tracks_next_message,
                        R.string.move, R.string.streamed_tracks_moved_next,
                        R.string.no_streamed_tracks_next, PlayQueue::moveStreamedTracksNext)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.local_tracks_last, R.string.local_tracks_last_message,
                        R.string.move, R.string.local_tracks_moved_last,
                        R.string.no_local_tracks_last, PlayQueue::moveLocalTracksLast)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.streamed_tracks_last, R.string.streamed_tracks_last_message,
                        R.string.move, R.string.streamed_tracks_moved_last,
                        R.string.no_streamed_tracks_last, PlayQueue::moveStreamedTracksLast)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.chosen_tracks_next, R.string.chosen_tracks_next_message,
                        R.string.move, R.string.chosen_tracks_moved_next,
                        R.string.no_chosen_tracks_next, PlayQueue::moveChosenTracksNext)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.chosen_tracks_last, R.string.chosen_tracks_last_message,
                        R.string.move, R.string.chosen_tracks_moved_last,
                        R.string.no_chosen_tracks_last, PlayQueue::moveChosenTracksLast)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.auto_queued_tracks_next,
                        R.string.auto_queued_tracks_next_message, R.string.move,
                        R.string.auto_queued_tracks_moved_next,
                        R.string.no_auto_queued_tracks_next, PlayQueue::moveAutoQueuedTracksNext)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.auto_queued_tracks_last,
                        R.string.auto_queued_tracks_last_message, R.string.move,
                        R.string.auto_queued_tracks_moved_last,
                        R.string.no_auto_queued_tracks_last, PlayQueue::moveAutoQueuedTracksLast)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.short_tracks_next,
                        R.string.short_tracks_next_message, R.string.move,
                        R.string.short_tracks_moved_next, R.string.no_short_tracks_next,
                        PlayQueue::moveShortTracksNext).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.short_tracks_last,
                        R.string.short_tracks_last_message, R.string.move,
                        R.string.short_tracks_moved_last, R.string.no_short_tracks_last,
                        PlayQueue::moveShortTracksLast).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.long_tracks_next, R.string.long_tracks_next_message,
                        R.string.move, R.string.long_tracks_moved_next,
                        R.string.no_long_tracks_next, PlayQueue::moveLongTracksNext)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.medium_tracks_next,
                        R.string.medium_tracks_next_message, R.string.move,
                        R.string.medium_tracks_moved_next, R.string.no_medium_tracks_next,
                        PlayQueue::moveMediumTracksNext).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.medium_tracks_last,
                        R.string.medium_tracks_last_message, R.string.move,
                        R.string.medium_tracks_moved_last, R.string.no_medium_tracks_last,
                        PlayQueue::moveMediumTracksLast).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(
                        R.string.long_tracks_last, R.string.long_tracks_last_message,
                        R.string.move, R.string.long_tracks_moved_last,
                        R.string.no_long_tracks_last, PlayQueue::moveLongTracksLast)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.live_tracks_next,
                        R.string.live_tracks_next_message, R.string.move,
                        R.string.live_tracks_moved_next, R.string.no_live_tracks_next,
                        PlayQueue::moveLiveTracksNext).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.live_tracks_last,
                        R.string.live_tracks_last_message, R.string.move,
                        R.string.live_tracks_moved_last, R.string.no_live_tracks_last,
                        PlayQueue::moveLiveTracksLast).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.failed_tracks_next,
                        R.string.failed_tracks_next_message, R.string.move,
                        R.string.failed_tracks_moved_next, R.string.no_failed_tracks_next,
                        PlayQueue::moveFailedTracksNext).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.failed_tracks_last,
                        R.string.failed_tracks_last_message, R.string.move,
                        R.string.failed_tracks_moved_last, R.string.no_failed_tracks_last,
                        PlayQueue::moveFailedTracksLast).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.other_artists_next,
                        R.string.other_artists_next_message, R.string.move,
                        R.string.other_artists_moved_next, R.string.no_other_artists_next,
                        PlayQueue::moveOtherArtistsNext).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.other_artists_last,
                        R.string.other_artists_last_message, R.string.move,
                        R.string.other_artists_moved_last, R.string.no_other_artists_last,
                        PlayQueue::moveOtherArtistsLast).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.other_services_next,
                        R.string.other_services_next_message, R.string.move,
                        R.string.other_services_moved_next, R.string.no_other_services_next,
                        PlayQueue::moveOtherServicesNext).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.other_services_last,
                        R.string.other_services_last_message, R.string.move,
                        R.string.other_services_moved_last, R.string.no_other_services_last,
                        PlayQueue::moveOtherServicesLast).requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.longer_than_current_next,
                        R.string.longer_than_current_next_message, R.string.move,
                        R.string.longer_than_current_moved_next,
                        R.string.no_longer_than_current_next,
                        PlayQueue::moveLongerThanCurrentNext)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.longer_than_current_last,
                        R.string.longer_than_current_last_message, R.string.move,
                        R.string.longer_than_current_moved_last,
                        R.string.no_longer_than_current_last,
                        PlayQueue::moveLongerThanCurrentLast)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.shorter_than_current_next,
                        R.string.shorter_than_current_next_message, R.string.move,
                        R.string.shorter_than_current_moved_next,
                        R.string.no_shorter_than_current_next,
                        PlayQueue::moveShorterThanCurrentNext)
                        .requireQueue(hasMultipleTracks, true),
                new QueueDialogAction(R.string.shorter_than_current_last,
                        R.string.shorter_than_current_last_message, R.string.move,
                        R.string.shorter_than_current_moved_last,
                        R.string.no_shorter_than_current_last,
                        PlayQueue::moveShorterThanCurrentLast)
                        .requireQueue(hasMultipleTracks, true)
        ));
    }

    private void openQueueActionDialog(final QueueDialogAction action) {
        final PlayQueue queue = player == null ? null : player.getPlayQueue();
        if (queue == null || (action.precondition != null && !action.precondition.test(queue))) {
            if (action.toastOnPreconditionFailure && action.emptyToastRes != 0) {
                Toast.makeText(this, action.emptyToastRes, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (action.requireComplete && !queue.isComplete()) {
            Toast.makeText(this, R.string.queue_still_loading, Toast.LENGTH_SHORT).show();
            return;
        }
        // FlipPipe: focus Cancel, so Center cannot modify the queue by accident.
        KeyHelper.focusDialogButton(new AlertDialog.Builder(this)
                .setTitle(action.titleRes)
                .setMessage(action.messageRes)
                .setPositiveButton(action.positiveButtonRes, (dialog, i) -> {
                    final PlayQueue currentQueue = player == null ? null : player.getPlayQueue();
                    if (currentQueue == null) {
                        return;
                    }
                    final int count = action.mutation.applyAsInt(currentQueue);
                    if (action.afterMutation != null) {
                        action.afterMutation.accept(player);
                    }
                    if (action.successToastRes != 0) {
                        showQueueActionResultToast(
                                count, action.successToastRes, action.emptyToastRes);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show(), DialogInterface.BUTTON_NEGATIVE);
    }

    private void showQueueActionResultToast(final int count,
                                            @StringRes final int successToastRes,
                                            @StringRes final int emptyToastRes) {
        Toast.makeText(this, count > 0
                        ? getString(successToastRes, count)
                        : getString(emptyToastRes),
                Toast.LENGTH_SHORT).show();
    }

    private void reverseUpcoming() {
        if (player == null || player.getPlayQueue() == null) {
            return;
        }
        if (!player.getPlayQueue().isComplete()) {
            // Reversing a queue still fetching its playlist would only reverse
            // the loaded part; the rest would append in the original order.
            Toast.makeText(this, R.string.queue_still_loading,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        // No confirmation: reversing again restores the order.
        final int reversed = player.getPlayQueue().reverseUpcoming();
        showQueueActionResultToast(reversed, R.string.upcoming_reversed,
                R.string.no_upcoming_to_reverse);
    }

    private static final class QueueDialogAction {
        @StringRes
        private final int titleRes;
        @StringRes
        private final int messageRes;
        @StringRes
        private final int positiveButtonRes;
        private final int successToastRes;
        private final int emptyToastRes;
        private final ToIntFunction<PlayQueue> mutation;
        private final boolean requireComplete;
        @Nullable
        private final Predicate<PlayQueue> precondition;
        private final boolean toastOnPreconditionFailure;
        @Nullable
        private final Consumer<Player> afterMutation;

        private QueueDialogAction(
                @StringRes final int titleRes,
                @StringRes final int messageRes,
                @StringRes final int positiveButtonRes,
                final Consumer<PlayQueue> mutation) {
            this.titleRes = titleRes;
            this.messageRes = messageRes;
            this.positiveButtonRes = positiveButtonRes;
            this.successToastRes = 0;
            this.emptyToastRes = 0;
            this.mutation = queue -> {
                mutation.accept(queue);
                return 0;
            };
            this.requireComplete = true;
            this.precondition = null;
            this.toastOnPreconditionFailure = false;
            this.afterMutation = null;
        }

        private QueueDialogAction(
                @StringRes final int titleRes,
                @StringRes final int messageRes,
                @StringRes final int positiveButtonRes,
                @StringRes final int successToastRes,
                @StringRes final int emptyToastRes,
                final ToIntFunction<PlayQueue> mutation) {
            this.titleRes = titleRes;
            this.messageRes = messageRes;
            this.positiveButtonRes = positiveButtonRes;
            this.successToastRes = successToastRes;
            this.emptyToastRes = emptyToastRes;
            this.mutation = mutation;
            this.requireComplete = true;
            this.precondition = null;
            this.toastOnPreconditionFailure = false;
            this.afterMutation = null;
        }

        private QueueDialogAction(
                final QueueDialogAction base,
                final boolean requireComplete,
                @Nullable final Predicate<PlayQueue> precondition,
                final boolean toastOnPreconditionFailure,
                @Nullable final Consumer<Player> afterMutation) {
            this.titleRes = base.titleRes;
            this.messageRes = base.messageRes;
            this.positiveButtonRes = base.positiveButtonRes;
            this.successToastRes = base.successToastRes;
            this.emptyToastRes = base.emptyToastRes;
            this.mutation = base.mutation;
            this.requireComplete = requireComplete;
            this.precondition = precondition;
            this.toastOnPreconditionFailure = toastOnPreconditionFailure;
            this.afterMutation = afterMutation;
        }

        private QueueDialogAction requireQueue(final Predicate<PlayQueue> queuePrecondition,
                                               final boolean showEmptyToast) {
            return new QueueDialogAction(
                    this, requireComplete, queuePrecondition, showEmptyToast, afterMutation);
        }

        private QueueDialogAction allowIncomplete() {
            return new QueueDialogAction(
                    this, false, precondition, toastOnPreconditionFailure, afterMutation);
        }

        private QueueDialogAction afterMutation(@NonNull final Consumer<Player> callback) {
            return new QueueDialogAction(
                    this, requireComplete, precondition, toastOnPreconditionFailure, callback);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isActivityResumed = true;
        updateSleepTimerIndicator();
        updateSleepTimerRefreshLoop();
    }

    @Override
    protected void onPause() {
        isActivityResumed = false;
        sleepTimerUiHandler.removeCallbacks(sleepTimerUiRunnable);
        super.onPause();
        dismissUndoSnackbar();
    }

    @Override
    protected void onDestroy() {
        sleepTimerUiHandler.removeCallbacks(sleepTimerUiRunnable);
        dismissUndoSnackbar();
        super.onDestroy();
        accessibilityStatusHelper.release();
        disposables.dispose();
        unbind();
    }

    private void dismissUndoSnackbar() {
        if (undoSnackbar != null) {
            undoSnackbar.dismiss();
            undoSnackbar = null;
        }
    }

    ////////////////////////////////////////////////////////////////////////////
    // Service Connection
    ////////////////////////////////////////////////////////////////////////////

    private void bind() {
        // Note: this code should not really exist, and PlayerHolder should be used instead, but
        // it will be rewritten when NewPlayer will replace the current player.
        final Intent bindIntent = new Intent(this, PlayerService.class);
        bindIntent.setAction(PlayerService.BIND_PLAYER_HOLDER_ACTION);
        final boolean success = bindService(bindIntent, serviceConnection, BIND_AUTO_CREATE);
        if (!success) {
            unbindService(serviceConnection);
        }
        serviceBound = success;
    }

    private void unbind() {
        sleepTimerUiHandler.removeCallbacks(sleepTimerUiRunnable);
        if (restoreCheckDisposable != null) {
            restoreCheckDisposable.dispose();
            restoreCheckDisposable = null;
        }
        if (playerService != null) {
            playerService.setRestoreListener(null);
            playerService = null;
        }
        if (serviceBound) {
            unbindService(serviceConnection);
            serviceBound = false;
            if (player != null) {
                player.removeActivityListener(this);
            }

            onQueueUpdate(null);
            if (itemTouchHelper != null) {
                itemTouchHelper.attachToRecyclerView(null);
            }

            itemTouchHelper = null;
            player = null;
        }
    }

    private ServiceConnection getServiceConnection() {
        return new ServiceConnection() {
            @Override
            public void onServiceDisconnected(final ComponentName name) {
                Log.d(TAG, "Player service is disconnected");
            }

            @Override
            public void onServiceConnected(final ComponentName name, final IBinder service) {
                Log.d(TAG, "Player service is connected");

                if (service instanceof PlayerService.LocalBinder) {
                    playerService = ((PlayerService.LocalBinder) service).getService();
                    player = playerService != null ? playerService.getPlayer() : null;
                }

                if (player == null || player.getPlayQueue() == null || player.exoPlayerIsNull()) {
                    tryRestorePlayQueueOrShowEmptyState();
                } else {
                    attachToActivePlayer(player);
                }
            }
        };
    }

    private void tryRestorePlayQueueOrShowEmptyState() {
        if (restoreCheckDisposable != null) {
            restoreCheckDisposable.dispose();
        }
        final PlayQueueSnapshotStore snapshotStore = PlayQueueSnapshotStore.getInstance(this);
        restoreCheckDisposable = snapshotStore.loadAsync()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(
                        snapshot -> {
                            if (playerService != null) {
                                playerService.setRestoreListener(this::onRestoredPlayerReady);
                                ContextCompat.startForegroundService(this,
                                        NavigationHelper.getRestorePlayQueueIntent(this));
                            } else {
                                unbind();
                                showEmptyState();
                            }
                        },
                        error -> {
                            Log.w(TAG, "Failed to inspect play queue snapshot", error);
                            unbind();
                            showEmptyState();
                        },
                        () -> {
                            unbind();
                            showEmptyState();
                        }
                );
    }

    private void onRestoredPlayerReady(@Nullable final Player restoredPlayer) {
        if (playerService != null) {
            playerService.setRestoreListener(null);
        }
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (restoredPlayer == null || restoredPlayer.getPlayQueue() == null
                || restoredPlayer.exoPlayerIsNull()) {
            unbind();
            showEmptyState();
            return;
        }
        player = restoredPlayer;
        attachToActivePlayer(restoredPlayer);
    }

    private void attachToActivePlayer(@NonNull final Player activePlayer) {
        hideEmptyState();
        onQueueUpdate(activePlayer.getPlayQueue());
        buildComponents();
        activePlayer.setActivityListener(PlayQueueActivity.this);
        updateSleepTimerIndicator();
        updateSleepTimerRefreshLoop();
        invalidateOptionsMenu();
    }

    private void showEmptyState() {
        if (filterBarController != null) {
            filterBarController.close();
        }
        queueControlBinding.playQueue.setVisibility(View.GONE);
        queueControlBinding.metadata.setVisibility(View.GONE);
        queueControlBinding.progressBar.setVisibility(View.GONE);
        queueControlBinding.playbackControls.setVisibility(View.GONE);
        queueControlBinding.seekDisplay.setVisibility(View.GONE);
        queueControlBinding.emptyStateView.setVisibility(View.VISIBLE);
        queueControlBinding.emptyStateAction.setOnClickListener(v -> {
            NavigationHelper.openMainActivity(this);
            finish();
        });
        queueControlBinding.emptyStateAction.requestFocus();
        invalidateOptionsMenu();
    }

    private void hideEmptyState() {
        queueControlBinding.emptyStateView.setVisibility(View.GONE);
        queueControlBinding.playQueue.setVisibility(View.VISIBLE);
        queueControlBinding.metadata.setVisibility(View.VISIBLE);
        queueControlBinding.progressBar.setVisibility(View.VISIBLE);
        queueControlBinding.playbackControls.setVisibility(View.VISIBLE);
    }

    ////////////////////////////////////////////////////////////////////////////
    // Component Building
    ////////////////////////////////////////////////////////////////////////////

    private void buildComponents() {
        buildQueue();
        buildMetadata();
        buildSeekBar();
        buildControls();
    }

    private void buildQueue() {
        queueControlBinding.playQueue.setLayoutManager(new LinearLayoutManager(this));
        queueControlBinding.playQueue.setClickable(true);
        queueControlBinding.playQueue.setLongClickable(true);
        queueControlBinding.playQueue.clearOnScrollListeners();
        queueControlBinding.playQueue.addOnScrollListener(getQueueScrollListener());

        itemTouchHelper = new ItemTouchHelper(getItemTouchCallback());
        itemTouchHelper.attachToRecyclerView(queueControlBinding.playQueue);
    }

    private void buildMetadata() {
        queueControlBinding.metadata.setOnClickListener(this);
        queueControlBinding.songName.setSelected(true);
        queueControlBinding.artistName.setSelected(true);
    }

    private void buildSeekBar() {
        queueControlBinding.seekBar.setOnSeekBarChangeListener(this);
        queueControlBinding.liveSync.setOnClickListener(this);
    }

    private void buildControls() {
        queueControlBinding.controlRepeat.setOnClickListener(this);
        queueControlBinding.controlBackward.setOnClickListener(this);
        queueControlBinding.controlFastRewind.setOnClickListener(this);
        queueControlBinding.controlPlayPause.setOnClickListener(this);
        queueControlBinding.controlFastForward.setOnClickListener(this);
        queueControlBinding.controlForward.setOnClickListener(this);
        queueControlBinding.controlShuffle.setOnClickListener(this);

        PlaybackControlAccessibilityHelper.updateRepeatButton(
                queueControlBinding.controlRepeat,
                com.google.android.exoplayer2.Player.REPEAT_MODE_OFF);
        PlaybackControlAccessibilityHelper.updateShuffleButton(
                queueControlBinding.controlShuffle, false);
    }

    ////////////////////////////////////////////////////////////////////////////
    // Component Helpers
    ////////////////////////////////////////////////////////////////////////////

    private OnScrollBelowItemsListener getQueueScrollListener() {
        return new OnScrollBelowItemsListener() {
            @Override
            public void onScrolledDown(final RecyclerView recyclerView) {
                if (player != null && player.getPlayQueue() != null
                        && !player.getPlayQueue().isComplete()) {
                    player.getPlayQueue().fetch();
                } else {
                    queueControlBinding.playQueue.clearOnScrollListeners();
                }
            }
        };
    }

    private ItemTouchHelper.SimpleCallback getItemTouchCallback() {
        return new PlayQueueItemTouchCallback() {
            @Override
            public boolean onMove(final RecyclerView recyclerView,
                                  final RecyclerView.ViewHolder source,
                                  final RecyclerView.ViewHolder target) {
                if (isFilterActive()) {
                    return false;
                }
                return super.onMove(recyclerView, source, target);
            }

            @Override
            public void onMove(final int sourceIndex, final int targetIndex) {
                if (player != null && !isFilterActive()) {
                    player.getPlayQueue().move(sourceIndex, targetIndex);
                }
            }

            @Override
            public void onSwiped(final int index) {
                if (player == null || index == -1) {
                    return;
                }
                final int queueIndex = playQueueAdapter != null
                        ? playQueueAdapter.getQueueIndexForAdapterPosition(index) : index;
                if (queueIndex != -1) {
                    player.getPlayQueue().remove(queueIndex);
                }
            }
        };
    }

    private PlayQueueItemBuilder.OnSelectedListener getOnSelectedListener() {
        return new PlayQueueItemBuilder.OnSelectedListener() {
            @Override
            public void selected(final PlayQueueItem item, final View view) {
                if (player != null) {
                    player.selectQueueItem(item);
                }
            }

            @Override
            public void held(final PlayQueueItem item, final View view) {
                if (player != null && player.getPlayQueue().indexOf(item) != -1) {
                    openPopupMenu(player.getPlayQueue(), item, view, false,
                            getSupportFragmentManager(), PlayQueueActivity.this,
                            queueControlBinding.playQueue,
                            queueControlBinding.controlPlayPause,
                            !isFilterActive());
                }
            }

            @Override
            public void removed(final PlayQueueItem item, final View view) {
                if (player == null || player.getPlayQueue() == null) {
                    return;
                }
                final PlayQueue queue = player.getPlayQueue();
                final int index = queue.indexOf(item);
                if (index == -1) {
                    return;
                }
                queue.remove(index);
                showUndoRemoveSnackbar(item, index);
            }

            @Override
            public void favoriteToggled(final PlayQueueItem item, final View view) {
                if (item.isLocal()) {
                    return;
                }
                disposables.add(toggleFavorite(PlayQueueActivity.this, new StreamEntity(item)));
            }

            @Override
            public void onStartDrag(final PlayQueueItemHolder viewHolder) {
                if (itemTouchHelper != null && !isFilterActive()) {
                    itemTouchHelper.startDrag(viewHolder);
                }
            }
        };
    }

    private void showUndoRemoveSnackbar(final PlayQueueItem item, final int removedIndex) {
        if (queueControlBinding == null) {
            return;
        }
        dismissUndoSnackbar();
        final Snackbar snackbar = Snackbar.make(
                queueControlBinding.getRoot(),
                R.string.one_item_deleted,
                UNDO_SNACKBAR_DURATION_MS);
        snackbar.setAction(R.string.undo, v -> {
            undoSnackbar = null;
            if (player == null || player.getPlayQueue() == null
                    || player.getPlayQueue().isDisposed()) {
                return;
            }
            final int insertedIndex = player.getPlayQueue().insert(removedIndex, item);
            if (queueControlBinding != null) {
                final int focusPos = playQueueAdapter != null
                        ? playQueueAdapter.getAdapterPositionForQueueIndex(insertedIndex)
                        : insertedIndex;
                if (focusPos >= 0) {
                    KeyHelper.focusItem(queueControlBinding.playQueue, focusPos);
                }
            }
        });
        snackbar.addCallback(new Snackbar.Callback() {
            @Override
            public void onDismissed(final Snackbar transientBottomBar, final int event) {
                if (undoSnackbar == transientBottomBar) {
                    undoSnackbar = null;
                    if (event != Snackbar.Callback.DISMISS_EVENT_ACTION
                            && player != null
                            && player.getPlayQueue() != null
                            && queueControlBinding != null) {
                        final int visibleCount = playQueueAdapter != null
                                ? playQueueAdapter.getDisplayedItemCount()
                                : player.getPlayQueue().size();
                        KeyHelper.focusClampedItem(queueControlBinding.playQueue,
                                removedIndex, visibleCount,
                                queueControlBinding.controlPlayPause);
                    }
                }
            }
        });
        undoSnackbar = snackbar;
        KeyHelper.focusSnackbarAction(snackbar);
        snackbar.show();
    }

    private void scrollToSelected() {
        if (player == null) {
            return;
        }

        final int currentPlayingIndex = player.getPlayQueue().getIndex();
        final int targetAdapterPosition = playQueueAdapter != null
                ? playQueueAdapter.getAdapterPositionForQueueIndex(currentPlayingIndex)
                : currentPlayingIndex;
        if (targetAdapterPosition < 0) {
            return;
        }
        final int currentVisibleIndex;
        if (queueControlBinding.playQueue.getLayoutManager() instanceof LinearLayoutManager) {
            final LinearLayoutManager layout =
                    (LinearLayoutManager) queueControlBinding.playQueue.getLayoutManager();
            currentVisibleIndex = layout.findFirstVisibleItemPosition();
        } else {
            currentVisibleIndex = 0;
        }

        final int distance = Math.abs(targetAdapterPosition - currentVisibleIndex);
        if (distance < SMOOTH_SCROLL_MAXIMUM_DISTANCE) {
            queueControlBinding.playQueue.smoothScrollToPosition(targetAdapterPosition);
        } else {
            queueControlBinding.playQueue.scrollToPosition(targetAdapterPosition);
        }
        // FlipPipe: the queue opened with D-pad focus nowhere, so the
        // first press landed wherever focus search went. Land on the
        // current track when nothing meaningful holds focus; a focused
        // control or queue item keeps focus on track changes.
        KeyHelper.focusItemIfUnfocused(this, queueControlBinding.playQueue,
                targetAdapterPosition);
    }

    // FlipPipe: browsing a long queue by D-pad leaves focus far from the track playing;
    // getting back meant scrolling the whole list again. The menu item jumps straight
    // there and puts focus on the playing track, unlike scrollToSelected (no focus steal).
    private void jumpToPlaying() {
        if (player == null || player.getPlayQueue() == null) {
            return;
        }
        final int currentPlayingIndex = player.getPlayQueue().getIndex();
        if (currentPlayingIndex < 0
                || currentPlayingIndex >= player.getPlayQueue().size()) {
            return;
        }
        int targetPos = playQueueAdapter != null
                ? playQueueAdapter.getAdapterPositionForQueueIndex(currentPlayingIndex)
                : currentPlayingIndex;
        if (targetPos < 0 && filterBarController != null) {
            filterBarController.close();
            targetPos = currentPlayingIndex;
        }
        queueControlBinding.playQueue.scrollToPosition(targetPos);
        KeyHelper.focusItem(queueControlBinding.playQueue, targetPos);
    }

    private void updateQueueTime(final int currentProgress) {
        if (player == null || player.getPlayQueue() == null) {
            queueControlBinding.queueTotalDuration.setVisibility(View.GONE);
            return;
        }

        final PlayQueue playQueue = player.getPlayQueue();
        final List<PlayQueueItem> streams = playQueue.getStreams();
        final int currentIndex = playQueue.getIndex();

        if (streams.isEmpty() || currentIndex < 0 || currentIndex >= streams.size()) {
            queueControlBinding.queueTotalDuration.setVisibility(View.GONE);
            return;
        }

        final long before = streams.subList(0, currentIndex).stream()
                .mapToLong(PlayQueueItem::getDuration)
                .sum();

        final long total = streams.stream()
                .mapToLong(PlayQueueItem::getDuration)
                .sum();

        final long queueProgress = before + currentProgress / 1000L;
        final String totalDuration = Localization.getDurationString(total);

        // Calculate the max width for the queue time to prevent resetting the artist marquee's
        // scrolling position when the artist name is longer than the space available.
        // Without a fixed width the scrolling position is reset every second when updating
        // the text and thus the width of queueTotalDuration.

        // Use the widest digit for the progress part while preserving its duration format.
        final StringBuilder widestProgressDuration = new StringBuilder(totalDuration.length());
        for (int i = 0; i < totalDuration.length(); i++) {
            final char character = totalDuration.charAt(i);
            widestProgressDuration.append(Character.isDigit(character) ? '8' : character);
        }

        final TextView queueDuration = queueControlBinding.queueTotalDuration;
        final float progressWidth = queueDuration.getPaint()
                .measureText(widestProgressDuration.toString());
        final float totalWidth = queueDuration.getPaint().measureText(totalDuration);
        final float separatorWidth = queueDuration.getPaint().measureText(" / ");

        final int durationWidth = Math.round(progressWidth + separatorWidth + totalWidth);

        if (queueDurationWidth != durationWidth) {
            queueDuration.setWidth(durationWidth);
            queueDurationWidth = durationWidth;
        }

        queueDuration.setText(
                Localization.getDurationString(queueProgress) + " / " + totalDuration
        );
        queueDuration.setVisibility(View.VISIBLE);
    }

    private void updateSleepTimerIndicator() {
        if (player == null) {
            queueControlBinding.sleepTimerIndicator.setVisibility(View.GONE);
            return;
        }
        if (player.isSleepTimerEndOfTrack()) {
            queueControlBinding.sleepTimerIndicator.setText(
                    R.string.sleep_timer_end_of_track_short);
            queueControlBinding.sleepTimerIndicator.setVisibility(View.VISIBLE);
            return;
        }
        final long remainingMs = player.getSleepTimerRemainingMs();
        if (remainingMs > 0L) {
            final long remainingSeconds = (remainingMs + 999L) / 1000L;
            queueControlBinding.sleepTimerIndicator.setText(getString(
                    R.string.sleep_timer_countdown,
                    Localization.getDurationString(remainingSeconds)));
            queueControlBinding.sleepTimerIndicator.setVisibility(View.VISIBLE);
        } else {
            queueControlBinding.sleepTimerIndicator.setVisibility(View.GONE);
        }
    }

    private void updateSleepTimerRefreshLoop() {
        sleepTimerUiHandler.removeCallbacks(sleepTimerUiRunnable);
        if (isActivityResumed && player != null && player.getSleepTimerRemainingMs() > 0L) {
            sleepTimerUiHandler.postDelayed(sleepTimerUiRunnable,
                    SLEEP_TIMER_REFRESH_INTERVAL_MS);
        }
    }

    ////////////////////////////////////////////////////////////////////////////
    // FlipPipe keypad transport (same map as the player sheet: 5 play/pause,
    // 4/6 seek, 1/3 previous/next; 7 repeat, 9 shuffle). This screen had no
    // key handling at all, so the now-playing controls were D-pad-focus only.
    ////////////////////////////////////////////////////////////////////////////

    @Override
    public boolean onKeyDown(final int keyCode, final KeyEvent event) {
        // FlipPipe: do not intercept keypad typing (0-9, Space) as
        // playback transport while an EditText has focus or an input
        // method is accepting text (same guard as KeyHelper.dispatchTransportKey).
        final boolean callKey = keyCode == KeyEvent.KEYCODE_CALL
                || keyCode == KeyEvent.KEYCODE_ENDCALL;
        if (!callKey) {
            final View focused = getCurrentFocus();
            if (focused instanceof EditText) {
                return super.onKeyDown(keyCode, event);
            }
            final InputMethodManager imm = (InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && imm.isAcceptingText()) {
                return super.onKeyDown(keyCode, event);
            }
        }
        // FlipPipe: swallow auto-repeats of held toggle/one-shot keys
        // (5/1/3/7/9/0); seek (4/6) and speed-step (2/8) keep repeating.
        if (KeyHelper.isRepeatToIgnore(keyCode, event)) {
            return true;
        }
        if (player != null) {
            if (KeyHelper.handleTransportKey(player, keyCode)) {
                if (keyCode == KeyEvent.KEYCODE_0) {
                    updateSleepTimerIndicator();
                    updateSleepTimerRefreshLoop();
                }
                return true;
            }
            // FlipPipe: left soft key toggles Favorites for the currently
            // playing track when focus is outside a queue row (focused
            // rows claim KEYCODE_SOFT_LEFT first in PlayQueueItemBuilder).
            if (keyCode == KeyEvent.KEYCODE_SOFT_LEFT) {
                final PlayQueue playQueue = player.getPlayQueue();
                final PlayQueueItem currentItem = playQueue != null
                        ? playQueue.getItem() : null;
                if (currentItem != null && !currentItem.isLocal()) {
                    disposables.add(toggleFavorite(this, new StreamEntity(currentItem)));
                    return true;
                }
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    ////////////////////////////////////////////////////////////////////////////
    // Component On-Click Listener
    ////////////////////////////////////////////////////////////////////////////

    @Override
    public void onClick(final View view) {
        if (player == null) {
            return;
        }

        if (view.getId() == queueControlBinding.controlRepeat.getId()) {
            accessibilityStatusHelper.markUserInitiated(A11Y_KEY_REPEAT);
            player.cycleNextRepeatMode();
        } else if (view.getId() == queueControlBinding.controlBackward.getId()) {
            player.playPrevious();
        } else if (view.getId() == queueControlBinding.controlFastRewind.getId()) {
            player.fastRewind();
        } else if (view.getId() == queueControlBinding.controlPlayPause.getId()) {
            player.playPause();
        } else if (view.getId() == queueControlBinding.controlFastForward.getId()) {
            player.fastForward();
        } else if (view.getId() == queueControlBinding.controlForward.getId()) {
            player.playNext();
        } else if (view.getId() == queueControlBinding.controlShuffle.getId()) {
            accessibilityStatusHelper.markUserInitiated(A11Y_KEY_SHUFFLE);
            player.toggleShuffleModeEnabled();
        } else if (view.getId() == queueControlBinding.metadata.getId()) {
            scrollToSelected();
        } else if (view.getId() == queueControlBinding.liveSync.getId()) {
            player.seekToDefault();
        }
    }

    ////////////////////////////////////////////////////////////////////////////
    // Playback Parameters
    ////////////////////////////////////////////////////////////////////////////

    private void openPlaybackParameterDialog() {
        if (player == null) {
            return;
        }
        PlaybackParameterDialog.newInstance(player.getPlaybackSpeed(), player.getPlaybackPitch(),
                player.getPlaybackSkipSilence(), this).show(getSupportFragmentManager(), TAG);
    }

    @Override
    public void onPlaybackParameterChanged(final float playbackTempo, final float playbackPitch,
                                           final boolean playbackSkipSilence) {
        if (player != null) {
            player.setPlaybackParameters(playbackTempo, playbackPitch, playbackSkipSilence);
            onPlaybackParameterChanged(player.getPlaybackParameters());
        }
    }

    ////////////////////////////////////////////////////////////////////////////
    // Seekbar Listener
    ////////////////////////////////////////////////////////////////////////////

    @Override
    public void onProgressChanged(final SeekBar seekBar, final int progress,
                                  final boolean fromUser) {
        if (fromUser) {
            final String seekTime = Localization.getDurationString(progress / 1000);
            queueControlBinding.currentTime.setText(seekTime);
            accessibilityStatusHelper.updateLiveTextDebounced(
                    A11Y_KEY_SEEK,
                    queueControlBinding.seekDisplay,
                    seekTime,
                    AccessibilityStatusHelper.DEFAULT_SEEK_DEBOUNCE_MS);
        }
    }

    @Override
    public void onStartTrackingTouch(final SeekBar seekBar) {
        seeking = true;
        queueControlBinding.seekDisplay.setVisibility(View.VISIBLE);
    }

    @Override
    public void onStopTrackingTouch(final SeekBar seekBar) {
        if (player != null) {
            player.seekTo(seekBar.getProgress());
        }
        final String finalSeekTime = Localization.getDurationString(seekBar.getProgress() / 1000);
        accessibilityStatusHelper.announceLiveTextNow(
                A11Y_KEY_SEEK, queueControlBinding.seekDisplay, finalSeekTime);
        queueControlBinding.seekDisplay.setVisibility(View.GONE);
        seeking = false;
    }

    ////////////////////////////////////////////////////////////////////////////
    // Binding Service Listener
    ////////////////////////////////////////////////////////////////////////////

    @Override
    public void onQueueUpdate(@Nullable final PlayQueue queue) {
        if (playQueueAdapter != null) {
            playQueueAdapter.dispose();
            playQueueAdapter = null;
        }
        if (queue == null) {
            queueControlBinding.playQueue.setAdapter(null);
            updateEmptyFilterState();
        } else {
            final PlayQueueAdapter adapter = new PlayQueueAdapter(this, queue);
            adapter.setSelectedListener(getOnSelectedListener());
            adapter.setOnFilteredCountChangedListener(this::updateEmptyFilterState);
            if (filterBarController != null && filterBarController.isFilterActive()) {
                adapter.setFilterQuery(filterBarController.getCurrentQuery());
            }
            playQueueAdapter = adapter;
            queueControlBinding.playQueue.setAdapter(adapter);
            updateEmptyFilterState();
        }
    }

    @Override
    public void onPlaybackUpdate(final int state, final int repeatMode, final boolean shuffled,
                                 final PlaybackParameters parameters) {
        onStateChanged(state);
        onPlayModeChanged(repeatMode, shuffled);
        onPlaybackParameterChanged(parameters);
        onMaybeMuteChanged();
        updateSleepTimerIndicator();
        updateSleepTimerRefreshLoop();
    }

    @Override
    public void onProgressUpdate(final int currentProgress, final int duration,
                                 final int bufferPercent) {
        // Set buffer progress
        queueControlBinding.seekBar.setSecondaryProgress((int) (queueControlBinding.seekBar.getMax()
                * ((float) bufferPercent / 100)));

        // Set Duration
        queueControlBinding.seekBar.setMax(duration);
        // FlipPipe: D-pad left/right on the focused seekbar steps by the
        // configured seek duration, like the player seekbar, instead of
        // the (max - min) / 20 default setMax would otherwise apply.
        if (player != null) {
            queueControlBinding.seekBar.setKeyProgressIncrement(
                    PlayerHelper.retrieveSeekDurationFromPreferences(player));
        }
        queueControlBinding.endTime.setText(Localization.getDurationString(duration / 1000));

        // Set current time if not seeking
        if (!seeking) {
            queueControlBinding.seekBar.setProgress(currentProgress);
            queueControlBinding.currentTime.setText(Localization
                    .getDurationString(currentProgress / 1000));
        }

        if (player != null) {
            queueControlBinding.liveSync.setClickable(!player.isLiveEdge());
        }

        // this will make sure progressCurrentTime has the same width as progressEndTime
        final ViewGroup.LayoutParams currentTimeParams =
                queueControlBinding.currentTime.getLayoutParams();
        currentTimeParams.width = queueControlBinding.endTime.getWidth();
        queueControlBinding.currentTime.setLayoutParams(currentTimeParams);
        updateQueueTime(currentProgress);
        updateSleepTimerIndicator();
    }

    @Override
    public void onMetadataUpdate(final StreamInfo info, final PlayQueue queue) {
        if (info != null) {
            queueControlBinding.songName.setText(info.getName());
            queueControlBinding.artistName.setText(info.getUploaderName());

            queueControlBinding.endTime.setVisibility(View.GONE);
            queueControlBinding.liveSync.setVisibility(View.GONE);
            switch (info.getStreamType()) {
                case LIVE_STREAM:
                case AUDIO_LIVE_STREAM:
                    queueControlBinding.liveSync.setVisibility(View.VISIBLE);
                    break;
                default:
                    queueControlBinding.endTime.setVisibility(View.VISIBLE);
                    break;
            }

            scrollToSelected();
        }
    }

    @Override
    public void onMetadataUpdate(@NonNull final MediaItemTag tag, final PlayQueue queue) {
        queueControlBinding.songName.setText(tag.getTitle());
        queueControlBinding.artistName.setText(tag.getUploaderName());
        queueControlBinding.liveSync.setVisibility(View.GONE);
        queueControlBinding.endTime.setVisibility(View.VISIBLE);
        scrollToSelected();
    }

    @Override
    public boolean onSponsorBlockSegmentSkipped(@NonNull final SponsorBlockSegment segment) {
        if (!SponsorBlockSettings.isShowSkipToastEnabled(this)) {
            return true;
        }
        if (player == null || isFinishing() || isDestroyed()) {
            return false;
        }
        final String categoryLabel = getString(segment.getCategory().getLabelResId());
        final String message = getString(R.string.sponsorblock_skipped_segment, categoryLabel);
        final Snackbar snackbar = Snackbar.make(
                queueControlBinding.getRoot(), message, SPONSORBLOCK_UNDO_DURATION_MS)
                .setAction(R.string.undo, view -> {
                    if (player != null) {
                        player.undoLastSkip();
                    }
                });
        KeyHelper.focusSnackbarAction(snackbar);
        snackbar.show();
        return true;
    }

    @Override
    public void onServiceStopped() {
        unbind();
        finish();
    }

    ////////////////////////////////////////////////////////////////////////////
    // Binding Service Helper
    ////////////////////////////////////////////////////////////////////////////

    private void onStateChanged(final int state) {
        PlaybackControlAccessibilityHelper.updatePlayPauseButtonForPlayerState(
                queueControlBinding.controlPlayPause, state);

        switch (state) {
            case Player.STATE_PAUSED:
            case Player.STATE_PLAYING:
            case Player.STATE_COMPLETED:
                accessibilityStatusHelper.cancelBufferingAnnouncement(
                        A11Y_KEY_BUFFERING, queueControlBinding.controlProgressBar);
                queueControlBinding.controlPlayPause.setClickable(true);
                queueControlBinding.controlPlayPause.setVisibility(View.VISIBLE);
                queueControlBinding.controlProgressBar.setVisibility(View.GONE);
                break;
            default:
                queueControlBinding.controlPlayPause.setClickable(false);
                queueControlBinding.controlPlayPause.setVisibility(View.INVISIBLE);
                accessibilityStatusHelper.scheduleBufferingAnnouncement(
                        A11Y_KEY_BUFFERING,
                        queueControlBinding.controlProgressBar,
                        getString(R.string.notification_action_buffering),
                        AccessibilityStatusHelper.DEFAULT_BUFFERING_DEBOUNCE_MS);
                queueControlBinding.controlProgressBar.setVisibility(View.VISIBLE);
                break;
        }
    }

    private void onPlayModeChanged(final int repeatMode, final boolean shuffled) {
        PlaybackControlAccessibilityHelper.updateRepeatButton(
                queueControlBinding.controlRepeat, repeatMode);
        final int repeatStateResId;
        switch (repeatMode) {
            case com.google.android.exoplayer2.Player.REPEAT_MODE_ONE:
                repeatStateResId = R.string.repeat_mode_one;
                break;
            case com.google.android.exoplayer2.Player.REPEAT_MODE_ALL:
                repeatStateResId = R.string.repeat_mode_all;
                break;
            case com.google.android.exoplayer2.Player.REPEAT_MODE_OFF:
            default:
                repeatStateResId = R.string.repeat_mode_off;
                break;
        }
        accessibilityStatusHelper.updateModeState(
                A11Y_KEY_REPEAT,
                queueControlBinding.controlRepeat,
                getString(repeatStateResId));

        PlaybackControlAccessibilityHelper.updateShuffleButton(
                queueControlBinding.controlShuffle, shuffled);
        accessibilityStatusHelper.updateModeState(
                A11Y_KEY_SHUFFLE,
                queueControlBinding.controlShuffle,
                getString(shuffled ? R.string.shuffle_mode_on : R.string.shuffle_mode_off));
    }

    private void onPlaybackParameterChanged(@Nullable final PlaybackParameters parameters) {
        if (parameters != null && menu != null && player != null) {
            final MenuItem item = menu.findItem(R.id.action_playback_speed);
            item.setTitle(formatSpeed(parameters.speed));
        }
    }

    private void onMaybeMuteChanged() {
        if (menu != null && player != null) {
            final MenuItem item = menu.findItem(R.id.action_mute);

            //Change the mute-button item in ActionBar
            //1) Text change:
            item.setTitle(player.isMuted() ? R.string.unmute : R.string.mute);

            //2) Icon change accordingly to current App Theme
            // using rootView.getContext() because getApplicationContext() didn't work
            item.setIcon(player.isMuted() ? R.drawable.ic_volume_off : R.drawable.ic_volume_up);
        }
    }

    @Override
    public void onAudioTrackUpdate() {
        buildAudioTrackMenu();
    }

    private void buildAudioTrackMenu() {
        if (menu == null) {
            return;
        }

        final MenuItem audioTrackSelector = menu.findItem(R.id.action_audio_track);
        final List<AudioStream> availableStreams =
                Optional.ofNullable(player)
                        .map(Player::getCurrentMetadata)
                        .flatMap(MediaItemTag::getMaybeAudioTrack)
                        .map(MediaItemTag.AudioTrack::getAudioStreams)
                        .orElse(null);
        final Optional<AudioStream> selectedAudioStream = Optional.ofNullable(player)
                .flatMap(Player::getSelectedAudioStream);

        if (availableStreams == null || availableStreams.size() < 2
                || selectedAudioStream.isEmpty()) {
            audioTrackSelector.setVisible(false);
        } else {
            final SubMenu audioTrackMenu = audioTrackSelector.getSubMenu();
            audioTrackMenu.clear();

            for (int i = 0; i < availableStreams.size(); i++) {
                final AudioStream audioStream = availableStreams.get(i);
                audioTrackMenu.add(MENU_ID_AUDIO_TRACK, i, Menu.NONE,
                        Localization.audioTrackName(this, audioStream));
            }

            final AudioStream s = selectedAudioStream.get();
            final String trackName = Localization.audioTrackName(this, s);
            audioTrackSelector.setTitle(
                    getString(R.string.play_queue_audio_track, trackName));

            final String shortName = s.getAudioLocale() != null
                    ? s.getAudioLocale().getLanguage() : trackName;
            audioTrackSelector.setTitleCondensed(
                    shortName.substring(0, Math.min(shortName.length(), 2)));
            audioTrackSelector.setVisible(true);
        }
    }

    /**
     * Called when an item from the audio track selector is selected. *
     * @param itemId index of the selected item */
    private void onAudioTrackClick(final int itemId) {
        if (player.getCurrentMetadata() == null) {
            return;
        }
        player.getCurrentMetadata().getMaybeAudioTrack().ifPresent(audioTrack -> {
            final List<AudioStream> availableStreams = audioTrack.getAudioStreams();
            final int selectedStreamIndex = audioTrack.getSelectedAudioStreamIndex();
            if (selectedStreamIndex == itemId || availableStreams.size() <= itemId) {
                return;
            }

            final String newAudioTrack = availableStreams.get(itemId).getAudioTrackId();
            player.setAudioTrack(newAudioTrack);
        });
    }
}
