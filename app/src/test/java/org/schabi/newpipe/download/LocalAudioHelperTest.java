package org.schabi.newpipe.download;

import org.junit.Test;
import org.mockito.Mockito;
import org.schabi.newpipe.streams.io.StoredFileHelper;

import us.shandian.giga.get.DownloadMission;
import us.shandian.giga.get.FinishedMission;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.when;

public class LocalAudioHelperTest {

    private static FinishedMission makeFinishedMission(final char kind, final String fileName) {
        final StoredFileHelper storage = Mockito.mock(StoredFileHelper.class);
        when(storage.getName()).thenReturn(fileName);
        final FinishedMission mission = new FinishedMission();
        mission.kind = kind;
        mission.storage = storage;
        return mission;
    }

    @Test
    public void stripFileExtensionHandlesCommonAndEdgeNames() {
        assertEquals("Song Title", LocalAudioHelper.stripFileExtension("Song Title.opus"));
        assertEquals("Dr. Dre - Track", LocalAudioHelper.stripFileExtension("Dr. Dre - Track.m4a"));
        assertEquals("NoExtension", LocalAudioHelper.stripFileExtension("NoExtension"));
        assertEquals(".hidden", LocalAudioHelper.stripFileExtension(".hidden"));
        assertEquals("", LocalAudioHelper.stripFileExtension(null));
    }

    @Test
    public void classifiesAudioVideoSubtitleAndPendingMissions() {
        final FinishedMission audioKind = makeFinishedMission('a', "song.opus");
        final FinishedMission audioExt = makeFinishedMission('?', "track.m4a");
        final FinishedMission videoKind = makeFinishedMission('v', "clip.mp4");
        final FinishedMission subtitleKind = makeFinishedMission('s', "captions.srt");
        final FinishedMission unknownKind = makeFinishedMission('?', "notes.txt");

        assertTrue(LocalAudioHelper.isAudioMission(audioKind));
        assertTrue(LocalAudioHelper.isPlayableAsAudio(audioKind));

        assertTrue(LocalAudioHelper.isAudioMission(audioExt));
        assertTrue(LocalAudioHelper.isPlayableAsAudio(audioExt));

        assertFalse(LocalAudioHelper.isAudioMission(videoKind));
        assertTrue(LocalAudioHelper.isPlayableAsAudio(videoKind));

        assertFalse(LocalAudioHelper.isAudioMission(subtitleKind));
        assertFalse(LocalAudioHelper.isPlayableAsAudio(subtitleKind));

        assertFalse(LocalAudioHelper.isAudioMission(unknownKind));
        assertFalse(LocalAudioHelper.isPlayableAsAudio(unknownKind));

        final DownloadMission pending = Mockito.mock(DownloadMission.class);
        pending.kind = 'a';
        assertFalse(LocalAudioHelper.isAudioMission(pending));
        assertFalse(LocalAudioHelper.isPlayableAsAudio(pending));
        assertFalse(LocalAudioHelper.isAudioMission(null));
    }
}
