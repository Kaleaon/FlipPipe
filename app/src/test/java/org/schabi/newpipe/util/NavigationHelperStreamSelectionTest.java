package org.schabi.newpipe.util;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import org.junit.Test;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.util.NavigationHelper.StreamOpenAction;
import org.schabi.newpipe.util.NavigationHelper.StreamOpenDispatcher;

import java.util.function.Consumer;

public class NavigationHelperStreamSelectionTest {
    private static final String BACKGROUND_KEY = "background_player";
    private static final String SHOW_INFO_KEY = "show_info";
    private static final String VIDEO_KEY = "video_player";
    private static final String POPUP_KEY = "popup_player";
    private static final String ENQUEUE_KEY = "enqueue";
    private static final String ALWAYS_ASK_KEY = "always_ask_player";
    private static final String DOWNLOAD_KEY = "download";
    private static final String ADD_TO_PLAYLIST_KEY = "add_to_playlist";

    private StreamOpenAction resolve(final String actionKey) {
        return NavigationHelper.resolveStreamOpenAction(
                actionKey,
                BACKGROUND_KEY,
                SHOW_INFO_KEY,
                VIDEO_KEY,
                POPUP_KEY,
                ENQUEUE_KEY,
                ALWAYS_ASK_KEY);
    }

    @Test
    public void resolveStreamOpenActionMapsSupportedAndFallbackKeys() {
        assertEquals(StreamOpenAction.BACKGROUND_PLAYER, resolve(null));
        assertEquals(StreamOpenAction.BACKGROUND_PLAYER, resolve(BACKGROUND_KEY));
        assertEquals(StreamOpenAction.VIDEO_DETAIL, resolve(SHOW_INFO_KEY));
        assertEquals(StreamOpenAction.VIDEO_DETAIL, resolve(VIDEO_KEY));
        assertEquals(StreamOpenAction.POPUP_PLAYER, resolve(POPUP_KEY));
        assertEquals(StreamOpenAction.ENQUEUE, resolve(ENQUEUE_KEY));
        assertEquals(StreamOpenAction.ALWAYS_ASK, resolve(ALWAYS_ASK_KEY));
        assertEquals(StreamOpenAction.ALWAYS_ASK, resolve(DOWNLOAD_KEY));
        assertEquals(StreamOpenAction.ALWAYS_ASK, resolve(ADD_TO_PLAYLIST_KEY));
        assertEquals(StreamOpenAction.ALWAYS_ASK, resolve("unknown_key"));
    }

    @Test
    public void dispatchBackgroundWithPlayQueuePlaysDirectlyWithoutSparseFetch() {
        final PlayQueue playlistQueue = mock(PlayQueue.class);
        final StreamOpenDispatcher dispatcher = mock(StreamOpenDispatcher.class);

        NavigationHelper.dispatchStreamOpenAction(
                StreamOpenAction.BACKGROUND_PLAYER, playlistQueue, true, dispatcher);

        verify(dispatcher).playBackground(playlistQueue);
        verifyNoMoreInteractions(dispatcher);
    }

    @Test
    public void dispatchBackgroundWithoutPlayQueueFetchesIfSparseThenPlaysBackground() {
        final PlayQueue fetchedQueue = mock(PlayQueue.class);
        final StreamOpenDispatcher dispatcher = mock(StreamOpenDispatcher.class);
        doAnswer(invocation -> {
            final Consumer<PlayQueue> callback = invocation.getArgument(0);
            callback.accept(fetchedQueue);
            return null;
        }).when(dispatcher).fetchIfSparse(any());

        NavigationHelper.dispatchStreamOpenAction(
                StreamOpenAction.BACKGROUND_PLAYER, null, true, dispatcher);

        verify(dispatcher).fetchIfSparse(any());
        verify(dispatcher).playBackground(fetchedQueue);
        verifyNoMoreInteractions(dispatcher);
    }

    @Test
    public void dispatchVideoDetailOpensVideoDetail() {
        final StreamOpenDispatcher dispatcher = mock(StreamOpenDispatcher.class);

        NavigationHelper.dispatchStreamOpenAction(
                StreamOpenAction.VIDEO_DETAIL, null, true, dispatcher);

        verify(dispatcher).openVideoDetail();
        verifyNoMoreInteractions(dispatcher);
    }

    @Test
    public void dispatchPopupWithPlayQueuePlaysPopupDirectly() {
        final PlayQueue playlistQueue = mock(PlayQueue.class);
        final StreamOpenDispatcher dispatcher = mock(StreamOpenDispatcher.class);

        NavigationHelper.dispatchStreamOpenAction(
                StreamOpenAction.POPUP_PLAYER, playlistQueue, true, dispatcher);

        verify(dispatcher).playPopup(playlistQueue);
        verifyNoMoreInteractions(dispatcher);
    }

    @Test
    public void dispatchPopupWithoutPlayQueueFetchesIfSparseThenPlaysPopup() {
        final PlayQueue fetchedQueue = mock(PlayQueue.class);
        final StreamOpenDispatcher dispatcher = mock(StreamOpenDispatcher.class);
        doAnswer(invocation -> {
            final Consumer<PlayQueue> callback = invocation.getArgument(0);
            callback.accept(fetchedQueue);
            return null;
        }).when(dispatcher).fetchIfSparse(any());

        NavigationHelper.dispatchStreamOpenAction(
                StreamOpenAction.POPUP_PLAYER, null, true, dispatcher);

        verify(dispatcher).fetchIfSparse(any());
        verify(dispatcher).playPopup(fetchedQueue);
        verifyNoMoreInteractions(dispatcher);
    }

    @Test
    public void dispatchEnqueueWithPlayQueueEnqueuesDirectly() {
        final PlayQueue playlistQueue = mock(PlayQueue.class);
        final StreamOpenDispatcher dispatcher = mock(StreamOpenDispatcher.class);

        NavigationHelper.dispatchStreamOpenAction(
                StreamOpenAction.ENQUEUE, playlistQueue, true, dispatcher);

        verify(dispatcher).enqueue(playlistQueue);
        verifyNoMoreInteractions(dispatcher);
    }

    @Test
    public void dispatchEnqueueWithoutPlayQueueFetchesIfSparseThenEnqueues() {
        final PlayQueue fetchedQueue = mock(PlayQueue.class);
        final StreamOpenDispatcher dispatcher = mock(StreamOpenDispatcher.class);
        doAnswer(invocation -> {
            final Consumer<PlayQueue> callback = invocation.getArgument(0);
            callback.accept(fetchedQueue);
            return null;
        }).when(dispatcher).fetchIfSparse(any());

        NavigationHelper.dispatchStreamOpenAction(
                StreamOpenAction.ENQUEUE, null, true, dispatcher);

        verify(dispatcher).fetchIfSparse(any());
        verify(dispatcher).enqueue(fetchedQueue);
        verifyNoMoreInteractions(dispatcher);
    }

    @Test
    public void dispatchAlwaysAskShowsInfoItemDialogWhenAvailable() {
        final StreamOpenDispatcher dispatcher = mock(StreamOpenDispatcher.class);

        NavigationHelper.dispatchStreamOpenAction(
                StreamOpenAction.ALWAYS_ASK, null, true, dispatcher);

        verify(dispatcher).showInfoItemDialog();
        verifyNoMoreInteractions(dispatcher);
    }

    @Test
    public void dispatchAlwaysAskFallsBackToVideoDetailWhenNoDialogCallback() {
        final StreamOpenDispatcher dispatcher = mock(StreamOpenDispatcher.class);

        NavigationHelper.dispatchStreamOpenAction(
                StreamOpenAction.ALWAYS_ASK, null, false, dispatcher);

        verify(dispatcher).openVideoDetail();
        verifyNoMoreInteractions(dispatcher);
    }
}
