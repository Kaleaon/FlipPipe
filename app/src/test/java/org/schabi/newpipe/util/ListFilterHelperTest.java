package org.schabi.newpipe.util;

import org.junit.Test;
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry;
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry;
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ListFilterHelperTest {

    private static StreamEntity makeStream(final String title, final String uploader) {
        return new StreamEntity(
                1L, 0, "https://example.com/" + title, title,
                StreamType.VIDEO_STREAM, 120L, uploader,
                null, null, null, null, null, null);
    }

    private static PlayQueueItem makeQueueItem(final String title, final String uploader) {
        final StreamInfo info = new StreamInfo(
                0, "https://example.com/" + title, "https://example.com/" + title,
                StreamType.VIDEO_STREAM, "id-" + title, title, 0);
        info.setUploaderName(uploader);
        return new PlayQueueItem(info);
    }

    @Test
    public void normalizeQueryHandlesNullBlankAndCase() {
        assertEquals("", ListFilterHelper.normalizeQuery(null));
        assertEquals("", ListFilterHelper.normalizeQuery(""));
        assertEquals("", ListFilterHelper.normalizeQuery("   \t\n "));
        assertEquals("lo-fi beats", ListFilterHelper.normalizeQuery("  Lo-Fi Beats  "));
    }

    @Test
    public void matchesPlaylistStreamEntryByTitleAndUploader() {
        final PlaylistStreamEntry entry = new PlaylistStreamEntry(
                makeStream("Moonlight Sonata", "Beethoven Archive"), 0L, 1L, 0);

        assertTrue(ListFilterHelper.matchesLocalItem(entry, ""));
        assertTrue(ListFilterHelper.matchesLocalItem(entry, "moonlight"));
        assertTrue(ListFilterHelper.matchesLocalItem(entry, "beethoven"));
        assertTrue(ListFilterHelper.matchesLocalItem(entry, "sonata"));
        assertFalse(ListFilterHelper.matchesLocalItem(entry, "mozart"));
    }

    @Test
    public void matchesStreamStatisticsEntryByTitleAndUploader() {
        final StreamStatisticsEntry entry = new StreamStatisticsEntry(
                makeStream("Linux Kernel Talk", "Tech Conf"), 0L, 1L, OffsetDateTime.now(), 3L);

        assertTrue(ListFilterHelper.matchesLocalItem(entry, "kernel"));
        assertTrue(ListFilterHelper.matchesLocalItem(entry, "tech conf"));
        assertFalse(ListFilterHelper.matchesLocalItem(entry, "windows"));
    }

    @Test
    public void matchesPlaylistLocalItemByOrderingName() {
        final PlaylistMetadataEntry localPlaylist = new PlaylistMetadataEntry(
                1L, "Road Trip Mix", null, 0L, false, null, 12L);
        final PlaylistRemoteEntity remotePlaylist = new PlaylistRemoteEntity(
                2L, 0, "Jazz Classics", "https://example.com/jazz", null, "Jazz Radio", 0L, 20L);

        assertTrue(ListFilterHelper.matchesLocalItem(localPlaylist, "road trip"));
        assertFalse(ListFilterHelper.matchesLocalItem(localPlaylist, "jazz"));
        assertTrue(ListFilterHelper.matchesLocalItem(remotePlaylist, "classics"));
        assertFalse(ListFilterHelper.matchesLocalItem(remotePlaylist, "road"));
    }

    @Test
    public void matchesPlayQueueItemByTitleAndUploader() {
        final PlayQueueItem item = makeQueueItem("Ambient Rain", "Sleep Sounds");

        assertTrue(ListFilterHelper.matchesPlayQueueItem(item, ""));
        assertTrue(ListFilterHelper.matchesPlayQueueItem(item, "rain"));
        assertTrue(ListFilterHelper.matchesPlayQueueItem(item, "sleep"));
        assertFalse(ListFilterHelper.matchesPlayQueueItem(item, "thunder"));
    }

    @Test
    public void matchesStreamEntityByTitleAndUploader() {
        final StreamEntity stream = makeStream("Lo-Fi Rain Session", "Chillhop Music");

        assertTrue(ListFilterHelper.matchesStreamEntity(stream, ""));
        assertTrue(ListFilterHelper.matchesStreamEntity(stream, "rain"));
        assertTrue(ListFilterHelper.matchesStreamEntity(stream, "chillhop"));
        assertFalse(ListFilterHelper.matchesStreamEntity(stream, "metal"));
    }

    @Test
    public void matchesStreamInfoItemByTitleAndUploader() {
        final StreamInfoItem item = new StreamInfoItem(
                0, "https://example.com/track", "Midnight Drive",
                StreamType.AUDIO_STREAM);
        item.setUploaderName("Night Tapes");

        assertTrue(ListFilterHelper.matchesStreamInfoItem(item, ""));
        assertTrue(ListFilterHelper.matchesStreamInfoItem(item, "midnight"));
        assertTrue(ListFilterHelper.matchesStreamInfoItem(item, "night tapes"));
        assertFalse(ListFilterHelper.matchesStreamInfoItem(item, "daylight"));
    }

    @Test
    public void matchesInfoItemByNameAndStreamUploader() {
        final StreamInfoItem item = new StreamInfoItem(
                0, "https://example.com/track", "Midnight Drive",
                StreamType.AUDIO_STREAM);
        item.setUploaderName("Night Tapes");

        assertTrue(ListFilterHelper.matchesInfoItem(item, ""));
        assertTrue(ListFilterHelper.matchesInfoItem(item, "midnight"));
        assertTrue(ListFilterHelper.matchesInfoItem(item, "night tapes"));
        assertFalse(ListFilterHelper.matchesInfoItem(item, "daylight"));
    }

    @Test
    public void matchesCommentTextByBodyAndAuthor() {
        assertTrue(ListFilterHelper.matchesCommentText(
                "That bass line at midnight", "Night Tapes", ""));
        assertTrue(ListFilterHelper.matchesCommentText(
                "That bass line at midnight", "Night Tapes", "bass"));
        assertTrue(ListFilterHelper.matchesCommentText(
                "That bass line at midnight", "Night Tapes", "night tapes"));
        assertFalse(ListFilterHelper.matchesCommentText(
                "That bass line at midnight", "Night Tapes", "daylight"));
        assertFalse(ListFilterHelper.matchesCommentText(null, null, "bass"));
        assertTrue(ListFilterHelper.matchesCommentText(null, null, ""));
    }

    @Test
    public void matchesChannelNameCaseInsensitive() {
        assertTrue(ListFilterHelper.matchesChannelName("Veritasium", ""));
        assertTrue(ListFilterHelper.matchesChannelName("Veritasium", "verit"));
        assertTrue(ListFilterHelper.matchesChannelName("Veritasium", "sium"));
        assertFalse(ListFilterHelper.matchesChannelName("Veritasium", "3blue1brown"));
        assertFalse(ListFilterHelper.matchesChannelName(null, "verit"));
        assertTrue(ListFilterHelper.matchesChannelName(null, ""));
    }

    @Test
    public void matchesDownloadNameCaseInsensitive() {
        assertTrue(ListFilterHelper.matchesDownloadName("Moonlight Sonata.mp3", ""));
        assertTrue(ListFilterHelper.matchesDownloadName("Moonlight Sonata.mp3", "sonata"));
        assertTrue(ListFilterHelper.matchesDownloadName("Moonlight Sonata.mp3", ".mp3"));
        assertFalse(ListFilterHelper.matchesDownloadName("Moonlight Sonata.mp3", "mozart"));
        assertFalse(ListFilterHelper.matchesDownloadName(null, "sonata"));
        assertTrue(ListFilterHelper.matchesDownloadName(null, ""));
    }

    @Test
    public void filteringFiveHundredItemsIsFast() {
        final List<PlaylistStreamEntry> items = new ArrayList<>(500);
        for (int i = 0; i < 500; i++) {
            items.add(new PlaylistStreamEntry(
                    makeStream("Track Number " + i, "Artist " + (i % 25)), 0L, i, i));
        }

        final String query = ListFilterHelper.normalizeQuery("Artist 17");
        final long startNanos = System.nanoTime();
        int matchCount = 0;
        for (final PlaylistStreamEntry item : items) {
            if (ListFilterHelper.matchesLocalItem(item, query)) {
                matchCount++;
            }
        }
        final long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;

        assertEquals(20, matchCount);
        assertTrue("Expected filtering 500 items in < 50ms, took " + elapsedMillis + "ms",
                elapsedMillis < 50L);
    }
}
