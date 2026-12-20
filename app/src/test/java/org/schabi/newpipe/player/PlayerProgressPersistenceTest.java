package org.schabi.newpipe.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.util.Log;

import com.google.android.exoplayer2.ExoPlayer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.player.helper.AudioReactor;
import org.schabi.newpipe.player.helper.PlaybackRetryController;
import org.schabi.newpipe.player.mediaitem.MediaItemTag;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueueSnapshotStore;
import org.schabi.newpipe.player.sponsorblock.SponsorBlockSkipController;
import org.schabi.newpipe.player.ui.PlayerUiList;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.disposables.SerialDisposable;

public class PlayerProgressPersistenceTest {
    private static final String WATCH_HISTORY_KEY = "enable_watch_history";
    private static final long STREAM_UID = 42L;
    private static final long STREAM_DURATION_SECONDS = 180L;

    private Player player;
    private ExoPlayer exoPlayer;
    private HistoryRecordManager recordManager;
    private SharedPreferences prefs;
    private Context context;
    private PlayQueue playQueue;
    private AudioReactor audioReactor;
    private StreamInfo streamInfo;
    private AtomicLong fakeElapsedMs;
    private CompositeDisposable databaseUpdateDisposable;
    private SerialDisposable progressSaveDisposable;
    private MockedStatic<Log> mockedLog;

    @Before
    public void setUp() throws Exception {
        mockedLog = mockStatic(Log.class);
        // Instantiate Player without invoking Android-heavy constructor
        player = mock(Player.class, withSettings().defaultAnswer(invocation ->
                invocation.callRealMethod()));

        exoPlayer = mock(ExoPlayer.class);
        recordManager = mock(HistoryRecordManager.class);
        prefs = mock(SharedPreferences.class);
        context = mock(Context.class);
        playQueue = mock(PlayQueue.class);
        audioReactor = mock(AudioReactor.class);
        final MediaItemTag metadata = mock(MediaItemTag.class);
        streamInfo = mock(StreamInfo.class);
        final Handler sleepTimerHandler = mock(Handler.class);
        final PlayerUiList uiList = mock(PlayerUiList.class);

        when(context.getString(R.string.enable_watch_history_key)).thenReturn(WATCH_HISTORY_KEY);
        when(prefs.getBoolean(WATCH_HISTORY_KEY, true)).thenReturn(true);

        when(streamInfo.getServiceId()).thenReturn(0);
        when(streamInfo.getUrl()).thenReturn("https://example.com/watch?v=track1");
        when(streamInfo.getName()).thenReturn("Track 1");
        when(streamInfo.getDuration()).thenReturn(STREAM_DURATION_SECONDS);
        when(metadata.getMaybeStreamInfo()).thenReturn(Optional.of(streamInfo));

        when(playQueue.getIndex()).thenReturn(0);
        when(exoPlayer.getCurrentMediaItemIndex()).thenReturn(0);
        when(exoPlayer.getDuration()).thenReturn(STREAM_DURATION_SECONDS * 1000L);

        when(recordManager.saveStreamStateReturningId(eq(streamInfo), anyLong()))
                .thenReturn(Maybe.just(STREAM_UID));
        when(recordManager.saveStreamState(eq(STREAM_UID), eq(STREAM_DURATION_SECONDS), anyLong()))
                .thenReturn(Completable.complete());

        fakeElapsedMs = new AtomicLong(1_000L);
        databaseUpdateDisposable = new CompositeDisposable();
        progressSaveDisposable = new SerialDisposable();

        setField(player, "simpleExoPlayer", exoPlayer);
        setField(player, "recordManager", recordManager);
        setField(player, "prefs", prefs);
        setField(player, "context", context);
        setField(player, "playQueue", playQueue);
        setField(player, "audioReactor", audioReactor);
        setField(player, "currentMetadata", metadata);
        setField(player, "sleepTimerHandler", sleepTimerHandler);
        setField(player, "sleepTimerRunnable", (Runnable) () -> { });
        setField(player, "UIs", uiList);
        setField(player, "broadcastReceiver", mock(BroadcastReceiver.class));
        setField(player, "progressUpdateDisposable", new SerialDisposable());
        setField(player, "progressSaveDisposable", progressSaveDisposable);
        setField(player, "queueSnapshotDisposable", new SerialDisposable());
        setField(player, "snapshotStore", mock(PlayQueueSnapshotStore.class));
        setField(player, "databaseUpdateDisposable", databaseUpdateDisposable);
        setField(player, "streamItemDisposable", new CompositeDisposable());
        setField(player, "sponsorBlockDisposable", new SerialDisposable());
        setField(player, "sponsorBlockMessages", new ArrayList<>());
        setField(player, "sponsorBlockController", new SponsorBlockSkipController());
        setField(player, "retryController", mock(PlaybackRetryController.class));
        setField(player, "retryHandler", mock(Handler.class));
        setField(player, "streamUidLock", new Object());
        setField(player, "lastSavedStreamKey", "0:https://example.com/watch?v=track1");
        setField(player, "lastSavedStreamUid", -1L);
        setField(player, "lastSavedProgressMillis", -1L);
        setField(player, "lastProgressSaveElapsedMs", fakeElapsedMs.get());
        player.elapsedRealtimeSupplier = fakeElapsedMs::get;
    }

    @After
    public void tearDown() {
        if (mockedLog != null) {
            mockedLog.close();
        }
    }

    @Test
    public void periodicCheckpointsSaveEveryFifteenSecondsAndReuseCachedStreamUid() {
        // Simulate 60 ticks at 1,000 ms each (seconds 1..60)
        for (int second = 1; second <= 60; second++) {
            fakeElapsedMs.addAndGet(1_000L);
            player.maybeSavePeriodicProgressState(second * 1_000L);
        }

        // First checkpoint at 15s resolves and caches streamUid
        verify(recordManager, times(1)).saveStreamStateReturningId(streamInfo, 15_000L);
        // Subsequent checkpoints at 30s, 45s, 60s write directly to stream_state via cached uid
        verify(recordManager, times(1))
                .saveStreamState(STREAM_UID, STREAM_DURATION_SECONDS, 30_000L);
        verify(recordManager, times(1))
                .saveStreamState(STREAM_UID, STREAM_DURATION_SECONDS, 45_000L);
        verify(recordManager, times(1))
                .saveStreamState(STREAM_UID, STREAM_DURATION_SECONDS, 60_000L);
        verify(recordManager, times(3))
                .saveStreamState(eq(STREAM_UID), eq(STREAM_DURATION_SECONDS), anyLong());

        // Pause at 60,500ms flushes exact progress immediately (5th total write)
        fakeElapsedMs.addAndGet(500L);
        when(exoPlayer.getCurrentPosition()).thenReturn(60_500L);
        when(exoPlayer.getContentPosition()).thenReturn(60_500L);
        player.pause();

        verify(recordManager, times(1))
                .saveStreamState(STREAM_UID, STREAM_DURATION_SECONDS, 60_500L);
        // CompositeDisposable does not accumulate progress save disposables
        assertEquals(0, databaseUpdateDisposable.size());
    }

    @Test
    public void periodicCheckpointSkipsWriteWhenPositionUnchanged() {
        fakeElapsedMs.addAndGet(15_000L);
        player.maybeSavePeriodicProgressState(15_000L);
        verify(recordManager, times(1)).saveStreamStateReturningId(streamInfo, 15_000L);

        // Another 15 seconds pass without playback advancing
        fakeElapsedMs.addAndGet(15_000L);
        player.maybeSavePeriodicProgressState(15_000L);

        verify(recordManager, never()).saveStreamState(anyLong(), anyLong(), anyLong());
    }

    @Test
    public void lifecycleHooksFlushExactProgressImmediately() {
        // 1. pause() flushes immediately
        when(exoPlayer.getCurrentPosition()).thenReturn(12_345L);
        when(exoPlayer.getContentPosition()).thenReturn(12_345L);
        player.pause();
        verify(recordManager, times(1)).saveStreamStateReturningId(streamInfo, 12_345L);

        // 2. playNext() flushes immediately using cached streamUid
        when(exoPlayer.getCurrentPosition()).thenReturn(23_456L);
        when(exoPlayer.getContentPosition()).thenReturn(23_456L);
        player.playNext();
        verify(recordManager, times(1))
                .saveStreamState(STREAM_UID, STREAM_DURATION_SECONDS, 23_456L);

        // 3. saveStreamProgressStateCompleted() flushes (duration + 1) * 1000 immediately
        player.saveStreamProgressStateCompleted();
        verify(recordManager, times(1)).saveStreamState(
                STREAM_UID, STREAM_DURATION_SECONDS, (STREAM_DURATION_SECONDS + 1) * 1000L);

        // 4. destroy() flushes exact position immediately and clears progressSaveDisposable
        when(exoPlayer.getCurrentPosition()).thenReturn(34_567L);
        when(exoPlayer.getContentPosition()).thenReturn(34_567L);
        player.destroy();
        verify(recordManager, times(1))
                .saveStreamState(STREAM_UID, STREAM_DURATION_SECONDS, 34_567L);
        assertNull(progressSaveDisposable.get());
        assertEquals(0, databaseUpdateDisposable.size());
    }

    @Test
    public void respectsWatchHistoryDisabledPreference() {
        when(prefs.getBoolean(eq(WATCH_HISTORY_KEY), anyBoolean())).thenReturn(false);

        fakeElapsedMs.addAndGet(15_000L);
        player.maybeSavePeriodicProgressState(15_000L);

        verify(recordManager, never()).saveStreamStateReturningId(any(), anyLong());
        verify(recordManager, never()).saveStreamState(anyLong(), anyLong(), anyLong());
        final Disposable current = progressSaveDisposable.get();
        assertNull(current);
    }

    private static void setField(final Object target, final String name, final Object value)
            throws Exception {
        final Field field = Player.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
