package org.schabi.newpipe.local.history;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;

import org.junit.Test;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.local.history.StatisticsPlaylistFragment.StatisticSortMode;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import io.reactivex.rxjava3.core.Flowable;

public class StatisticsPlaylistFragmentTest {

    private static StreamStatisticsEntry entry(
            final long uid,
            final String title,
            final String uploader,
            final long duration,
            final long watchCount,
            final int accessMinute,
            final long progressMillis) {
        final StreamEntity entity = new StreamEntity(
                uid,
                0,
                "https://example.com/v/" + uid,
                title,
                StreamType.AUDIO_STREAM,
                duration,
                uploader,
                "https://example.com/c/" + uploader,
                null,
                100L,
                null,
                null,
                null
        );
        return new StreamStatisticsEntry(
                entity,
                progressMillis,
                uid,
                OffsetDateTime.of(2026, 1, 1, 12, accessMinute, 0, 0, ZoneOffset.UTC),
                watchCount
        );
    }

    @Test
    public void processResultSortsWithoutMutatingInputList() {
        final StreamStatisticsEntry older = entry(1L, "Beta", "Artist B", 240L, 5L, 10, 0L);
        final StreamStatisticsEntry newer = entry(2L, "Alpha", "Artist A", 120L, 2L, 20, 0L);
        final List<StreamStatisticsEntry> input = Arrays.asList(older, newer);

        final List<StreamStatisticsEntry> byLastPlayed = StatisticsPlaylistFragment.processResult(
                input, StatisticSortMode.LAST_PLAYED);
        assertNotSame(input, byLastPlayed);
        // Input list order must remain untouched so distinctUntilChanged() retains raw order
        assertEquals(1L, input.get(0).getStreamId());
        assertEquals(2L, input.get(1).getStreamId());
        assertEquals(2L, byLastPlayed.get(0).getStreamId());
        assertEquals(1L, byLastPlayed.get(1).getStreamId());

        final List<StreamStatisticsEntry> byMostPlayed = StatisticsPlaylistFragment.processResult(
                input, StatisticSortMode.MOST_PLAYED);
        assertEquals(1L, byMostPlayed.get(0).getStreamId());

        final List<StreamStatisticsEntry> byTitle = StatisticsPlaylistFragment.processResult(
                input, StatisticSortMode.TITLE);
        assertEquals("Alpha", byTitle.get(0).getStreamEntity().getTitle());

        final List<StreamStatisticsEntry> byArtist = StatisticsPlaylistFragment.processResult(
                input, StatisticSortMode.ARTIST);
        assertEquals("Artist A", byArtist.get(0).getStreamEntity().getUploader());

        final List<StreamStatisticsEntry> byDuration = StatisticsPlaylistFragment.processResult(
                input, StatisticSortMode.DURATION);
        assertEquals(120L, byDuration.get(0).getStreamEntity().getDuration());
    }

    @Test
    public void distinctUntilChangedDropsIdenticalEmissionsBeforeSorting() {
        final List<StreamStatisticsEntry> first = Arrays.asList(
                entry(1L, "Beta", "Artist B", 240L, 5L, 10, 0L),
                entry(2L, "Alpha", "Artist A", 120L, 2L, 20, 0L)
        );
        final List<StreamStatisticsEntry> duplicate = Arrays.asList(
                entry(1L, "Beta", "Artist B", 240L, 5L, 10, 0L),
                entry(2L, "Alpha", "Artist A", 120L, 2L, 20, 0L)
        );
        final List<StreamStatisticsEntry> updated = Arrays.asList(
                entry(1L, "Beta", "Artist B", 240L, 5L, 10, 15_000L),
                entry(2L, "Alpha", "Artist A", 120L, 2L, 20, 0L)
        );

        final AtomicInteger sortCalls = new AtomicInteger(0);
        final List<List<StreamStatisticsEntry>> emitted = Flowable
                .just(first, duplicate, updated)
                .distinctUntilChanged()
                .map(results -> {
                    sortCalls.incrementAndGet();
                    return StatisticsPlaylistFragment.processResult(
                            results, StatisticSortMode.LAST_PLAYED);
                })
                .toList()
                .blockingGet();

        assertEquals(2, sortCalls.get());
        assertEquals(2, emitted.size());
    }
}
