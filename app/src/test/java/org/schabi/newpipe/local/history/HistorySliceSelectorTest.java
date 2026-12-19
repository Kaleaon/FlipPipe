package org.schabi.newpipe.local.history;

import org.junit.Test;
import org.schabi.newpipe.database.LocalItem;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.local.history.HistorySliceSelector.HistorySlice;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class HistorySliceSelectorTest {
    private static final OffsetDateTime BASE_TIME =
            OffsetDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC);

    @Test
    public void nullAndEmptyInputsReturnEmptyList() {
        for (final HistorySlice slice : HistorySlice.values()) {
            assertTrue(HistorySliceSelector.select(null, slice).isEmpty());
            assertTrue(HistorySliceSelector.select(Collections.emptyList(), slice).isEmpty());
        }
        final List<LocalItem> items = Collections.singletonList(
                entry(1, "Track", "Artist", 120, 5, BASE_TIME));
        assertTrue(HistorySliceSelector.select(items, null).isEmpty());
    }

    @Test
    public void nonStatisticsLocalItemsAreIgnored() {
        final LocalItem otherItem = () -> LocalItem.LocalItemType.PLAYLIST_LOCAL_ITEM;
        final List<LocalItem> items = Arrays.asList(
                otherItem,
                null,
                entry(1, "Only Track", "Artist", 100, 3, BASE_TIME)
        );

        final List<StreamInfoItem> selected =
                HistorySliceSelector.select(items, HistorySlice.TOP_PLAYED);
        assertEquals(Collections.singletonList("Only Track"), titles(selected));
    }

    @Test
    public void topPlayedSortsByWatchCountDescendingWithTitleTieBreaker() {
        final List<LocalItem> items = Arrays.asList(
                entry(1, "beta", "Artist A", 120, 10, BASE_TIME),
                entry(2, "Alpha", "Artist B", 120, 10, BASE_TIME),
                entry(3, "gamma", "Artist C", 120, 25, BASE_TIME),
                entry(4, "delta", "Artist D", 120, 2, BASE_TIME)
        );

        final List<StreamInfoItem> selected =
                HistorySliceSelector.select(items, HistorySlice.TOP_PLAYED);
        assertEquals(Arrays.asList("gamma", "Alpha", "beta", "delta"), titles(selected));
    }

    @Test
    public void leastPlayedSortsByWatchCountAscendingWithTitleTieBreaker() {
        final List<LocalItem> items = Arrays.asList(
                entry(1, "zeta", "Artist A", 120, 1, BASE_TIME),
                entry(2, "Alpha", "Artist B", 120, 1, BASE_TIME),
                entry(3, "beta", "Artist C", 120, 5, BASE_TIME),
                entry(4, "gamma", "Artist D", 120, 0, BASE_TIME)
        );

        final List<StreamInfoItem> selected =
                HistorySliceSelector.select(items, HistorySlice.LEAST_PLAYED);
        assertEquals(Arrays.asList("gamma", "Alpha", "zeta", "beta"), titles(selected));
    }

    @Test
    public void recentPlayedSortsNewestFirstAndNullDatesLast() {
        final List<LocalItem> items = Arrays.asList(
                entryWithNullDate(1, "No Date B", "Artist", 120, 1),
                entry(2, "Old", "Artist", 120, 1, BASE_TIME.minusDays(5)),
                entry(3, "tie b", "Artist", 120, 1, BASE_TIME),
                entry(4, "Tie A", "Artist", 120, 1, BASE_TIME),
                entryWithNullDate(5, "no date a", "Artist", 120, 1)
        );

        final List<StreamInfoItem> selected =
                HistorySliceSelector.select(items, HistorySlice.RECENT_PLAYED);
        assertEquals(
                Arrays.asList("Tie A", "tie b", "Old", "no date a", "No Date B"),
                titles(selected));
    }

    @Test
    public void leastRecentPlayedSortsOldestFirstAndNullDatesLast() {
        final List<LocalItem> items = Arrays.asList(
                entryWithNullDate(1, "No Date B", "Artist", 120, 1),
                entry(2, "Newest", "Artist", 120, 1, BASE_TIME.plusDays(5)),
                entry(3, "tie b", "Artist", 120, 1, BASE_TIME),
                entry(4, "Tie A", "Artist", 120, 1, BASE_TIME),
                entryWithNullDate(5, "no date a", "Artist", 120, 1)
        );

        final List<StreamInfoItem> selected =
                HistorySliceSelector.select(items, HistorySlice.LEAST_RECENT_PLAYED);
        assertEquals(
                Arrays.asList("Tie A", "tie b", "Newest", "no date a", "No Date B"),
                titles(selected));
    }

    @Test
    public void shortestPlayedExcludesNonPositiveDurationsAndSortsAscending() {
        final List<LocalItem> items = Arrays.asList(
                entry(1, "Live Stream", "Artist", -1, 10, BASE_TIME),
                entry(2, "Zero Duration", "Artist", 0, 10, BASE_TIME),
                entry(3, "Long", "Artist", 600, 1, BASE_TIME),
                entry(4, "short b", "Artist", 45, 1, BASE_TIME),
                entry(5, "Short A", "Artist", 45, 1, BASE_TIME),
                entry(6, "Medium", "Artist", 180, 1, BASE_TIME)
        );

        final List<StreamInfoItem> selected =
                HistorySliceSelector.select(items, HistorySlice.SHORTEST_PLAYED);
        assertEquals(Arrays.asList("Short A", "short b", "Medium", "Long"), titles(selected));
    }

    @Test
    public void longestPlayedExcludesNonPositiveDurationsAndSortsDescending() {
        final List<LocalItem> items = Arrays.asList(
                entry(1, "Live Stream", "Artist", -1, 10, BASE_TIME),
                entry(2, "Zero Duration", "Artist", 0, 10, BASE_TIME),
                entry(3, "Short", "Artist", 45, 1, BASE_TIME),
                entry(4, "long b", "Artist", 600, 1, BASE_TIME),
                entry(5, "Long A", "Artist", 600, 1, BASE_TIME),
                entry(6, "Medium", "Artist", 180, 1, BASE_TIME)
        );

        final List<StreamInfoItem> selected =
                HistorySliceSelector.select(items, HistorySlice.LONGEST_PLAYED);
        assertEquals(Arrays.asList("Long A", "long b", "Medium", "Short"), titles(selected));
    }

    @Test
    public void topArtistPlayedAggregatesWatchCountIgnoresBlankUploadersAndSortsTracks() {
        final List<LocalItem> items = Arrays.asList(
                entryWithNullUploader(1, "Null Uploader", 120, 100),
                entry(2, "Blank Uploader", "   ", 120, 100, BASE_TIME),
                entry(3, "Empty Uploader", "", 120, 100, BASE_TIME),
                entry(4, "Solo Hit", "Artist One", 120, 9, BASE_TIME),
                entry(5, "track b", "Artist Two", 120, 5, BASE_TIME),
                entry(6, "Track A", "Artist Two", 120, 5, BASE_TIME),
                entry(7, "Deep Cut", "Artist Two", 120, 2, BASE_TIME)
        );

        final List<StreamInfoItem> selected =
                HistorySliceSelector.select(items, HistorySlice.TOP_ARTIST_PLAYED);
        assertEquals(Arrays.asList("Track A", "track b", "Deep Cut"), titles(selected));
    }

    @Test
    public void topArtistPlayedBreaksUploaderTiesCaseInsensitively() {
        final List<LocalItem> items = Arrays.asList(
                entry(1, "Zebra Track", "zeta", 120, 10, BASE_TIME),
                entry(2, "Alpha Track", "Alpha", 120, 6, BASE_TIME),
                entry(3, "Alpha Track 2", "Alpha", 120, 4, BASE_TIME),
                entry(4, "Beta Track", "beta", 120, 10, BASE_TIME)
        );

        final List<StreamInfoItem> selected =
                HistorySliceSelector.select(items, HistorySlice.TOP_ARTIST_PLAYED);
        assertEquals(Arrays.asList("Alpha Track", "Alpha Track 2"), titles(selected));
    }

    @Test
    public void topArtistPlayedReturnsEmptyWhenAllUploadersNullOrBlank() {
        final List<LocalItem> items = Arrays.asList(
                entryWithNullUploader(1, "Null", 120, 10),
                entry(2, "Spaces", "  \t ", 120, 5, BASE_TIME),
                entry(3, "Empty", "", 120, 2, BASE_TIME)
        );

        assertTrue(HistorySliceSelector.select(items, HistorySlice.TOP_ARTIST_PLAYED).isEmpty());
    }

    @Test
    public void capsResultsAtTwentyFiveItemsAcrossAllSlices() {
        final List<LocalItem> items = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            items.add(entry(
                    i,
                    String.format("Track %02d", i),
                    "Same Artist",
                    i * 10L,
                    i,
                    BASE_TIME.plusMinutes(i)));
        }

        for (final HistorySlice slice : HistorySlice.values()) {
            final List<StreamInfoItem> selected = HistorySliceSelector.select(items, slice);
            assertEquals("Expected cap of 25 for " + slice, 25, selected.size());
        }
    }

    @Test
    public void selectNeverMutatesSourceList() {
        final List<LocalItem> mutable = new ArrayList<>(Arrays.asList(
                entry(1, "Low", "Artist B", 300, 1, BASE_TIME.minusDays(2)),
                entry(2, "High", "Artist A", 60, 50, BASE_TIME.plusDays(2)),
                entry(3, "Mid", "Artist A", 180, 10, BASE_TIME)
        ));
        final List<LocalItem> snapshot = new ArrayList<>(mutable);
        final List<LocalItem> unmodifiable = Collections.unmodifiableList(mutable);

        for (final HistorySlice slice : HistorySlice.values()) {
            HistorySliceSelector.select(unmodifiable, slice);
            assertEquals(snapshot, mutable);
        }
    }

    private static StreamStatisticsEntry entry(final long id,
                                               final String title,
                                               final String uploader,
                                               final long duration,
                                               final long watchCount,
                                               final OffsetDateTime latestAccessDate) {
        final StreamEntity streamEntity = new StreamEntity(
                id,
                0,
                "https://example.com/watch?v=" + id,
                title,
                StreamType.VIDEO_STREAM,
                duration,
                uploader,
                null,
                null,
                null,
                null,
                null,
                null
        );
        return new StreamStatisticsEntry(streamEntity, 0L, id, latestAccessDate, watchCount);
    }

    private static StreamStatisticsEntry entryWithNullDate(final long id,
                                                           final String title,
                                                           final String uploader,
                                                           final long duration,
                                                           final long watchCount) {
        final StreamEntity streamEntity = new StreamEntity(
                id,
                0,
                "https://example.com/watch?v=" + id,
                title,
                StreamType.VIDEO_STREAM,
                duration,
                uploader,
                null,
                null,
                null,
                null,
                null,
                null
        );
        final StreamStatisticsEntry mocked = mock(StreamStatisticsEntry.class);
        when(mocked.getStreamEntity()).thenReturn(streamEntity);
        when(mocked.getLatestAccessDate()).thenReturn(null);
        when(mocked.getWatchCount()).thenReturn(watchCount);
        when(mocked.toStreamInfoItem()).thenReturn(streamEntity.toStreamInfoItem());
        return mocked;
    }

    private static StreamStatisticsEntry entryWithNullUploader(final long id,
                                                               final String title,
                                                               final long duration,
                                                               final long watchCount) {
        final StreamEntity streamEntity = mock(StreamEntity.class);
        when(streamEntity.getTitle()).thenReturn(title);
        when(streamEntity.getUploader()).thenReturn(null);
        when(streamEntity.getDuration()).thenReturn(duration);

        final StreamInfoItem infoItem = new StreamInfoItem(
                0, "https://example.com/watch?v=" + id, title, StreamType.VIDEO_STREAM);
        infoItem.setDuration(duration);

        final StreamStatisticsEntry mocked = mock(StreamStatisticsEntry.class);
        when(mocked.getStreamEntity()).thenReturn(streamEntity);
        when(mocked.getLatestAccessDate()).thenReturn(BASE_TIME);
        when(mocked.getWatchCount()).thenReturn(watchCount);
        when(mocked.toStreamInfoItem()).thenReturn(infoItem);
        return mocked;
    }

    private static List<String> titles(final List<StreamInfoItem> items) {
        return items.stream()
                .map(StreamInfoItem::getName)
                .collect(Collectors.toList());
    }
}
