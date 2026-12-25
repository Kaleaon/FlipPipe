package org.schabi.newpipe.player.playqueue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.util.Constants;
import org.schabi.newpipe.util.ExtractorHelper;

import java.io.Serializable;
import java.util.Collections;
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
    private final boolean local;

    private boolean isAutoQueued;

    private long recoveryPosition;
    private Throwable error;

    public PlayQueueItem(@NonNull final StreamInfo info) {
        this(info.getName(), info.getUrl(), info.getServiceId(), info.getDuration(),
                info.getThumbnails(), info.getUploaderName(),
                info.getUploaderUrl(), info.getStreamType(), false);

        if (info.getStartPosition() > 0) {
            setRecoveryPosition(info.getStartPosition() * 1000);
        }
    }

    PlayQueueItem(@NonNull final StreamInfoItem item) {
        this(item.getName(), item.getUrl(), item.getServiceId(), item.getDuration(),
                item.getThumbnails(), item.getUploaderName(),
                item.getUploaderUrl(), item.getStreamType(), false);
    }

    /**
     * Create a queue item backed by a local downloaded audio URI
     * ({@code file://} or SAF {@code content://}) that resolves without
     * network requests.
     *
     * @param title           display title of the track
     * @param uri             local file or content URI string
     * @param durationSeconds duration in seconds, or {@code <= 0} if unknown
     * @param artist          optional artist metadata
     * @return a local {@link PlayQueueItem}
     */
    @NonNull
    public static PlayQueueItem createLocal(@NonNull final String title,
                                            @NonNull final String uri,
                                            final long durationSeconds,
                                            @Nullable final String artist) {
        return new PlayQueueItem(title, uri, Constants.NO_SERVICE_ID, durationSeconds,
                Collections.emptyList(), artist, EMPTY_STRING, StreamType.AUDIO_STREAM, true);
    }

    /**
     * Creates a {@link PlayQueueItem} representing a local audio file on device storage.
     *
     * @param localUri storage URI ({@code file://} or {@code content://})
     * @param filename file name used to derive the display title
     * @return a local audio {@link PlayQueueItem}
     */
    @NonNull
    public static PlayQueueItem fromLocalAudio(@NonNull final String localUri,
                                               @Nullable final String filename) {
        return fromLocalAudio(localUri, filename, EMPTY_STRING, 0);
    }

    /**
     * Creates a {@link PlayQueueItem} representing a local audio file on device storage
     * with optional uploader/artist and duration metadata.
     *
     * @param localUri storage URI ({@code file://} or {@code content://})
     * @param filename file name used to derive the display title
     * @param uploader optional artist or uploader name
     * @param duration duration in seconds, or 0 if unknown
     * @return a local audio {@link PlayQueueItem}
     */
    @NonNull
    public static PlayQueueItem fromLocalAudio(@NonNull final String localUri,
                                               @Nullable final String filename,
                                               @Nullable final String uploader,
                                               final long duration) {
        return new PlayQueueItem(
                deriveLocalTitle(filename),
                localUri,
                Constants.NO_SERVICE_ID,
                duration,
                Collections.emptyList(),
                uploader,
                EMPTY_STRING,
                StreamType.AUDIO_STREAM,
                true);
    }

    @NonNull
    public static String deriveLocalTitle(@Nullable final String filename) {
        if (filename == null || filename.isEmpty()) {
            return EMPTY_STRING;
        }
        final int dotIndex = filename.lastIndexOf('.');
        if (dotIndex > 0) {
            return filename.substring(0, dotIndex);
        }
        return filename;
    }

    @SuppressWarnings("ParameterNumber")
    static PlayQueueItem fromSnapshot(@Nullable final String name, @Nullable final String url,
                                      final int serviceId, final long duration,
                                      @NonNull final List<Image> thumbnails,
                                      @Nullable final String uploader,
                                      @Nullable final String uploaderUrl,
                                      @NonNull final StreamType streamType) {
        return fromSnapshot(name, url, serviceId, duration,
                thumbnails, uploader, uploaderUrl, streamType, false);
    }

    @SuppressWarnings("ParameterNumber")
    static PlayQueueItem fromSnapshot(@Nullable final String name, @Nullable final String url,
                                      final int serviceId, final long duration,
                                      @NonNull final List<Image> thumbnails,
                                      @Nullable final String uploader,
                                      @Nullable final String uploaderUrl,
                                      @NonNull final StreamType streamType,
                                      final boolean local) {
        return new PlayQueueItem(name, url, serviceId, duration,
                thumbnails, uploader, uploaderUrl, streamType, local);
    }

    @SuppressWarnings("ParameterNumber")
    private PlayQueueItem(@Nullable final String name, @Nullable final String url,
                          final int serviceId, final long duration,
                          final List<Image> thumbnails, @Nullable final String uploader,
                          final String uploaderUrl, @NonNull final StreamType streamType,
                          final boolean local) {
        this.title = name != null ? name : EMPTY_STRING;
        this.url = url != null ? url : EMPTY_STRING;
        this.serviceId = serviceId;
        this.duration = duration;
        this.thumbnails = thumbnails;
        this.uploader = uploader != null ? uploader : EMPTY_STRING;
        this.uploaderUrl = uploaderUrl;
        this.streamType = streamType;
        this.local = local;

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
                name, url, serviceId, duration, thumbnails, uploader, uploaderUrl, streamType,
                false);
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
                thumbnails, uploader, uploaderUrl, streamType, local);
    }

    @NonNull
    /*package-private*/ PlayQueueItem snapshotCopy() {
        final PlayQueueItem copy = new PlayQueueItem(title, url, serviceId, duration,
                thumbnails, uploader, uploaderUrl, streamType, local);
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
                && local == other.local
                && url.equals(other.url);
    }

    public boolean isLocal() {
        return local;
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

    /*package-private*/ void setError(@Nullable final Throwable error) {
        this.error = error;
    }

    @NonNull
    public Single<StreamInfo> getStream() {
        if (local) {
            return Single.fromCallable(this::toLocalStreamInfo)
                    .subscribeOn(Schedulers.io())
                    // FlipPipe: a track that loads after an earlier
                    // failure is no longer failed, so clear the stale
                    // error the queue clean-up keys on.
                    .doOnSuccess(info -> error = null)
                    .doOnError(throwable -> error = throwable);
        }
        return ExtractorHelper.getStreamInfo(this.serviceId, this.url, false)
                .subscribeOn(Schedulers.io())
                .doOnSuccess(info -> error = null)
                .doOnError(throwable -> error = throwable);
    }

    @NonNull
    private StreamInfo toLocalStreamInfo() {
        final StreamInfo info = new StreamInfo(
                serviceId, url, url, streamType, url, title, 0);
        info.setDuration(duration);
        info.setUploaderName(uploader);
        info.setUploaderUrl(uploaderUrl != null ? uploaderUrl : EMPTY_STRING);
        info.setThumbnails(Collections.emptyList());
        info.setRelatedItems(Collections.emptyList());
        info.setStreamSegments(Collections.emptyList());
        info.setAudioStreams(Collections.emptyList());
        info.setVideoStreams(Collections.emptyList());
        info.setVideoOnlyStreams(Collections.emptyList());
        return info;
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
