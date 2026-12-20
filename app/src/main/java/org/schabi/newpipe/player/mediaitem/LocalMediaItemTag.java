package org.schabi.newpipe.player.mediaitem;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;
import org.schabi.newpipe.util.Constants;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * {@link MediaItemTag} implementation for local audio files played from device storage.
 * Does not hold a {@link org.schabi.newpipe.extractor.stream.StreamInfo}, ensuring watch history
 * and remote stream state persistence are skipped.
 */
public final class LocalMediaItemTag implements MediaItemTag {
    @NonNull
    private final String title;
    @NonNull
    private final String uploaderName;
    private final long durationSeconds;
    @NonNull
    private final String streamUrl;
    @Nullable
    private final Object extras;

    private LocalMediaItemTag(@NonNull final String title,
                              @NonNull final String uploaderName,
                              final long durationSeconds,
                              @NonNull final String streamUrl,
                              @Nullable final Object extras) {
        this.title = title;
        this.uploaderName = uploaderName;
        this.durationSeconds = durationSeconds;
        this.streamUrl = streamUrl;
        this.extras = extras;
    }

    @NonNull
    public static LocalMediaItemTag of(@NonNull final String title,
                                       @Nullable final String uploaderName,
                                       final long durationSeconds,
                                       @NonNull final String localUri) {
        return new LocalMediaItemTag(
                title,
                uploaderName != null ? uploaderName : "",
                durationSeconds,
                localUri,
                null);
    }

    @NonNull
    public static LocalMediaItemTag of(@NonNull final PlayQueueItem item) {
        return of(item.getTitle(), item.getUploader(), item.getDuration(), item.getUrl());
    }

    @Override
    public List<Exception> getErrors() {
        return Collections.emptyList();
    }

    @Override
    public int getServiceId() {
        return Constants.NO_SERVICE_ID;
    }

    @Override
    public String getTitle() {
        return title;
    }

    @Override
    public String getUploaderName() {
        return uploaderName;
    }

    @Override
    public long getDurationSeconds() {
        return durationSeconds;
    }

    @Override
    public String getStreamUrl() {
        return streamUrl;
    }

    @Nullable
    @Override
    public String getThumbnailUrl() {
        return null;
    }

    @Override
    public String getUploaderUrl() {
        return "";
    }

    @Override
    public StreamType getStreamType() {
        return StreamType.AUDIO_STREAM;
    }

    @Override
    public <T> Optional<T> getMaybeExtras(@NonNull final Class<T> type) {
        return Optional.ofNullable(extras)
                .filter(type::isInstance)
                .map(type::cast);
    }

    @Override
    public <T> LocalMediaItemTag withExtras(@NonNull final T extra) {
        return new LocalMediaItemTag(title, uploaderName, durationSeconds, streamUrl, extra);
    }
}
