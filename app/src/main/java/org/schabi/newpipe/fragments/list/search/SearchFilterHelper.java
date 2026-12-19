package org.schabi.newpipe.fragments.list.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ordering and resolution helpers for inline search content filter chips.
 */
public final class SearchFilterHelper {
    private static final List<String> YOUTUBE_PREFERRED_ORDER = Collections.unmodifiableList(
            Arrays.asList(
                    YoutubeSearchQueryHandlerFactory.MUSIC_SONGS,
                    YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS,
                    YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS,
                    YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS,
                    YoutubeSearchQueryHandlerFactory.ALL,
                    YoutubeSearchQueryHandlerFactory.VIDEOS,
                    YoutubeSearchQueryHandlerFactory.CHANNELS,
                    YoutubeSearchQueryHandlerFactory.PLAYLISTS,
                    YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS
            ));

    private SearchFilterHelper() {
    }

    /**
     * Returns the display order for content filters. For YouTube ({@code serviceId == 0}),
     * YouTube Music filters appear first followed by general YouTube filters.
     *
     * @param serviceId        the active streaming service ID
     * @param availableFilters the raw content filters from the service's search query handler
     * @return ordered list of available content filters
     */
    @NonNull
    public static List<String> orderContentFilters(final int serviceId,
                                                   @Nullable final String[] availableFilters) {
        if (availableFilters == null || availableFilters.length == 0) {
            return Collections.emptyList();
        }
        if (serviceId != ServiceList.YouTube.getServiceId()) {
            return new ArrayList<>(Arrays.asList(availableFilters));
        }

        final Set<String> availableSet = new LinkedHashSet<>(Arrays.asList(availableFilters));
        final List<String> ordered = new ArrayList<>(availableSet.size());
        for (final String preferred : YOUTUBE_PREFERRED_ORDER) {
            if (availableSet.remove(preferred)) {
                ordered.add(preferred);
            }
        }
        ordered.addAll(availableSet);
        return ordered;
    }

    /**
     * Resolves the initial active filter for a service, validating the persisted filter against
     * the filters exposed by the service's search query handler.
     *
     * @param serviceId        the active streaming service ID
     * @param availableFilters the available content filters for the service
     * @param persistedFilter  the filter restored from preferences (may be null or empty)
     * @return the resolved filter key, or {@code null} if no filters are available
     */
    @Nullable
    public static String resolveInitialFilter(final int serviceId,
                                              @Nullable final String[] availableFilters,
                                              @Nullable final String persistedFilter) {
        if (availableFilters == null || availableFilters.length == 0) {
            return null;
        }
        if (persistedFilter != null && !persistedFilter.isEmpty()) {
            for (final String available : availableFilters) {
                if (persistedFilter.equals(available)) {
                    return persistedFilter;
                }
            }
        }
        if (serviceId == ServiceList.YouTube.getServiceId()) {
            for (final String available : availableFilters) {
                if (YoutubeSearchQueryHandlerFactory.MUSIC_SONGS.equals(available)) {
                    return YoutubeSearchQueryHandlerFactory.MUSIC_SONGS;
                }
            }
        }
        return availableFilters[0];
    }

    /**
     * The inline filter chip bar is only shown when a service exposes at least two filters.
     *
     * @param orderedFilters the ordered filters for the active service
     * @return {@code true} if the filter chip bar should be visible
     */
    public static boolean shouldShowFilterBar(@Nullable final List<String> orderedFilters) {
        return orderedFilters != null && orderedFilters.size() >= 2;
    }
}
