/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.local.playlist

import android.app.Application
import android.util.Pair
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import java.util.Collections
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.local.history.HistoryRecordManager

class LocalPlaylistViewModel(application: Application) : AndroidViewModel(application) {
    private val playlistManager = LocalPlaylistManager(NewPipeDatabase.getInstance(application))
    private val recordManager = HistoryRecordManager(application)
    private val disposables = CompositeDisposable()

    private val _workState = MutableLiveData<WorkState>(WorkState.Idle)
    val workState: LiveData<WorkState> = _workState

    sealed class WorkState {
        object Idle : WorkState()
        object Loading : WorkState()
        data class Error(val throwable: Throwable) : WorkState()
        object Success : WorkState()
    }

    /**
     * Removes watched streams from the playlist.
     * This operation is performed in the background and survives fragment destruction
     * as it is not disposed when the ViewModel is cleared (to fix #8888).
     */
    fun removeWatchedStreams(playlistId: Long, removePartiallyWatched: Boolean) {
        _workState.value = WorkState.Loading

        val historyIdsMaybe = recordManager.getStreamHistorySortedById()
            .firstElement()
            .map { historyList ->
                historyList.map { it.streamId }
            }

        val streamsMaybe = playlistManager.getPlaylistStreams(playlistId)
            .firstElement()
            .zipWith(historyIdsMaybe) { playlist, historyStreamIds ->
                val itemsToKeep = mutableListOf<PlaylistStreamEntry>()
                val isThumbnailPermanent = playlistManager.getIsPlaylistThumbnailPermanent(playlistId)
                var thumbnailVideoRemoved = false

                val streamStates = recordManager.loadLocalStreamStateBatch(playlist).blockingGet()

                for (i in playlist.indices) {
                    val playlistItem = playlist[i]
                    val streamStateEntity = streamStates[i]
                    val indexInHistory = Collections.binarySearch(historyStreamIds, playlistItem.streamId)
                    val duration = playlistItem.toStreamInfoItem().duration

                    if (indexInHistory < 0 || streamStateEntity == null ||
                        (!removePartiallyWatched && !streamStateEntity.isFinished(duration))
                    ) {
                        itemsToKeep.add(playlistItem)
                    } else if (!isThumbnailPermanent && !thumbnailVideoRemoved &&
                        playlistManager.getPlaylistThumbnailStreamId(playlistId) ==
                        playlistItem.streamEntity.uid
                    ) {
                        thumbnailVideoRemoved = true
                    }
                }

                Pair(itemsToKeep, thumbnailVideoRemoved)
            }

        val disposable = streamsMaybe
            .subscribeOn(Schedulers.io())
            .flatMapCompletable { flow ->
                val itemsToKeep = flow.first
                val thumbnailVideoRemoved = flow.second
                val streamIds = itemsToKeep.map { it.streamId }

                playlistManager.updateJoin(playlistId, streamIds)
                    .andThen(
                        Completable.fromAction {
                            if (thumbnailVideoRemoved) {
                                updateThumbnailUrl(playlistId, itemsToKeep)
                            }
                        }
                    )
            }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { _workState.value = WorkState.Success },
                { _workState.value = WorkState.Error(it) }
            )

        disposables.add(disposable)
    }

    /**
     * Removes duplicate streams from the playlist.
     */
    fun removeDuplicates(playlistId: Long) {
        _workState.value = WorkState.Loading

        val disposable = playlistManager.getDistinctPlaylistStreams(playlistId)
            .firstElement()
            .subscribeOn(Schedulers.io())
            .flatMapCompletable { itemsToKeep ->
                val streamIds = itemsToKeep.map { it.streamId }
                playlistManager.updateJoin(playlistId, streamIds)
            }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { _workState.value = WorkState.Success },
                { _workState.value = WorkState.Error(it) }
            )

        disposables.add(disposable)
    }

    /**
     * FlipPipe: sorts the playlist alphabetically by title, uploader
     * breaking ties. The sort is stable, so streams with the same
     * title and uploader keep their relative order, and duplicates
     * are kept. Reordering a long playlist one Move up/down at a
     * time is a lot of D-pad presses on a flip phone.
     */
    fun sortByTitle(playlistId: Long) {
        sortPlaylist(
            playlistId,
            compareBy<PlaylistStreamEntry, String>(
                String.CASE_INSENSITIVE_ORDER
            ) { it.streamEntity.title }
                .thenBy(String.CASE_INSENSITIVE_ORDER) {
                    it.streamEntity.uploader
                }
        )
    }

    /**
     * FlipPipe: sorts the playlist by title Z-A, the complement of
     * [sortByTitle], for reaching the end of the alphabet without
     * scrolling a long list. Case-insensitive and stable, uploader
     * breaking ties, duplicates kept, like [sortByTitle].
     */
    fun sortByTitleDescending(playlistId: Long) {
        sortPlaylist(
            playlistId,
            compareByDescending<PlaylistStreamEntry, String>(
                String.CASE_INSENSITIVE_ORDER
            ) { it.streamEntity.title }
                .thenBy(String.CASE_INSENSITIVE_ORDER) {
                    it.streamEntity.uploader
                }
        )
    }

    /**
     * FlipPipe: sorts the playlist by artist (uploader), title
     * breaking ties, so one artist's tracks sit together. Stable,
     * duplicates kept, like [sortByTitle].
     */
    fun sortByArtist(playlistId: Long) {
        sortPlaylist(
            playlistId,
            compareBy<PlaylistStreamEntry, String>(
                String.CASE_INSENSITIVE_ORDER
            ) { it.streamEntity.uploader }
                .thenBy(String.CASE_INSENSITIVE_ORDER) {
                    it.streamEntity.title
                }
        )
    }

    /**
     * FlipPipe: sorts the playlist by artist (uploader) Z-A, the
     * complement of [sortByArtist], for playlists whose wanted
     * artists cluster at the end of the alphabet. Title breaks
     * ties A-Z within each artist, streams with no artist go
     * last, and the sort is stable with duplicates kept, like
     * [sortByArtist].
     */
    fun sortByArtistDescending(playlistId: Long) {
        sortPlaylist(
            playlistId,
            compareByDescending<PlaylistStreamEntry, String>(
                String.CASE_INSENSITIVE_ORDER
            ) { it.streamEntity.uploader }
                .thenBy(String.CASE_INSENSITIVE_ORDER) {
                    it.streamEntity.title
                }
        )
    }

    /**
     * FlipPipe: sorts the playlist by duration, shortest first,
     * title breaking ties. Tracks with unknown duration (live
     * streams report none) go last rather than first. Stable,
     * duplicates kept, like [sortByTitle].
     */
    fun sortByDuration(playlistId: Long) {
        sortPlaylist(
            playlistId,
            compareBy<PlaylistStreamEntry> {
                if (it.streamEntity.duration > 0) {
                    it.streamEntity.duration
                } else {
                    Long.MAX_VALUE
                }
            }.thenBy(String.CASE_INSENSITIVE_ORDER) {
                it.streamEntity.title
            }
        )
    }

    /**
     * FlipPipe: sorts the playlist by duration, longest first,
     * title breaking ties. The complement of [sortByDuration],
     * for putting long mixes or streams up front. Tracks with
     * unknown duration go last rather than first. Stable,
     * duplicates kept, like [sortByTitle].
     */
    fun sortByDurationDescending(playlistId: Long) {
        sortPlaylist(
            playlistId,
            compareBy<PlaylistStreamEntry> {
                if (it.streamEntity.duration > 0) {
                    -it.streamEntity.duration
                } else {
                    Long.MAX_VALUE
                }
            }.thenBy(String.CASE_INSENSITIVE_ORDER) {
                it.streamEntity.title
            }
        )
    }

    /**
     * FlipPipe: reverses the playlist order, so the last track plays
     * first. Reversing again restores the original order exactly,
     * duplicates included, so no confirmation is needed.
     */
    fun reversePlaylist(playlistId: Long) {
        reorderPlaylist(playlistId) { streams ->
            streams.reversed().map { it.streamId }
        }
    }

    /**
     * FlipPipe: shuffles the saved playlist order itself, unlike
     * shuffle-play which only shuffles the queue. Duplicates are
     * kept. The previous order cannot be restored, so the caller
     * confirms first, like the sorts.
     */
    fun shufflePlaylist(playlistId: Long) {
        reorderPlaylist(playlistId) { streams ->
            streams.shuffled().map { it.streamId }
        }
    }

    /**
     * FlipPipe: spreads artists through the saved playlist order so
     * tracks by the same artist do not play back-to-back, like the
     * play queue's spread. At each step the artist with the most
     * tracks still to place goes next (earliest track first on a
     * tie), which spreads as evenly as the counts allow and keeps
     * each artist's tracks in their relative order. Artists match
     * by uploader URL when a track has one, otherwise by name
     * case-insensitively; tracks with neither are their own artist.
     * Duplicates are kept. The previous order cannot be restored,
     * so the caller confirms first, like the sorts.
     */
    fun spreadArtists(playlistId: Long) {
        reorderPlaylist(playlistId) { streams ->
            val remaining = streams.toMutableList()
            val spread = mutableListOf<PlaylistStreamEntry>()
            var previousArtist: String? = null
            while (remaining.isNotEmpty()) {
                var chosenIndex = -1
                var chosenCount = -1
                for (index in remaining.indices) {
                    val artist = artistKey(remaining[index])
                    if (artist != null && artist == previousArtist) {
                        continue
                    }
                    var count = 0
                    for (other in remaining) {
                        if (artist == null) {
                            if (other === remaining[index]) {
                                count++
                            }
                        } else if (artist == artistKey(other)) {
                            count++
                        }
                    }
                    if (count > chosenCount) {
                        chosenIndex = index
                        chosenCount = count
                    }
                }
                if (chosenIndex < 0) {
                    // Only the previous artist is left; back-to-back
                    // is unavoidable, so keep the remaining order.
                    spread.addAll(remaining)
                    break
                }
                val chosen = remaining.removeAt(chosenIndex)
                spread.add(chosen)
                previousArtist = artistKey(chosen)
            }
            spread.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes every short stream (under a minute) from the
     * saved playlist, like the play queue's remove-short-tracks.
     * Saving a whole channel or playlist mixes shorts, intros and
     * interludes in with the music, and removing them meant deleting
     * each one. Streams with unknown duration (live streams report
     * none) are kept. Removal cannot be undone, so the caller
     * confirms first, like remove-duplicates.
     */
    fun removeShortTracks(playlistId: Long) {
        reorderPlaylist(playlistId) { streams ->
            streams.filter {
                val duration = it.streamEntity.duration
                duration <= 0 || duration >= 60
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes every long stream (over ten minutes) from the
     * saved playlist, like the play queue's remove-long-tracks.
     * Saving a whole channel or playlist mixes full sets, mixes and
     * compilations in with the songs, and removing them meant
     * deleting each one. Streams with unknown duration (live streams
     * report none) are kept. Removal cannot be undone, so the caller
     * confirms first, like remove-short-tracks.
     */
    fun removeLongTracks(playlistId: Long) {
        reorderPlaylist(playlistId) { streams ->
            streams.filter {
                val duration = it.streamEntity.duration
                duration <= 0 || duration <= 600
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes every live stream (unknown duration) from the
     * saved playlist, like the play queue's remove-live-tracks.
     * Saving a whole channel mixes live streams in with the songs,
     * and a live stream reached in a music playlist never ends;
     * removing them meant deleting each one. Removal cannot be
     * undone, so the caller confirms first, like remove-long-tracks.
     */
    fun removeLiveTracks(playlistId: Long) {
        reorderPlaylist(playlistId) { streams ->
            streams.filter {
                it.streamEntity.duration > 0
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only the first track by each artist in the
     * saved playlist, turning a saved channel or album list into a
     * one-song-per-artist variety list without deleting the rest
     * one by one. Artists match by uploader URL, else name
     * case-insensitively, like spread-artists; tracks with neither
     * are their own artist and are all kept. Removal cannot be
     * undone, so the caller confirms first, like remove-live-tracks.
     */
    fun keepOneTrackPerArtist(playlistId: Long) {
        reorderPlaylist(playlistId) { streams ->
            val seenArtists = mutableSetOf<String>()
            streams.filter { entry ->
                val artist = artistKey(entry)
                artist == null || seenArtists.add(artist)
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes later streams whose title repeats an earlier
     * one in the saved playlist, keeping the first copy. The same
     * song saved from different uploads (or a whole channel saved
     * twice) is not caught by remove-duplicates, which only matches
     * the same stream. Titles match trimmed and case-insensitively;
     * streams with a blank title are all kept. Removal cannot be
     * undone, so the caller confirms first, like keep-one-per-artist.
     */
    fun removeDuplicateTitles(playlistId: Long) {
        reorderPlaylist(playlistId) { streams ->
            val seenTitles = mutableSetOf<String>()
            streams.filter { entry ->
                val title = entry.streamEntity.title.trim().lowercase()
                title.isEmpty() || seenTitles.add(title)
            }.map { it.streamId }
        }
    }

    private fun artistKey(entry: PlaylistStreamEntry): String? {
        val url = entry.streamEntity.uploaderUrl
        if (!url.isNullOrBlank()) {
            return url
        }
        val name = entry.streamEntity.uploader
        return if (name.isBlank()) null else name.lowercase()
    }

    private fun sortPlaylist(
        playlistId: Long,
        comparator: Comparator<PlaylistStreamEntry>
    ) {
        reorderPlaylist(playlistId) { streams ->
            streams.sortedWith(comparator).map { it.streamId }
        }
    }

    private fun reorderPlaylist(
        playlistId: Long,
        reorder: (List<PlaylistStreamEntry>) -> List<Long>
    ) {
        _workState.value = WorkState.Loading

        val disposable = playlistManager.getPlaylistStreams(playlistId)
            .firstElement()
            .subscribeOn(Schedulers.io())
            .flatMapCompletable { streams ->
                playlistManager.updateJoin(playlistId, reorder(streams))
            }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { _workState.value = WorkState.Success },
                { _workState.value = WorkState.Error(it) }
            )

        disposables.add(disposable)
    }

    private fun updateThumbnailUrl(playlistId: Long, itemsToKeep: List<PlaylistStreamEntry>) {
        if (playlistManager.getIsPlaylistThumbnailPermanent(playlistId)) {
            return
        }

        val thumbnailStreamId = if (itemsToKeep.isNotEmpty()) {
            itemsToKeep[0].streamEntity.uid
        } else {
            PlaylistEntity.DEFAULT_THUMBNAIL_ID
        }

        playlistManager.changePlaylistThumbnail(playlistId, thumbnailStreamId, false).blockingGet()
    }

    override fun onCleared() {
        super.onCleared()
        // We deliberately do not clear disposables here to allow pending
        // database mutations to finish even if the user leaves the screen.
    }
}
