package org.schabi.newpipe.local.history;

import org.schabi.newpipe.database.LocalItem;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class HistorySliceSelector {
    static final int MAX_SLICE_SIZE = 25;

    private static final Comparator<StreamStatisticsEntry> TITLE_COMPARATOR =
            Comparator.comparing(entry -> entry.getStreamEntity().getTitle(),
                    String.CASE_INSENSITIVE_ORDER);

    enum HistorySlice {
        TOP_PLAYED,
        RECENT_PLAYED,
        LEAST_RECENT_PLAYED,
        LEAST_PLAYED,
        SHORTEST_PLAYED,
        LONGEST_PLAYED,
        TOP_ARTIST_PLAYED
    }

    private HistorySliceSelector() {
    }

    static List<StreamInfoItem> select(final List<LocalItem> items, final HistorySlice slice) {
        if (items == null || items.isEmpty() || slice == null) {
            return new ArrayList<>();
        }

        final List<StreamStatisticsEntry> entries = collectEntries(items, slice);
        if (entries.isEmpty()) {
            return new ArrayList<>();
        }

        entries.sort(comparatorFor(slice));

        final int limit = Math.min(entries.size(), MAX_SLICE_SIZE);
        final List<StreamInfoItem> result = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            result.add(entries.get(i).toStreamInfoItem());
        }
        return result;
    }

    private static List<StreamStatisticsEntry> collectEntries(final List<LocalItem> items,
                                                              final HistorySlice slice) {
        if (slice == HistorySlice.TOP_ARTIST_PLAYED) {
            return collectTopArtistEntries(items);
        }

        final boolean requirePositiveDuration = slice == HistorySlice.SHORTEST_PLAYED
                || slice == HistorySlice.LONGEST_PLAYED;
        final List<StreamStatisticsEntry> entries = new ArrayList<>();
        for (final LocalItem item : items) {
            if (item instanceof StreamStatisticsEntry) {
                final StreamStatisticsEntry entry = (StreamStatisticsEntry) item;
                if (!requirePositiveDuration || entry.getStreamEntity().getDuration() > 0) {
                    entries.add(entry);
                }
            }
        }
        return entries;
    }

    private static List<StreamStatisticsEntry> collectTopArtistEntries(
            final List<LocalItem> items) {
        final Map<String, Long> playsByArtist = new HashMap<>();
        final List<StreamStatisticsEntry> entries = new ArrayList<>();
        for (final LocalItem item : items) {
            if (item instanceof StreamStatisticsEntry) {
                final StreamStatisticsEntry entry = (StreamStatisticsEntry) item;
                final String artist = entry.getStreamEntity().getUploader();
                if (artist != null && !artist.trim().isEmpty()) {
                    entries.add(entry);
                    playsByArtist.merge(artist, entry.getWatchCount(), Long::sum);
                }
            }
        }

        String topArtist = null;
        long topPlays = -1;
        for (final Map.Entry<String, Long> artistPlays : playsByArtist.entrySet()) {
            if (topArtist == null
                    || artistPlays.getValue() > topPlays
                    || (artistPlays.getValue() == topPlays
                    && String.CASE_INSENSITIVE_ORDER.compare(
                            artistPlays.getKey(), topArtist) < 0)) {
                topArtist = artistPlays.getKey();
                topPlays = artistPlays.getValue();
            }
        }

        if (topArtist == null) {
            return new ArrayList<>();
        }

        final String selectedArtist = topArtist;
        entries.removeIf(entry ->
                !selectedArtist.equals(entry.getStreamEntity().getUploader()));
        return entries;
    }

    private static Comparator<StreamStatisticsEntry> comparatorFor(final HistorySlice slice) {
        final Comparator<StreamStatisticsEntry> primary;
        switch (slice) {
            case TOP_PLAYED:
            case TOP_ARTIST_PLAYED:
                primary = Comparator.comparingLong(StreamStatisticsEntry::getWatchCount)
                        .reversed();
                break;
            case LEAST_PLAYED:
                primary = Comparator.comparingLong(StreamStatisticsEntry::getWatchCount);
                break;
            case RECENT_PLAYED:
                primary = Comparator.comparing(StreamStatisticsEntry::getLatestAccessDate,
                        Comparator.nullsLast(Comparator.reverseOrder()));
                break;
            case LEAST_RECENT_PLAYED:
                primary = Comparator.comparing(StreamStatisticsEntry::getLatestAccessDate,
                        Comparator.nullsLast(Comparator.naturalOrder()));
                break;
            case SHORTEST_PLAYED:
                primary = Comparator.comparingLong((StreamStatisticsEntry entry) ->
                        entry.getStreamEntity().getDuration());
                break;
            case LONGEST_PLAYED:
                primary = Comparator.comparingLong((StreamStatisticsEntry entry) ->
                        entry.getStreamEntity().getDuration())
                        .reversed();
                break;
            default:
                throw new IllegalArgumentException("Unsupported history slice: " + slice);
        }
        return primary.thenComparing(TITLE_COMPARATOR);
    }
}
