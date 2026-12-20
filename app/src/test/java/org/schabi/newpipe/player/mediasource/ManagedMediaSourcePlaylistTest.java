package org.schabi.newpipe.player.mediasource;

import android.net.Uri;

import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.source.MediaSource;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.schabi.newpipe.player.mediaitem.MediaItemTag;
import org.schabi.newpipe.player.mediaitem.PlaceholderTag;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class ManagedMediaSourcePlaylistTest {
    private static MockedStatic<Uri> uriMock;

    @BeforeClass
    public static void setUpClass() {
        uriMock = Mockito.mockStatic(Uri.class);
        uriMock.when(() -> Uri.parse(anyString())).thenReturn(mock(Uri.class));
    }

    @AfterClass
    public static void tearDownClass() {
        if (uriMock != null) {
            uriMock.close();
        }
    }

    private static LoadedMediaSource makeLoadedSource(final PlayQueueItem item) {
        final MediaSource child = mock(MediaSource.class);
        final MediaItemTag tag = PlaceholderTag.EMPTY;
        when(child.getMediaItem()).thenReturn(MediaItem.EMPTY);
        return new LoadedMediaSource(child, tag, item, Long.MAX_VALUE);
    }

    @Test
    public void resizeAroundCurrentPreservesPlayingSourceIdentity() {
        final ManagedMediaSourcePlaylist playlist = new ManagedMediaSourcePlaylist();
        final PlayQueueItem playingItem = mock(PlayQueueItem.class);
        final LoadedMediaSource playingSource = makeLoadedSource(playingItem);

        for (int i = 0; i < 10; i++) {
            if (i == 4) {
                playlist.append(playingSource);
            } else {
                playlist.expand();
            }
        }
        assertEquals(10, playlist.size());
        assertSame(playingSource, playlist.get(4));

        // Simulate bulk removal: 2 items removed before current, 3 removed after current
        playlist.resizeAroundCurrent(4, 2, 5);

        assertEquals(5, playlist.size());
        assertSame(playingSource, playlist.get(2));
        assertSame(PlaceholderMediaSource.COPY, playlist.get(0));
        assertSame(PlaceholderMediaSource.COPY, playlist.get(4));
    }

    @Test
    public void resizeAroundCurrentRemovePlayedAndRemoveAllExceptCurrent() {
        final ManagedMediaSourcePlaylist playlist = new ManagedMediaSourcePlaylist();
        final PlayQueueItem playingItem = mock(PlayQueueItem.class);
        final LoadedMediaSource playingSource = makeLoadedSource(playingItem);

        for (int i = 0; i < 6; i++) {
            if (i == 3) {
                playlist.append(playingSource);
            } else {
                playlist.expand();
            }
        }

        // removePlayed: oldIndex=3 -> newIndex=0, newSize=3
        playlist.resizeAroundCurrent(3, 0, 3);
        assertEquals(3, playlist.size());
        assertSame(playingSource, playlist.get(0));

        // removeAllExceptCurrent: oldIndex=0 -> newIndex=0, newSize=1
        playlist.resizeAroundCurrent(0, 0, 1);
        assertEquals(1, playlist.size());
        assertSame(playingSource, playlist.get(0));
    }

    @Test
    public void insertPlaceholdersPreservesPlayingAndShiftsFollowingSources() {
        final ManagedMediaSourcePlaylist playlist = new ManagedMediaSourcePlaylist();
        final PlayQueueItem playingItem = mock(PlayQueueItem.class);
        final PlayQueueItem nextItem = mock(PlayQueueItem.class);
        final LoadedMediaSource playingSource = makeLoadedSource(playingItem);
        final LoadedMediaSource nextSource = makeLoadedSource(nextItem);

        playlist.expand();
        playlist.append(playingSource);
        playlist.append(nextSource);
        assertEquals(3, playlist.size());

        // Simulate bulk enqueueNext of 4 tracks after index 1
        playlist.insertPlaceholders(2, 4);

        assertEquals(7, playlist.size());
        assertSame(playingSource, playlist.get(1));
        assertSame(PlaceholderMediaSource.COPY, playlist.get(2));
        assertSame(PlaceholderMediaSource.COPY, playlist.get(5));
        assertSame(nextSource, playlist.get(6));
        assertNotSame(playingSource, playlist.get(2));
    }

    @Test
    public void moveToSameIndexIsNoOpPreservingIdentity() {
        final ManagedMediaSourcePlaylist playlist = new ManagedMediaSourcePlaylist();
        final LoadedMediaSource playingSource = makeLoadedSource(mock(PlayQueueItem.class));
        playlist.expand();
        playlist.append(playingSource);
        playlist.expand();

        playlist.move(1, 1);
        assertEquals(3, playlist.size());
        assertSame(playingSource, playlist.get(1));
    }
}
