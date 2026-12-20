package us.shandian.giga.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class UtilityFileTypeTest {

    @Test
    public void audioKindAndExtensionsReturnMusic() {
        assertEquals(Utility.FileType.MUSIC, Utility.getFileType('a', "unknown.bin"));
        assertEquals(Utility.FileType.MUSIC, Utility.getFileType('?', "song.m4a"));
        assertEquals(Utility.FileType.MUSIC, Utility.getFileType('?', "song.opus"));
        assertEquals(Utility.FileType.MUSIC, Utility.getFileType('?', "song.ogg"));
        assertEquals(Utility.FileType.MUSIC, Utility.getFileType('?', "song.mp3"));
        assertEquals(Utility.FileType.MUSIC, Utility.getFileType('?', "SONG.OGG"));
    }

    @Test
    public void nonAudioFilesKeepExistingTypes() {
        assertEquals(Utility.FileType.VIDEO, Utility.getFileType('v', "movie.mp4"));
        assertEquals(Utility.FileType.VIDEO, Utility.getFileType('?', "movie.webm"));
        assertEquals(Utility.FileType.SUBTITLE, Utility.getFileType('s', "captions.srt"));
        assertEquals(Utility.FileType.UNKNOWN, Utility.getFileType('?', null));
    }
}
