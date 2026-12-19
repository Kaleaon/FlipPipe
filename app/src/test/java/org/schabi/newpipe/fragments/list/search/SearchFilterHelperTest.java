package org.schabi.newpipe.fragments.list.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SearchFilterHelperTest {

    private static final String[] YOUTUBE_RAW_FILTERS = new String[] {
            YoutubeSearchQueryHandlerFactory.ALL,
            YoutubeSearchQueryHandlerFactory.VIDEOS,
            YoutubeSearchQueryHandlerFactory.CHANNELS,
            YoutubeSearchQueryHandlerFactory.PLAYLISTS,
            YoutubeSearchQueryHandlerFactory.MUSIC_SONGS,
            YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS,
            YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS,
            YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS,
            YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS
    };

    @Test
    public void testOrderContentFiltersYouTubeOrdersMusicFirst() {
        final List<String> ordered = SearchFilterHelper.orderContentFilters(
                ServiceList.YouTube.getServiceId(), YOUTUBE_RAW_FILTERS);

        assertEquals(Arrays.asList(
                YoutubeSearchQueryHandlerFactory.MUSIC_SONGS,
                YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS,
                YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS,
                YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS,
                YoutubeSearchQueryHandlerFactory.ALL,
                YoutubeSearchQueryHandlerFactory.VIDEOS,
                YoutubeSearchQueryHandlerFactory.CHANNELS,
                YoutubeSearchQueryHandlerFactory.PLAYLISTS,
                YoutubeSearchQueryHandlerFactory.MUSIC_VIDEOS
        ), ordered);
    }

    @Test
    public void testOrderContentFiltersYouTubePreservesUnknownFiltersAtEnd() {
        final String[] withExtra = new String[] {
                YoutubeSearchQueryHandlerFactory.ALL,
                "custom_filter",
                YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
        };

        final List<String> ordered = SearchFilterHelper.orderContentFilters(
                ServiceList.YouTube.getServiceId(), withExtra);

        assertEquals(Arrays.asList(
                YoutubeSearchQueryHandlerFactory.MUSIC_SONGS,
                YoutubeSearchQueryHandlerFactory.ALL,
                "custom_filter"
        ), ordered);
    }

    @Test
    public void testOrderContentFiltersNonYouTubePreservesOriginalOrder() {
        final String[] soundCloudFilters = new String[] {"all", "tracks", "users", "playlists"};

        final List<String> ordered = SearchFilterHelper.orderContentFilters(
                ServiceList.SoundCloud.getServiceId(), soundCloudFilters);

        assertEquals(Arrays.asList("all", "tracks", "users", "playlists"), ordered);
    }

    @Test
    public void testResolveInitialFilterYouTubeDefaultsToMusicSongs() {
        final String resolved = SearchFilterHelper.resolveInitialFilter(
                ServiceList.YouTube.getServiceId(), YOUTUBE_RAW_FILTERS, null);

        assertEquals(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, resolved);
    }

    @Test
    public void testResolveInitialFilterUsesValidPersistedFilter() {
        final String resolved = SearchFilterHelper.resolveInitialFilter(
                ServiceList.YouTube.getServiceId(),
                YOUTUBE_RAW_FILTERS,
                YoutubeSearchQueryHandlerFactory.VIDEOS);

        assertEquals(YoutubeSearchQueryHandlerFactory.VIDEOS, resolved);
    }

    @Test
    public void testResolveInitialFilterFallsBackWhenPersistedFilterInvalid() {
        final String ytResolved = SearchFilterHelper.resolveInitialFilter(
                ServiceList.YouTube.getServiceId(), YOUTUBE_RAW_FILTERS, "nonexistent");
        assertEquals(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, ytResolved);

        final String[] scFilters = new String[] {"all", "tracks"};
        final String scResolved = SearchFilterHelper.resolveInitialFilter(
                ServiceList.SoundCloud.getServiceId(), scFilters, "music_songs");
        assertEquals("all", scResolved);
    }

    @Test
    public void testResolveInitialFilterReturnsNullWhenEmpty() {
        assertNull(SearchFilterHelper.resolveInitialFilter(
                ServiceList.YouTube.getServiceId(), new String[0], "music_songs"));
        assertNull(SearchFilterHelper.resolveInitialFilter(
                ServiceList.YouTube.getServiceId(), null, "music_songs"));
    }

    @Test
    public void testShouldShowFilterBarRequiresAtLeastTwoFilters() {
        assertFalse(SearchFilterHelper.shouldShowFilterBar(null));
        assertFalse(SearchFilterHelper.shouldShowFilterBar(Collections.emptyList()));
        assertFalse(SearchFilterHelper.shouldShowFilterBar(Collections.singletonList("all")));
        assertTrue(SearchFilterHelper.shouldShowFilterBar(Arrays.asList("all", "tracks")));
    }
}
