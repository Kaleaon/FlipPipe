package org.schabi.newpipe.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.SharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;

import java.util.HashMap;
import java.util.Map;

public class NewPipeSettingsSearchFilterTest {
    private Context context;
    private SharedPreferences prefs;
    private Map<String, String> backingMap;

    @Before
    public void setUp() {
        context = mock(Context.class);
        when(context.getString(R.string.search_content_filter_key_prefix))
                .thenReturn("search_content_filter_");
        when(context.getString(R.string.default_youtube_search_filter_key))
                .thenReturn("default_youtube_search_filter");

        backingMap = new HashMap<>();
        prefs = mock(SharedPreferences.class);
        final SharedPreferences.Editor editor = mock(SharedPreferences.Editor.class);

        when(prefs.getString(anyString(), any())).thenAnswer(invocation -> {
            final String key = invocation.getArgument(0);
            final String defValue = invocation.getArgument(1);
            return backingMap.containsKey(key) ? backingMap.get(key) : defValue;
        });
        when(prefs.edit()).thenReturn(editor);
        when(editor.putString(anyString(), any())).thenAnswer(invocation -> {
            backingMap.put(invocation.getArgument(0), invocation.getArgument(1));
            return editor;
        });
    }

    @Test
    public void testYouTubeDefaultsToMusicSongsWhenUnset() {
        final String filter = NewPipeSettings.getSearchContentFilter(
                context, prefs, ServiceList.YouTube.getServiceId());
        assertEquals(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS, filter);
    }

    @Test
    public void testNonYouTubeReturnsNullWhenUnset() {
        final String filter = NewPipeSettings.getSearchContentFilter(
                context, prefs, ServiceList.SoundCloud.getServiceId());
        assertNull(filter);
    }

    @Test
    public void testPersistedFilterIsIsolatedPerServiceId() {
        final int ytId = ServiceList.YouTube.getServiceId();
        final int scId = ServiceList.SoundCloud.getServiceId();

        NewPipeSettings.setSearchContentFilter(
                context, prefs, ytId, YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS);
        NewPipeSettings.setSearchContentFilter(context, prefs, scId, "tracks");

        assertEquals(YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS,
                NewPipeSettings.getSearchContentFilter(context, prefs, ytId));
        assertEquals("tracks",
                NewPipeSettings.getSearchContentFilter(context, prefs, scId));
    }

    @Test
    public void testYouTubeUsesConfiguredDefaultWhenNoPerServiceOverride() {
        backingMap.put("default_youtube_search_filter", YoutubeSearchQueryHandlerFactory.VIDEOS);

        final String filter = NewPipeSettings.getSearchContentFilter(
                context, prefs, ServiceList.YouTube.getServiceId());
        assertEquals(YoutubeSearchQueryHandlerFactory.VIDEOS, filter);
    }
}
