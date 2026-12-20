/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.info_list;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import androidx.recyclerview.widget.RecyclerView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.schabi.newpipe.database.stream.model.StreamStateEntity;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.info_list.holder.StreamMiniInfoItemHolder;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.local.history.StreamStateKey;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import io.reactivex.rxjava3.android.plugins.RxAndroidPlugins;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.plugins.RxJavaPlugins;
import io.reactivex.rxjava3.schedulers.Schedulers;
import io.reactivex.rxjava3.subjects.SingleSubject;

public class InfoListAdapterStreamStateTest {

    private HistoryRecordManager recordManager;
    private AtomicBoolean positionsEnabled;
    private TestInfoListAdapter adapter;

    @Before
    public void setUp() {
        RxJavaPlugins.setIoSchedulerHandler(scheduler -> Schedulers.trampoline());
        RxAndroidPlugins.setInitMainThreadSchedulerHandler(scheduler -> Schedulers.trampoline());
        RxAndroidPlugins.setMainThreadSchedulerHandler(scheduler -> Schedulers.trampoline());

        recordManager = mock(HistoryRecordManager.class);
        positionsEnabled = new AtomicBoolean(true);
        adapter = new TestInfoListAdapter(recordManager, positionsEnabled::get);
    }

    @After
    public void tearDown() {
        RxJavaPlugins.reset();
        RxAndroidPlugins.reset();
    }

    @Test
    public void onBindViewHolderUsesCacheWithoutPerRowDatabaseCalls() {
        final StreamInfoItem watched = streamItem(0, "https://example.com/1", 120);
        final StreamInfoItem unwatched = streamItem(0, "https://example.com/2", 240);
        final StreamStateEntity state = new StreamStateEntity(1L, 45_000L);

        final Map<StreamStateKey, StreamStateEntity> batchResult = new HashMap<>();
        batchResult.put(new StreamStateKey(0, watched.getUrl()), state);
        when(recordManager.loadStreamStateBatch(anyList())).thenReturn(Single.just(batchResult));

        adapter.addInfoItemList(List.of(watched, unwatched));

        verify(recordManager, times(1)).loadStreamStateBatch(anyList());
        assertEquals(List.of(0), adapter.changedPositions);
        assertEquals(List.of(InfoListAdapter.STREAM_STATE_PAYLOAD), adapter.changedPayloads);

        final StreamMiniInfoItemHolder holder0 = mock(StreamMiniInfoItemHolder.class);
        final StreamMiniInfoItemHolder holder1 = mock(StreamMiniInfoItemHolder.class);

        adapter.onBindViewHolder(holder0, 0);
        adapter.onBindViewHolder(holder1, 1);

        verify(holder0).updateFromItem(watched, recordManager);
        verify(holder0).bindStreamState(watched, state, false);
        verify(holder1).updateFromItem(unwatched, recordManager);
        verify(holder1).bindStreamState(unwatched, null, false);
        verify(recordManager, never()).loadStreamState(any(InfoItem.class));
    }

    @Test
    public void partialPayloadOnlyUpdatesProgressWithoutRebindingFullItem() {
        final StreamInfoItem watched = streamItem(0, "https://example.com/1", 120);
        final StreamStateEntity state = new StreamStateEntity(1L, 30_000L);

        when(recordManager.loadStreamStateBatch(anyList()))
                .thenReturn(Single.just(Map.of(new StreamStateKey(0, watched.getUrl()), state)));

        adapter.addInfoItemList(List.of(watched));

        final StreamMiniInfoItemHolder holder = mock(StreamMiniInfoItemHolder.class);
        adapter.onBindViewHolder(holder, 0, List.of(InfoListAdapter.STREAM_STATE_PAYLOAD));

        verify(holder, never()).updateFromItem(any(), any());
        verify(holder, times(1)).bindStreamState(watched, state, true);
    }

    @Test
    public void disablingPositionsInListsHidesProgressAndSkipsQueries() {
        final StreamInfoItem watched = streamItem(0, "https://example.com/1", 120);
        final StreamStateEntity state = new StreamStateEntity(1L, 60_000L);

        when(recordManager.loadStreamStateBatch(anyList()))
                .thenReturn(Single.just(Map.of(new StreamStateKey(0, watched.getUrl()), state)));

        adapter.addInfoItemList(List.of(watched));
        assertEquals(state, adapter.getCachedStreamState(watched));
        adapter.clearNotifications();

        positionsEnabled.set(false);
        adapter.refreshStreamStates();

        assertNull(adapter.getCachedStreamState(watched));
        assertEquals(List.of(0), adapter.changedPositions);
        assertEquals(List.of(InfoListAdapter.STREAM_STATE_PAYLOAD), adapter.changedPayloads);
        // Only the initial addInfoItemList triggered a query; refreshStreamStates skipped DB read.
        verify(recordManager, times(1)).loadStreamStateBatch(anyList());
    }

    @Test
    public void clearAndDetachCancelInFlightBatchQueries() {
        final StreamInfoItem item = streamItem(0, "https://example.com/1", 120);
        final SingleSubject<Map<StreamStateKey, StreamStateEntity>> subject1 =
                SingleSubject.create();
        final SingleSubject<Map<StreamStateKey, StreamStateEntity>> subject2 =
                SingleSubject.create();
        when(recordManager.loadStreamStateBatch(anyList())).thenReturn(subject1, subject2);

        adapter.addInfoItemList(List.of(item));
        assertTrue(subject1.hasObservers());

        adapter.clearStreamItemList();
        assertFalse(subject1.hasObservers());

        adapter.addInfoItemList(List.of(item));
        assertTrue(subject2.hasObservers());

        adapter.onDetachedFromRecyclerView(mock(RecyclerView.class));
        assertFalse(subject2.hasObservers());
    }

    @Test
    public void refreshStreamStatesNotifiesRemovedAndUpdatedEntriesWithHeaderOffset() {
        final StreamInfoItem item1 = streamItem(0, "https://example.com/1", 120);
        final StreamInfoItem item2 = streamItem(0, "https://example.com/2", 180);
        final StreamStateEntity initial1 = new StreamStateEntity(1L, 10_000L);
        final StreamStateEntity updated1 = new StreamStateEntity(1L, 50_000L);
        final StreamStateEntity initial2 = new StreamStateEntity(2L, 20_000L);

        final Map<StreamStateKey, StreamStateEntity> initialMap = Map.of(
                new StreamStateKey(0, item1.getUrl()), initial1,
                new StreamStateKey(0, item2.getUrl()), initial2
        );
        // On refresh, item1 progressed and item2 was cleared
        final Map<StreamStateKey, StreamStateEntity> refreshedMap = Map.of(
                new StreamStateKey(0, item1.getUrl()), updated1
        );
        when(recordManager.loadStreamStateBatch(anyList()))
                .thenReturn(Single.just(initialMap), Single.just(refreshedMap));

        adapter.setHasHeaderForTest(true);
        adapter.addInfoItemList(List.of(item1, item2));
        adapter.clearNotifications();

        adapter.refreshStreamStates();

        assertEquals(updated1, adapter.getCachedStreamState(item1));
        assertNull(adapter.getCachedStreamState(item2));
        // Header occupies position 0, so items are at adapter positions 1 and 2
        assertEquals(List.of(1, 2), adapter.changedPositions);
    }

    private static StreamInfoItem streamItem(final int serviceId,
                                             final String url,
                                             final long duration) {
        final StreamInfoItem item =
                new StreamInfoItem(serviceId, url, "Title", StreamType.VIDEO_STREAM);
        item.setDuration(duration);
        return item;
    }

    /**
     * Subclass overriding RecyclerView.Adapter notification methods so tests can run on pure JVM
     * without Android's Observable/RecyclerView framework.
     */
    private static final class TestInfoListAdapter extends InfoListAdapter {
        final List<Integer> changedPositions = new ArrayList<>();
        final List<Object> changedPayloads = new ArrayList<>();
        private boolean hasHeaderOverride = false;

        TestInfoListAdapter(final HistoryRecordManager recordManager,
                            final java.util.function.BooleanSupplier enabledSupplier) {
            super(null, null, recordManager, enabledSupplier);
        }

        void setHasHeaderForTest(final boolean hasHeader) {
            this.hasHeaderOverride = hasHeader;
        }

        void clearNotifications() {
            changedPositions.clear();
            changedPayloads.clear();
        }

        @Override
        protected boolean hasHeader() {
            return hasHeaderOverride;
        }

        @Override
        void notifyStreamStateChanged(final int position) {
            changedPositions.add(position);
            changedPayloads.add(InfoListAdapter.STREAM_STATE_PAYLOAD);
        }

        @Override
        void notifyItemsInserted(final int positionStart, final int itemCount) {
            // no-op on JVM
        }

        @Override
        void notifyDataChanged() {
            // no-op on JVM
        }
    }
}
