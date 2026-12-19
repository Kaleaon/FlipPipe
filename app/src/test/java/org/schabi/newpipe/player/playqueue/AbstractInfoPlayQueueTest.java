package org.schabi.newpipe.player.playqueue;

import org.junit.Test;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.util.Collections;
import java.util.List;

import io.reactivex.rxjava3.core.SingleObserver;
import io.reactivex.rxjava3.disposables.Disposable;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class AbstractInfoPlayQueueTest {

    private static final int SERVICE_ID = 0;
    private static final String PLAYLIST_URL = "https://example.com/playlist?list=123";
    private static final String CHANNEL_TAB_URL = "https://example.com/channel/videos";
    private static final String NEXT_PAGE_URL = "https://example.com/next-page-3";

    private static StreamInfoItem makeStreamItem(final String url, final String title) {
        return new StreamInfoItem(SERVICE_ID, url, title, StreamType.VIDEO_STREAM);
    }

    private static ListLinkHandler makeChannelTabLinkHandler() {
        return new ListLinkHandler(
                CHANNEL_TAB_URL,
                CHANNEL_TAB_URL,
                "channel-id",
                Collections.emptyList(),
                null
        );
    }

    @Test
    public void playlistQueueWithValidNextPageIsNotCompleteAndRetainsCursor() {
        final Page page3 = new Page(NEXT_PAGE_URL);
        final List<StreamInfoItem> loadedStreams = List.of(
                makeStreamItem("https://example.com/v1", "Track 1"),
                makeStreamItem("https://example.com/v2", "Track 2")
        );

        final PlaylistPlayQueue queue = new PlaylistPlayQueue(
                SERVICE_ID, PLAYLIST_URL, page3, loadedStreams, 0);

        assertFalse(queue.isInitial);
        assertFalse(queue.isComplete());
        assertSame(page3, queue.nextPage);
        assertEquals(2, queue.size());

        final Disposable disposable = Disposable.empty();
        queue.getNextPageObserver().onSubscribe(disposable);
        assertFalse(disposable.isDisposed());
        queue.dispose();
    }

    @Test
    public void playlistQueueWithNullNextPageAndLoadedItemsIsCompleteAndSkipsNextFetch() {
        final List<StreamInfoItem> loadedStreams = List.of(
                makeStreamItem("https://example.com/v1", "Track 1"),
                makeStreamItem("https://example.com/v2", "Track 2")
        );

        final PlaylistPlayQueue queue = new PlaylistPlayQueue(
                SERVICE_ID, PLAYLIST_URL, null, loadedStreams, 0);

        assertFalse(queue.isInitial);
        assertTrue(queue.isComplete());
        assertNull(queue.nextPage);
        assertEquals(2, queue.size());

        final Disposable nextPageDisposable = Disposable.empty();
        queue.getNextPageObserver().onSubscribe(nextPageDisposable);
        assertTrue(nextPageDisposable.isDisposed());

        final Disposable headDisposable = Disposable.empty();
        queue.getHeadListObserver().onSubscribe(headDisposable);
        assertTrue(headDisposable.isDisposed());
    }

    @Test
    public void playlistQueueWithInvalidNextPageAndLoadedItemsIsComplete() {
        final Page invalidPage = new Page("");
        final List<StreamInfoItem> loadedStreams = List.of(
                makeStreamItem("https://example.com/v1", "Track 1")
        );

        final PlaylistPlayQueue queue = new PlaylistPlayQueue(
                SERVICE_ID, PLAYLIST_URL, invalidPage, loadedStreams, 0);

        assertFalse(queue.isInitial);
        assertTrue(queue.isComplete());

        final Disposable disposable = Disposable.empty();
        queue.getNextPageObserver().onSubscribe(disposable);
        assertTrue(disposable.isDisposed());
    }

    @Test
    public void playlistQueueWithEmptyStreamsStaysInitialAndIncomplete() {
        final PlaylistPlayQueue queue = new PlaylistPlayQueue(
                SERVICE_ID, PLAYLIST_URL, null, Collections.emptyList(), 0);

        assertTrue(queue.isInitial);
        assertFalse(queue.isComplete());
        assertNull(queue.nextPage);
        assertEquals(0, queue.size());

        final Disposable headDisposable = Disposable.empty();
        queue.getHeadListObserver().onSubscribe(headDisposable);
        assertFalse(headDisposable.isDisposed());
        queue.dispose();
    }

    @Test
    public void channelTabQueueWithValidNextPageIsNotCompleteAndRetainsCursor() {
        final Page page3 = new Page(NEXT_PAGE_URL);
        final List<StreamInfoItem> loadedStreams = List.of(
                makeStreamItem("https://example.com/v1", "Video 1"),
                makeStreamItem("https://example.com/v2", "Video 2")
        );

        final ChannelTabPlayQueue queue = new ChannelTabPlayQueue(
                SERVICE_ID, makeChannelTabLinkHandler(), page3, loadedStreams, 0);

        assertFalse(queue.isInitial);
        assertFalse(queue.isComplete());
        assertSame(page3, queue.nextPage);
        assertEquals(2, queue.size());

        final Disposable disposable = Disposable.empty();
        queue.getNextPageObserver().onSubscribe(disposable);
        assertFalse(disposable.isDisposed());
        queue.dispose();
    }

    @Test
    public void channelTabQueueWithNullNextPageAndLoadedItemsIsCompleteAndSkipsNextFetch() {
        final List<StreamInfoItem> loadedStreams = List.of(
                makeStreamItem("https://example.com/v1", "Video 1"),
                makeStreamItem("https://example.com/v2", "Video 2")
        );

        final ChannelTabPlayQueue queue = new ChannelTabPlayQueue(
                SERVICE_ID, makeChannelTabLinkHandler(), null, loadedStreams, 0);

        assertFalse(queue.isInitial);
        assertTrue(queue.isComplete());
        assertNull(queue.nextPage);
        assertEquals(2, queue.size());

        final Disposable nextPageDisposable = Disposable.empty();
        queue.getNextPageObserver().onSubscribe(nextPageDisposable);
        assertTrue(nextPageDisposable.isDisposed());

        final Disposable headDisposable = Disposable.empty();
        queue.getHeadListObserver().onSubscribe(headDisposable);
        assertTrue(headDisposable.isDisposed());
    }

    @Test
    public void channelTabQueueWithInvalidNextPageAndLoadedItemsIsComplete() {
        final Page invalidPage = new Page("");
        final List<StreamInfoItem> loadedStreams = List.of(
                makeStreamItem("https://example.com/v1", "Video 1")
        );

        final ChannelTabPlayQueue queue = new ChannelTabPlayQueue(
                SERVICE_ID, makeChannelTabLinkHandler(), invalidPage, loadedStreams, 0);

        assertFalse(queue.isInitial);
        assertTrue(queue.isComplete());

        final Disposable disposable = Disposable.empty();
        queue.getNextPageObserver().onSubscribe(disposable);
        assertTrue(disposable.isDisposed());
    }

    @Test
    public void channelTabQueueWithEmptyStreamsStaysInitialAndIncomplete() {
        final ChannelTabPlayQueue queue = new ChannelTabPlayQueue(
                SERVICE_ID, makeChannelTabLinkHandler(), null, Collections.emptyList(), 0);

        assertTrue(queue.isInitial);
        assertFalse(queue.isComplete());
        assertNull(queue.nextPage);
        assertEquals(0, queue.size());

        final Disposable headDisposable = Disposable.empty();
        queue.getHeadListObserver().onSubscribe(headDisposable);
        assertFalse(headDisposable.isDisposed());
        queue.dispose();
    }

    @Test
    public void nextPageObserverMarksQueueCompleteWhenFinalPageArrives() {
        final Page page3 = new Page(NEXT_PAGE_URL);
        final List<StreamInfoItem> loadedStreams = List.of(
                makeStreamItem("https://example.com/v1", "Track 1")
        );
        final PlaylistPlayQueue queue = new PlaylistPlayQueue(
                SERVICE_ID, PLAYLIST_URL, page3, loadedStreams, 0);

        final SingleObserver<ListExtractor.InfoItemsPage<? extends InfoItem>> observer =
                queue.getNextPageObserver();
        final Disposable disposable = Disposable.empty();
        observer.onSubscribe(disposable);
        assertFalse(disposable.isDisposed());

        final ListExtractor.InfoItemsPage<StreamInfoItem> finalPage =
                new ListExtractor.InfoItemsPage<>(
                        List.of(makeStreamItem("https://example.com/v2", "Track 2")),
                        null,
                        Collections.emptyList()
                );
        observer.onSuccess(finalPage);

        assertTrue(queue.isComplete());
        assertNull(queue.nextPage);
        assertEquals(2, queue.size());
        assertTrue(disposable.isDisposed());
    }
}
