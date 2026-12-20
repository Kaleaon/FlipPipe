package org.schabi.newpipe.player.playqueue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.util.ExtractorHelper;

import java.io.Serializable;
import java.util.List;

import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class PlayQueueItem implements Serializable {
    public static final long RECOVERY_UNSET = Long.MIN_VALUE;
    private static final String EMPTY_STRING = "";

    @NonNull
    private final String title;
    @NonNull
    private final String url;
    private final int serviceId;
    private final long duration;
    @NonNull
    private final List<Image> thumbnails;
    @NonNull
    private final String uploader;
    private final String uploaderUrl;
    @NonNull
    private final StreamType streamType;

    private boolean isAutoQueued;

    private long recoveryPosition;
    private Throwable error;

    public PlayQueueItem(@NonNull final StreamInfo info) {
        this(info.getName(), info.getUrl(), info.getServiceId(), info.getDuration(),
                info.getThumbnails(), info.getUploaderName(),
                info.getUploaderUrl(), info.getStreamType());

        if (info.getStartPosition() > 0) {
            setRecoveryPosition(info.getStartPosition() * 1000);
        }
    }

    PlayQueueItem(@NonNull final StreamInfoItem item) {
        this(item.getName(), item.getUrl(), item.getServiceId(), item.getDuration(),
                item.getThumbnails(), item.getUploaderName(),
                item.getUploaderUrl(), item.getStreamType());
    }

    @SuppressWarnings("ParameterNumber")
    static PlayQueueItem fromSnapshot(@Nullable final String name, @Nullable final String url,
                                      final int serviceId, final long duration,
                                      @NonNull final List<Image> thumbnails,
                                      @Nullable final String uploader,
                                      @Nullable final String uploaderUrl,
                                      @NonNull final StreamType streamType) {
        return new PlayQueueItem(name, url, serviceId, duration,
                thumbnails, uploader, uploaderUrl, streamType);
    }

    @SuppressWarnings("ParameterNumber")
    private PlayQueueItem(@Nullable final String name, @Nullable final String url,
                          final int serviceId, final long duration,
                          final List<Image> thumbnails, @Nullable final String uploader,
                          final String uploaderUrl, @NonNull final StreamType streamType) {
        this.title = name != null ? name : EMPTY_STRING;
        this.url = url != null ? url : EMPTY_STRING;
        this.serviceId = serviceId;
        this.duration = duration;
        this.thumbnails = thumbnails;
        this.uploader = uploader != null ? uploader : EMPTY_STRING;
        this.uploaderUrl = uploaderUrl;
        this.streamType = streamType;

        this.recoveryPosition = RECOVERY_UNSET;
    }

    /**
     * Reconstructs a {@link PlayQueueItem} from persisted snapshot fields.
     *
     * @param name             the stream title
     * @param url              the stream URL
     * @param serviceId        the streaming service ID
     * @param duration         the stream duration in seconds
     * @param thumbnails       the stream thumbnails
     * @param uploader         the uploader name
     * @param uploaderUrl      the uploader URL
     * @param streamType       the stream type
     * @param isAutoQueued     whether the item was auto-queued
     * @param recoveryPosition the saved playback recovery position in milliseconds
     * @return the reconstructed {@link PlayQueueItem}
     */
    @SuppressWarnings("ParameterNumber")
    @NonNull
    public static PlayQueueItem fromSnapshot(
            @Nullable final String name,
            @Nullable final String url,
            final int serviceId,
            final long duration,
            @NonNull final List<Image> thumbnails,
            @Nullable final String uploader,
            @Nullable final String uploaderUrl,
            @NonNull final StreamType streamType,
            final boolean isAutoQueued,
            final long recoveryPosition) {
        final PlayQueueItem item = new PlayQueueItem(
                name, url, serviceId, duration, thumbnails, uploader, uploaderUrl, streamType);
        item.setAutoQueued(isAutoQueued);
        item.setRecoveryPosition(recoveryPosition);
        return item;
    }

    /**
     * A fresh copy of this item for queueing the same stream again.
     * FlipPipe: the copy carries no recovery position, error, or
     * auto-queued flag, so it plays from the start like a newly
     * enqueued track and is not dropped as an auto-queued tail.
     *
     * @return the copy
     */
    @NonNull
    public PlayQueueItem copy() {
        return new PlayQueueItem(title, url, serviceId, duration,
                thumbnails, uploader, uploaderUrl, streamType);
    }

    @NonNull
    /*package-private*/ PlayQueueItem snapshotCopy() {
        final PlayQueueItem copy = new PlayQueueItem(title, url, serviceId, duration,
                thumbnails, uploader, uploaderUrl, streamType);
        copy.isAutoQueued = isAutoQueued;
        copy.recoveryPosition = recoveryPosition;
        copy.error = error;
        return copy;
    }

    /** Whether these two items should be treated as the same stream
     * for the sake of keeping the same player running when e.g. jumping between timestamps.
     *
     * @param other the {@link PlayQueueItem} to compare against.
     * @return whether the two items are the same so the stream can be re-used.
     */
    public boolean isSameItem(@Nullable final PlayQueueItem other) {
        if (other == null) {
            return false;
        }
        // We assume that the same service & URL uniquely determines
        // that we can keep the same stream running.
        return serviceId == other.serviceId
                && url.equals(other.url);
    }

    @NonNull
    public String getTitle() {
        return title;
    }

    @NonNull
    public String getUrl() {
        return url;
    }

    public int getServiceId() {
        return serviceId;
    }

    public long getDuration() {
        return duration;
    }

    @NonNull
    public List<Image> getThumbnails() {
        return thumbnails;
    }

    @NonNull
    public String getUploader() {
        return uploader;
    }

    public String getUploaderUrl() {
        return uploaderUrl;
    }

    @NonNull
    public StreamType getStreamType() {
        return streamType;
    }

    public long getRecoveryPosition() {
        return recoveryPosition;
    }

    /*package-private*/ void setRecoveryPosition(final long recoveryPosition) {
        this.recoveryPosition = recoveryPosition;
    }

    @Nullable
    public Throwable getError() {
        return error;
    }

    @NonNull
    public Single<StreamInfo> getStream() {
        return ExtractorHelper.getStreamInfo(this.serviceId, this.url, false)
                .subscribeOn(Schedulers.io())
                .doOnError(throwable -> error = throwable);
    }

    public boolean isAutoQueued() {
        return isAutoQueued;
    }

    ////////////////////////////////////////////////////////////////////////////
    // Item States, keep external access out
    ////////////////////////////////////////////////////////////////////////////

    public void setAutoQueued(final boolean autoQueued) {
        isAutoQueued = autoQueued;
    }
}
