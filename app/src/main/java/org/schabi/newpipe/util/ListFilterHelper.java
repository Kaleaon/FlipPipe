package org.schabi.newpipe.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.database.LocalItem;
import org.schabi.newpipe.database.playlist.PlaylistLocalItem;
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;

import java.util.Locale;

/**
 * FlipPipe: shared case-insensitive substring matching helpers for the inline
 * filter bar across local playlists, bookmarks, watch history, subscriptions,
 * downloads, and the active play queue.
 */
public final class ListFilterHelper {
    private ListFilterHelper() {
    }

    /**
     * Normalize a raw filter query into a trimmed lowercase string.
     *
     * @param query raw user input, may be null
     * @return trimmed lowercase query, or empty string if null/blank
     */
    @NonNull
    public static String normalizeQuery(@Nullable final String query) {
        if (query == null) {
            return "";
        }
        return query.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Check whether {@code text} contains {@code normalizedQuery}
     * case-insensitively.
     *
     * @param text            candidate text, may be null
     * @param normalizedQuery already normalized query from
     *                        {@link #normalizeQuery(String)}
     * @return true if query is empty or text contains it
     */
    public static boolean matchesText(@Nullable final String text,
                                      @NonNull final String normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            return true;
        }
        if (text == null || text.isEmpty()) {
            return false;
        }
        return text.toLowerCase(Locale.ROOT).contains(normalizedQuery);
    }

    /**
     * Check whether a {@link LocalItem} matches {@code normalizedQuery}.
     * Tracks match title or uploader/artist; bookmarks match playlist name.
     *
     * @param item            local item to test
     * @param normalizedQuery already normalized query
     * @return true if the item should remain visible
     */
    public static boolean matchesLocalItem(@NonNull final LocalItem item,
                                           @NonNull final String normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            return true;
        }
        if (item instanceof PlaylistStreamEntry) {
            final StreamEntity stream = ((PlaylistStreamEntry) item).getStreamEntity();
            return matchesText(stream.getTitle(), normalizedQuery)
                    || matchesText(stream.getUploader(), normalizedQuery);
        }
        if (item instanceof StreamStatisticsEntry) {
            final StreamEntity stream = ((StreamStatisticsEntry) item).getStreamEntity();
            return matchesText(stream.getTitle(), normalizedQuery)
                    || matchesText(stream.getUploader(), normalizedQuery);
        }
        if (item instanceof PlaylistLocalItem) {
            return matchesText(((PlaylistLocalItem) item).getOrderingName(), normalizedQuery);
        }
        return true;
    }

    /**
     * Check whether a {@link PlayQueueItem} matches {@code normalizedQuery}
     * by title or uploader/artist.
     *
     * @param item            play queue item to test
     * @param normalizedQuery already normalized query
     * @return true if the item should remain visible
     */
    public static boolean matchesPlayQueueItem(@NonNull final PlayQueueItem item,
                                               @NonNull final String normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            return true;
        }
        return matchesText(item.getTitle(), normalizedQuery)
                || matchesText(item.getUploader(), normalizedQuery);
    }

    /**
     * Check whether a feed {@link StreamEntity} matches {@code normalizedQuery}
     * by title or uploader/artist.
     *
     * @param stream          feed stream to test
     * @param normalizedQuery already normalized query from
     *                        {@link #normalizeQuery(String)}
     * @return true if the stream should remain visible
     */
    public static boolean matchesStreamEntity(@NonNull final StreamEntity stream,
                                              @NonNull final String normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            return true;
        }
        return matchesText(stream.getTitle(), normalizedQuery)
                || matchesText(stream.getUploader(), normalizedQuery);
    }

    /**
     * Check whether a remote playlist or kiosk {@link StreamInfoItem} matches
     * {@code normalizedQuery} by title or uploader/artist.
     *
     * @param item            playlist or kiosk stream to test
     * @param normalizedQuery already normalized query from
     *                        {@link #normalizeQuery(String)}
     * @return true if the stream should remain visible
     */
    public static boolean matchesStreamInfoItem(@NonNull final StreamInfoItem item,
                                                @NonNull final String normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            return true;
        }
        return matchesText(item.getName(), normalizedQuery)
                || matchesText(item.getUploaderName(), normalizedQuery);
    }

    /**
     * Check whether a channel-tab {@link InfoItem} (stream, playlist, or
     * channel) matches {@code normalizedQuery} by name, plus uploader for
     * streams.
     *
     * @param item            channel-tab item to test
     * @param normalizedQuery already normalized query from
     *                        {@link #normalizeQuery(String)}
     * @return true if the item should remain visible
     */
    public static boolean matchesInfoItem(@NonNull final InfoItem item,
                                          @NonNull final String normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            return true;
        }
        if (matchesText(item.getName(), normalizedQuery)) {
            return true;
        }
        return item instanceof StreamInfoItem
                && matchesText(((StreamInfoItem) item).getUploaderName(), normalizedQuery);
    }

    /**
     * Check whether a comment matches {@code normalizedQuery} by its text
     * or its author's name.
     *
     * @param commentText     comment body, may be null
     * @param uploaderName    comment author name, may be null
     * @param normalizedQuery already normalized query from
     *                        {@link #normalizeQuery(String)}
     * @return true if the comment should remain visible
     */
    public static boolean matchesCommentText(@Nullable final String commentText,
                                             @Nullable final String uploaderName,
                                             @NonNull final String normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            return true;
        }
        return matchesText(commentText, normalizedQuery)
                || matchesText(uploaderName, normalizedQuery);
    }

    /**
     * Check whether a subscribed channel name matches {@code normalizedQuery}.
     *
     * @param channelName     channel name, may be null
     * @param normalizedQuery already normalized query
     * @return true if the channel should remain visible
     */
    public static boolean matchesChannelName(@Nullable final String channelName,
                                             @NonNull final String normalizedQuery) {
        return matchesText(channelName, normalizedQuery);
    }

    /**
     * Check whether a downloaded file name matches {@code normalizedQuery}.
     *
     * @param fileName        downloaded file name, may be null
     * @param normalizedQuery already normalized query
     * @return true if the download should remain visible
     */
    public static boolean matchesDownloadName(@Nullable final String fileName,
                                              @NonNull final String normalizedQuery) {
        return matchesText(fileName, normalizedQuery);
    }
}
