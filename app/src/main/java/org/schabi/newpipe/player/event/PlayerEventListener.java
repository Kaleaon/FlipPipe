package org.schabi.newpipe.player.event;

import androidx.annotation.NonNull;

import com.google.android.exoplayer2.PlaybackParameters;

import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.player.mediaitem.MediaItemTag;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.sponsorblock.SponsorBlockSegment;

public interface PlayerEventListener {
    void onQueueUpdate(PlayQueue queue);
    void onPlaybackUpdate(int state, int repeatMode, boolean shuffled,
                          PlaybackParameters parameters);
    void onProgressUpdate(int currentProgress, int duration, int bufferPercent);
    void onMetadataUpdate(StreamInfo info, PlayQueue queue);
    default void onMetadataUpdate(@NonNull final MediaItemTag tag, final PlayQueue queue) { }
    default void onAudioTrackUpdate() { }
    default boolean onSponsorBlockSegmentSkipped(@NonNull final SponsorBlockSegment segment) {
        return false;
    }
    void onServiceStopped();
}
