package org.schabi.newpipe.download;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.player.playqueue.PlayQueueItem;

import us.shandian.giga.get.FinishedMission;
import us.shandian.giga.get.Mission;
import us.shandian.giga.util.Utility;

/**
 * Helpers for playing finished downloaded audio tracks inside FlipPipe's
 * internal background audio player without network requests.
 */
public final class LocalAudioHelper {
    private static final String TAG = LocalAudioHelper.class.getSimpleName();

    private LocalAudioHelper() {
    }

    /**
     * @param mission a download mission
     * @return {@code true} if the mission is a finished audio download
     */
    public static boolean isAudioMission(@Nullable final Mission mission) {
        if (!(mission instanceof FinishedMission) || mission.storage == null) {
            return false;
        }
        return Utility.getFileType(mission.kind, mission.storage.getName())
                == Utility.FileType.MUSIC;
    }

    /**
     * @param mission a download mission
     * @return {@code true} if the mission is a finished audio or video download
     *         that can be played inside the background audio player
     */
    public static boolean isPlayableAsAudio(@Nullable final Mission mission) {
        if (!(mission instanceof FinishedMission) || mission.storage == null) {
            return false;
        }
        final Utility.FileType type = Utility.getFileType(mission.kind, mission.storage.getName());
        return type == Utility.FileType.MUSIC || type == Utility.FileType.VIDEO;
    }

    /**
     * Strip a trailing file extension from a download filename for display as a track title.
     *
     * @param fileName the raw filename
     * @return filename without its final extension, or empty string if null
     */
    @NonNull
    public static String stripFileExtension(@Nullable final String fileName) {
        if (fileName == null) {
            return "";
        }
        final int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex > 0) {
            return fileName.substring(0, dotIndex);
        }
        return fileName;
    }

    /**
     * Build a local {@link PlayQueueItem} from a finished download mission, probing embedded
     * title, artist, and duration metadata from the local file or SAF URI when available.
     * Should be called off the main thread.
     *
     * @param context Android context used to open SAF {@code content://} URIs
     * @param mission the finished mission
     * @return a local {@link PlayQueueItem}
     */
    @NonNull
    public static PlayQueueItem toPlayQueueItem(@NonNull final Context context,
                                                @NonNull final Mission mission) {
        final Uri uri = mission.storage.getUri();
        final String rawName = mission.storage.getName();
        String title = stripFileExtension(rawName);
        if (TextUtils.isEmpty(title) && rawName != null) {
            title = rawName;
        }
        String artist = "";
        long durationSeconds = -1;

        final MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, uri);

            final String embeddedTitle =
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            if (!TextUtils.isEmpty(embeddedTitle)) {
                title = embeddedTitle.trim();
            }

            String embeddedArtist =
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            if (TextUtils.isEmpty(embeddedArtist)) {
                embeddedArtist =
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST);
            }
            if (!TextUtils.isEmpty(embeddedArtist)) {
                artist = embeddedArtist.trim();
            }

            final String durationStr =
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (!TextUtils.isEmpty(durationStr)) {
                final long durationMs = Long.parseLong(durationStr);
                if (durationMs > 0) {
                    durationSeconds = durationMs / 1000L;
                }
            }
        } catch (final Exception e) {
            Log.d(TAG, "Could not read local media metadata for " + uri, e);
        } finally {
            try {
                retriever.release();
            } catch (final Exception ignored) {
                // Ignore release errors on older Android implementations
            }
        }

        return PlayQueueItem.createLocal(title, uri.toString(), durationSeconds, artist);
    }
}
