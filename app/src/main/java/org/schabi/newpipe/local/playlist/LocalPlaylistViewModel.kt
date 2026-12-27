/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.local.playlist

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Maybe
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import java.util.Collections
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.local.history.HistoryRecordManager
import org.schabi.newpipe.util.ArtistSpreadHelper

class LocalPlaylistViewModel(application: Application) : AndroidViewModel(application) {
    private val playlistManager = LocalPlaylistManager(NewPipeDatabase.getInstance(application))
    private val recordManager = HistoryRecordManager(application)
    private val disposables = CompositeDisposable()

    private val _workState = MutableLiveData<WorkState>(WorkState.Idle)
    val workState: LiveData<WorkState> = _workState

    enum class BulkOperation {
        REMOVE_WATCHED,
        REMOVE_DUPLICATES,
        SORT_BY_TITLE,
        SORT_BY_TITLE_DESC,
        SORT_BY_ARTIST,
        SORT_BY_ARTIST_DESC,
        SORT_BY_DURATION,
        SORT_BY_DURATION_DESC,
        SORT_BY_VIEW_COUNT,
        SORT_BY_VIEW_COUNT_DESC,
        SORT_BY_UPLOAD_DATE,
        SORT_BY_UPLOAD_DATE_DESC,
        REVERSE,
        SHUFFLE,
        SPREAD_ARTISTS,
        GROUP_ARTISTS,
        MOVE_FIRST_TO_END,
        MOVE_LAST_TO_START,
        SWAP_HALVES,
        INTERLEAVE_HALVES,
        ALTERNATE_ENDS,
        ROTATE_BY_QUARTER,
        ROTATE_BY_THREE_QUARTERS,
        ROTATE_BY_THIRD,
        ROTATE_BY_TWO_THIRDS,
        ROTATE_BY_FIFTH,
        ROTATE_BY_TWO_FIFTHS,
        ROTATE_BY_THREE_FIFTHS,
        ROTATE_BY_FOUR_FIFTHS,
        ROTATE_BY_SIXTH,
        ROTATE_BY_FIVE_SIXTHS,
        ROTATE_BY_SEVENTH,
        ROTATE_BY_SIX_SEVENTHS,
        ROTATE_BY_EIGHTH,
        ROTATE_BY_SEVEN_EIGHTHS,
        ROTATE_BY_NINTH,
        ROTATE_BY_EIGHT_NINTHS,
        ROTATE_BY_TENTH,
        ROTATE_BY_NINE_TENTHS,
        ROTATE_BY_ELEVENTH,
        ROTATE_BY_TEN_ELEVENTHS,
        ROTATE_BY_TWELFTH,
        ROTATE_BY_ELEVEN_TWELFTHS,
        ROTATE_BY_THIRTEENTH,
        ROTATE_BY_TWELVE_THIRTEENTHS,
        ROTATE_BY_FOURTEENTH,
        ROTATE_BY_THIRTEEN_FOURTEENTHS,
        ROTATE_BY_FIFTEENTH,
        ROTATE_BY_FOURTEEN_FIFTEENTHS,
        ROTATE_BY_SIXTEENTH,
        ROTATE_BY_FIFTEEN_SIXTEENTHS,
        ROTATE_BY_SEVENTEENTH,
        ROTATE_BY_SIXTEEN_SEVENTEENTHS,
        ROTATE_BY_EIGHTEENTH,
        ROTATE_BY_SEVENTEEN_EIGHTEENTHS,
        ROTATE_BY_NINETEENTH,
        ROTATE_BY_EIGHTEEN_NINETEENTHS,
        REMOVE_SHORT_TRACKS,
        REMOVE_MEDIUM_TRACKS,
        REMOVE_LONG_TRACKS,
        REMOVE_LIVE_TRACKS,
        KEEP_ONE_PER_ARTIST,
        REMOVE_DUPLICATE_TITLES,
        REMOVE_UNWATCHED,
        KEEP_ONE_PER_DURATION,
        KEEP_ONLY_SHORT_TRACKS,
        KEEP_ONLY_MEDIUM_TRACKS,
        KEEP_ONLY_LONG_TRACKS,
        KEEP_ONLY_LIVE_TRACKS,
        REMOVE_NO_ARTIST_TRACKS,
        KEEP_ONLY_NO_ARTIST_TRACKS,
        REMOVE_NO_TITLE_TRACKS,
        KEEP_ONLY_NO_TITLE_TRACKS,
        REMOVE_NO_THUMBNAIL_TRACKS,
        KEEP_ONLY_NO_THUMBNAIL_TRACKS,
        REMOVE_NO_UPLOADER_LINK_TRACKS,
        KEEP_ONLY_NO_UPLOADER_LINK_TRACKS,
        REMOVE_NO_VIEW_COUNT_TRACKS,
        KEEP_ONLY_NO_VIEW_COUNT_TRACKS,
        REMOVE_NO_UPLOAD_DATE_TRACKS,
        KEEP_ONLY_NO_UPLOAD_DATE_TRACKS,
        REMOVE_NO_STREAM_LINK_TRACKS,
        KEEP_ONLY_NO_STREAM_LINK_TRACKS
    }

    sealed class WorkState {
        object Idle : WorkState()
        object Loading : WorkState()
        data class Error(val throwable: Throwable) : WorkState()
        data class Success(val operation: BulkOperation, val affectedCount: Int) : WorkState()
    }

    private data class WatchedRemovalPlan(
        val itemsToKeep: List<PlaylistStreamEntry>,
        val thumbnailVideoRemoved: Boolean,
        val removedCount: Int
    )

    fun consumeWorkState() {
        _workState.value = WorkState.Idle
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

                WatchedRemovalPlan(
                    itemsToKeep = itemsToKeep,
                    thumbnailVideoRemoved = thumbnailVideoRemoved,
                    removedCount = computeRemovedCount(playlist.size, itemsToKeep.size)
                )
            }

        val disposable = streamsMaybe
            .subscribeOn(Schedulers.io())
            .flatMap { plan ->
                if (plan.removedCount == 0) {
                    Maybe.just(0)
                } else {
                    val streamIds = plan.itemsToKeep.map { it.streamId }

                    playlistManager.updateJoin(playlistId, streamIds)
                        .andThen(
                            Completable.fromAction {
                                if (plan.thumbnailVideoRemoved) {
                                    updateThumbnailUrl(playlistId, plan.itemsToKeep)
                                }
                            }
                        )
                        .andThen(Maybe.just(plan.removedCount))
                }
            }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { removedCount ->
                    _workState.value = WorkState.Success(
                        BulkOperation.REMOVE_WATCHED,
                        removedCount
                    )
                },
                { _workState.value = WorkState.Error(it) }
            )

        disposables.add(disposable)
    }

    /**
     * Removes duplicate streams from the playlist.
     */
    fun removeDuplicates(playlistId: Long) {
        _workState.value = WorkState.Loading

        val disposable = playlistManager.getPlaylistStreams(playlistId)
            .firstElement()
            .zipWith(
                playlistManager.getDistinctPlaylistStreams(playlistId).firstElement()
            ) { allStreams, distinctStreams ->
                Pair(
                    distinctStreams,
                    computeRemovedCount(allStreams.size, distinctStreams.size)
                )
            }
            .subscribeOn(Schedulers.io())
            .flatMap { (itemsToKeep, removedCount) ->
                if (removedCount == 0) {
                    Maybe.just(0)
                } else {
                    val streamIds = itemsToKeep.map { it.streamId }
                    playlistManager.updateJoin(playlistId, streamIds)
                        .andThen(Maybe.just(removedCount))
                }
            }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { removedCount ->
                    _workState.value = WorkState.Success(
                        BulkOperation.REMOVE_DUPLICATES,
                        removedCount
                    )
                },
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
            BulkOperation.SORT_BY_TITLE,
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
            BulkOperation.SORT_BY_TITLE_DESC,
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
            BulkOperation.SORT_BY_ARTIST,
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
            BulkOperation.SORT_BY_ARTIST_DESC,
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
            BulkOperation.SORT_BY_DURATION,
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
            BulkOperation.SORT_BY_DURATION_DESC,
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
     * FlipPipe: sorts the playlist by view count, least viewed
     * first, title breaking ties, so obscure tracks surface for
     * keypad browsing. The complement of
     * [sortByViewCountDescending]. Tracks with no view count
     * (null or negative) go last rather than first; a genuine
     * zero is known and sorts first. Stable, duplicates kept,
     * like [sortByTitle].
     */
    fun sortByViewCount(playlistId: Long) {
        sortPlaylist(
            playlistId,
            BulkOperation.SORT_BY_VIEW_COUNT,
            compareBy<PlaylistStreamEntry> {
                val viewCount = it.streamEntity.viewCount ?: -1
                if (viewCount >= 0) {
                    viewCount
                } else {
                    Long.MAX_VALUE
                }
            }.thenBy(String.CASE_INSENSITIVE_ORDER) {
                it.streamEntity.title
            }
        )
    }

    /**
     * FlipPipe: sorts the playlist by view count, most viewed
     * first, title breaking ties, so the popular tracks sit up
     * front for keypad browsing. Tracks with no view count (null
     * or negative, the rows remove-no-view-count-tracks prunes)
     * go last rather than first; a genuine zero is known and
     * sorts ahead of them. Stable, duplicates kept, like
     * [sortByTitle].
     */
    fun sortByViewCountDescending(playlistId: Long) {
        sortPlaylist(
            playlistId,
            BulkOperation.SORT_BY_VIEW_COUNT_DESC,
            compareBy<PlaylistStreamEntry> {
                val viewCount = it.streamEntity.viewCount ?: -1
                if (viewCount >= 0) {
                    -viewCount
                } else {
                    Long.MAX_VALUE
                }
            }.thenBy(String.CASE_INSENSITIVE_ORDER) {
                it.streamEntity.title
            }
        )
    }

    /**
     * FlipPipe: sorts the playlist by upload date, oldest first,
     * title breaking ties, so early uploads sit up front for
     * keypad browsing. Tracks with no parsed upload date (the
     * rows remove-no-upload-date-tracks prunes, textual-only
     * dates included) go last rather than first. Stable,
     * duplicates kept, like [sortByTitle].
     */
    fun sortByUploadDate(playlistId: Long) {
        sortPlaylist(
            playlistId,
            BulkOperation.SORT_BY_UPLOAD_DATE,
            compareBy<PlaylistStreamEntry> {
                val uploadDate = it.streamEntity.uploadDate
                if (uploadDate != null) {
                    uploadDate.toEpochSecond()
                } else {
                    Long.MAX_VALUE
                }
            }.thenBy(String.CASE_INSENSITIVE_ORDER) {
                it.streamEntity.title
            }
        )
    }

    /**
     * FlipPipe: sorts the playlist by upload date, newest first,
     * title breaking ties, so fresh uploads sit up front for
     * keypad browsing. Tracks with no parsed upload date (the
     * rows remove-no-upload-date-tracks prunes, textual-only
     * dates included) go last rather than first. Stable,
     * duplicates kept, like [sortByTitle].
     */
    fun sortByUploadDateDescending(playlistId: Long) {
        sortPlaylist(
            playlistId,
            BulkOperation.SORT_BY_UPLOAD_DATE_DESC,
            compareBy<PlaylistStreamEntry> {
                val uploadDate = it.streamEntity.uploadDate
                if (uploadDate != null) {
                    -uploadDate.toEpochSecond()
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
        reorderPlaylist(playlistId, BulkOperation.REVERSE) { streams ->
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
        mutatePlaylist(playlistId, BulkOperation.SHUFFLE) { streams ->
            val shuffledIds = streams.shuffled().map { it.streamId }
            Pair(shuffledIds, computeShuffledCount(streams.size))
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
        reorderPlaylist(playlistId, BulkOperation.SPREAD_ARTISTS) { streams ->
            ArtistSpreadHelper.spread(streams, null, ::artistKey)
                .map { it.streamId }
        }
    }

    /**
     * FlipPipe: groups artists together in the saved playlist order,
     * the complement of [spreadArtists], for listening to one artist
     * at a time from a mixed playlist. Artists keep the order in
     * which they first appear and each artist's tracks keep their
     * relative order, unlike sort-by-artist which also reorders the
     * artists alphabetically. Artists match by uploader URL when a
     * track has one, otherwise by name case-insensitively; tracks
     * with neither are each their own group.
     * Duplicates are kept. The previous order cannot be restored,
     * so the caller confirms first, like the sorts.
     */
    fun groupArtists(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.GROUP_ARTISTS) { streams ->
            streams.withIndex()
                .groupBy { (index, entry) ->
                    artistKey(entry) ?: "\u0000unknown-$index"
                }
                .values.flatten().map { it.value.streamId }
        }
    }

    /**
     * FlipPipe: moves the first stream in the saved playlist to the
     * end, keeping every other stream in its current order, for
     * playlists that always open on the same overplayed track.
     * Moving a track one step at a time with the D-pad would take
     * one move per remaining track. Duplicates are kept. The
     * previous order cannot be restored in one step, so the caller
     * confirms first, like the sorts.
     */
    fun moveFirstTrackToEnd(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.MOVE_FIRST_TO_END) { streams ->
            if (streams.size <= 1) {
                streams.map { it.streamId }
            } else {
                (streams.drop(1) + streams.first()).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: moves the last stream in the saved playlist to the
     * start, keeping every other stream in its current order, the
     * complement of [moveFirstTrackToEnd], for playlists whose best
     * or newest track sits at the bottom. Moving a track one step
     * at a time with the D-pad would take one move per remaining
     * track. Duplicates are kept. The previous order cannot be
     * restored in one step, so the caller confirms first, like
     * the sorts.
     */
    fun moveLastTrackToStart(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.MOVE_LAST_TO_START) { streams ->
            if (streams.size <= 1) {
                streams.map { it.streamId }
            } else {
                (listOf(streams.last()) + streams.dropLast(1)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: swaps the two halves of the saved playlist, so the
     * back half plays first while each half keeps its current
     * order, for long playlists whose later tracks rarely get
     * reached from the top. With an odd count the middle stream
     * starts the second half. Duplicates are kept. The previous
     * order cannot be restored in one step, so the caller
     * confirms first, like the other reorders.
     */
    fun swapPlaylistHalves(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.SWAP_HALVES) { streams ->
            if (streams.size <= 1) {
                streams.map { it.streamId }
            } else {
                val middle = streams.size / 2
                (streams.drop(middle) + streams.take(middle)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: interleaves the two halves of the saved playlist,
     * alternating a stream from the front half with one from the
     * back half, so tracks saved late are heard throughout instead
     * of only at the end. Each half keeps its current order; with
     * an odd count the front half holds the extra stream, which
     * stays last. Duplicates are kept. The previous order cannot
     * be restored in one step, so the caller confirms first, like
     * the other reorders.
     */
    fun interleavePlaylistHalves(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.INTERLEAVE_HALVES) { streams ->
            if (streams.size <= 1) {
                streams.map { it.streamId }
            } else {
                val middle = (streams.size + 1) / 2
                val front = streams.take(middle)
                val back = streams.drop(middle)
                front.flatMapIndexed { index, stream ->
                    listOfNotNull(stream, back.getOrNull(index))
                }.map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: alternates the two ends of the saved playlist -
     * first stream, last stream, second, second-last, and so on -
     * so the newest tracks at the bottom are heard throughout
     * instead of only after everything saved before them. With an
     * odd count the middle stream stays last. Duplicates are kept.
     * The previous order cannot be restored in one step, so the
     * caller confirms first, like the other reorders.
     */
    fun alternatePlaylistEnds(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ALTERNATE_ENDS) { streams ->
            if (streams.size <= 1) {
                streams.map { it.streamId }
            } else {
                val middle = (streams.size + 1) / 2
                val front = streams.take(middle)
                val back = streams.drop(middle).reversed()
                front.flatMapIndexed { index, stream ->
                    listOfNotNull(stream, back.getOrNull(index))
                }.map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a quarter, moving the
     * first quarter of streams to the end while every stream keeps
     * its relative order, so a long playlist starts a quarter of
     * the way in instead of always at the top. Playlists with fewer
     * than four streams are left unchanged. Duplicates are kept.
     * The previous order cannot be restored in one step, so the
     * caller confirms first, like the other reorders.
     */
    fun rotatePlaylistByQuarter(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_QUARTER) { streams ->
            val quarter = streams.size / 4
            if (quarter == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(quarter) + streams.take(quarter)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by three quarters,
     * moving the last quarter of streams to the front while every
     * stream keeps its relative order, so a long playlist starts
     * three quarters of the way in instead of always at the top.
     * Playlists with fewer than four streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByThreeQuarters(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THREE_QUARTERS) { streams ->
            val quarter = streams.size / 4
            if (quarter == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - quarter
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a third, moving the
     * first third of streams to the end while every stream keeps
     * its relative order, so a long playlist starts a third of
     * the way in instead of always at the top. Playlists with
     * fewer than three streams are left unchanged. Duplicates
     * are kept. The previous order cannot be restored in one
     * step, so the caller confirms first, like the other reorders.
     */
    fun rotatePlaylistByThird(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRD) { streams ->
            val third = streams.size / 3
            if (third == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(third) + streams.take(third)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by two thirds, moving
     * the last third of streams to the front while every stream
     * keeps its relative order, so a long playlist starts two
     * thirds of the way in instead of always at the top.
     * Playlists with fewer than three streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByTwoThirds(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWO_THIRDS) { streams ->
            val third = streams.size / 3
            if (third == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - third
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a fifth, moving the
     * first fifth of streams to the end while every stream keeps
     * its relative order, so a long playlist starts a fifth of
     * the way in instead of always at the top. Playlists with
     * fewer than five streams are left unchanged. Duplicates
     * are kept. The previous order cannot be restored in one
     * step, so the caller confirms first, like the other reorders.
     */
    fun rotatePlaylistByFifth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIFTH) { streams ->
            val fifth = streams.size / 5
            if (fifth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(fifth) + streams.take(fifth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by two fifths, moving
     * the first two fifths of streams to the end while every
     * stream keeps its relative order, so a long playlist starts
     * two fifths of the way in instead of always at the top.
     * Playlists with fewer than five streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByTwoFifths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWO_FIFTHS) { streams ->
            val fifth = streams.size / 5
            if (fifth == 0) {
                streams.map { it.streamId }
            } else {
                val split = fifth * 2
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by three fifths, moving
     * the first three fifths of streams to the end while every
     * stream keeps its relative order, so a long playlist starts
     * three fifths of the way in instead of always at the top.
     * Playlists with fewer than five streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByThreeFifths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THREE_FIFTHS) { streams ->
            val fifth = streams.size / 5
            if (fifth == 0) {
                streams.map { it.streamId }
            } else {
                val split = fifth * 3
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by four fifths, moving
     * the last fifth of streams to the front while every stream
     * keeps its relative order, so a long playlist starts four
     * fifths of the way in instead of always at the top.
     * Playlists with fewer than five streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByFourFifths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FOUR_FIFTHS) { streams ->
            val fifth = streams.size / 5
            if (fifth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - fifth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a sixth, moving the
     * first sixth of streams to the end while every stream keeps
     * its relative order, so a long playlist starts a sixth of
     * the way in instead of always at the top. Playlists with
     * fewer than six streams are left unchanged. Duplicates
     * are kept. The previous order cannot be restored in one
     * step, so the caller confirms first, like the other reorders.
     */
    fun rotatePlaylistBySixth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_SIXTH) { streams ->
            val sixth = streams.size / 6
            if (sixth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(sixth) + streams.take(sixth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by five sixths, moving
     * the last sixth of streams to the front while every stream
     * keeps its relative order, so a long playlist starts five
     * sixths of the way in instead of always at the top.
     * Playlists with fewer than six streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByFiveSixths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIVE_SIXTHS) { streams ->
            val sixth = streams.size / 6
            if (sixth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - sixth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a seventh, moving
     * the first seventh of streams to the end while every stream
     * keeps its relative order, so a long playlist starts a
     * seventh of the way in instead of always at the top.
     * Playlists with fewer than seven streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistBySeventh(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_SEVENTH) { streams ->
            val seventh = streams.size / 7
            if (seventh == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(seventh) + streams.take(seventh)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by six sevenths, moving
     * the last seventh of streams to the front while every stream
     * keeps its relative order, so a long playlist starts six
     * sevenths of the way in instead of always at the top.
     * Playlists with fewer than seven streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistBySixSevenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_SIX_SEVENTHS) { streams ->
            val seventh = streams.size / 7
            if (seventh == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - seventh
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by an eighth, moving
     * the first eighth of streams to the end while every stream
     * keeps its relative order, so a long playlist starts an
     * eighth of the way in instead of always at the top.
     * Playlists with fewer than eight streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByEighth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_EIGHTH) { streams ->
            val eighth = streams.size / 8
            if (eighth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(eighth) + streams.take(eighth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by seven eighths, moving
     * the last eighth of streams to the front while every stream
     * keeps its relative order, so a long playlist starts seven
     * eighths of the way in instead of always at the top.
     * Playlists with fewer than eight streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistBySevenEighths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_SEVEN_EIGHTHS) { streams ->
            val eighth = streams.size / 8
            if (eighth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - eighth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a ninth, moving
     * the first ninth of streams to the end while every stream
     * keeps its relative order, so a long playlist starts a
     * ninth of the way in instead of always at the top.
     * Playlists with fewer than nine streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByNinth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_NINTH) { streams ->
            val ninth = streams.size / 9
            if (ninth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(ninth) + streams.take(ninth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by eight ninths, moving
     * the last ninth of streams to the front while every stream
     * keeps its relative order, so a long playlist starts eight
     * ninths of the way in instead of always at the top.
     * Playlists with fewer than nine streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByEightNinths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_EIGHT_NINTHS) { streams ->
            val ninth = streams.size / 9
            if (ninth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - ninth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a tenth, moving the
     * first tenth of streams to the end while every stream keeps
     * its relative order, so a long playlist starts a tenth of
     * the way in instead of always at the top. Playlists with
     * fewer than ten streams are left unchanged. Duplicates are
     * kept. The previous order cannot be restored in one step, so
     * the caller confirms first, like the other reorders.
     */
    fun rotatePlaylistByTenth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TENTH) { streams ->
            val tenth = streams.size / 10
            if (tenth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(tenth) + streams.take(tenth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by nine tenths, moving
     * the last tenth of streams to the front while every stream
     * keeps its relative order, so a long playlist starts nine
     * tenths of the way in instead of always at the top.
     * Playlists with fewer than ten streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByNineTenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_NINE_TENTHS) { streams ->
            val tenth = streams.size / 10
            if (tenth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - tenth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by an eleventh, moving
     * the first eleventh of streams to the end while every stream
     * keeps its relative order, so a long playlist starts an
     * eleventh of the way in instead of always at the top.
     * Playlists with fewer than eleven streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByEleventh(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_ELEVENTH) { streams ->
            val eleventh = streams.size / 11
            if (eleventh == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(eleventh) + streams.take(eleventh)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by ten elevenths, moving
     * the last eleventh of streams to the front while every stream
     * keeps its relative order, so a long playlist starts ten
     * elevenths of the way in instead of always at the top.
     * Playlists with fewer than eleven streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByTenElevenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TEN_ELEVENTHS) { streams ->
            val eleventh = streams.size / 11
            if (eleventh == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - eleventh
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a twelfth, moving
     * the first twelfth of streams to the end while every stream
     * keeps its relative order, so a long playlist starts a
     * twelfth of the way in instead of always at the top.
     * Playlists with fewer than twelve streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByTwelfth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWELFTH) { streams ->
            val twelfth = streams.size / 12
            if (twelfth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(twelfth) + streams.take(twelfth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by eleven twelfths, moving
     * the last twelfth of streams to the front while every stream
     * keeps its relative order, so a long playlist starts eleven
     * twelfths of the way in instead of always at the top.
     * Playlists with fewer than twelve streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByElevenTwelfths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_ELEVEN_TWELFTHS) { streams ->
            val twelfth = streams.size / 12
            if (twelfth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - twelfth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a thirteenth, moving
     * the first thirteenth of streams to the end while every stream
     * keeps its relative order, so a long playlist starts a
     * thirteenth of the way in instead of always at the top.
     * Playlists with fewer than thirteen streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByThirteenth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTEENTH) { streams ->
            val thirteenth = streams.size / 13
            if (thirteenth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(thirteenth) + streams.take(thirteenth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by twelve thirteenths,
     * moving the last thirteenth of streams to the front while every
     * stream keeps its relative order, so a long playlist starts
     * twelve thirteenths of the way in instead of always at the top.
     * Playlists with fewer than thirteen streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByTwelveThirteenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWELVE_THIRTEENTHS) { streams ->
            val thirteenth = streams.size / 13
            if (thirteenth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - thirteenth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a fourteenth, moving
     * the first fourteenth of streams to the end while every stream
     * keeps its relative order, so a long playlist starts a
     * fourteenth of the way in instead of always at the top.
     * Playlists with fewer than fourteen streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByFourteenth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FOURTEENTH) { streams ->
            val fourteenth = streams.size / 14
            if (fourteenth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(fourteenth) + streams.take(fourteenth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by thirteen fourteenths,
     * moving the last fourteenth of streams to the front while every
     * stream keeps its relative order, so a long playlist starts
     * thirteen fourteenths of the way in instead of always at the top.
     * Playlists with fewer than fourteen streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByThirteenFourteenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTEEN_FOURTEENTHS) { streams ->
            val fourteenth = streams.size / 14
            if (fourteenth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - fourteenth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a fifteenth, moving
     * the first fifteenth of streams to the end while every stream
     * keeps its relative order, so a long playlist starts a
     * fifteenth of the way in instead of always at the top.
     * Playlists with fewer than fifteen streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByFifteenth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIFTEENTH) { streams ->
            val fifteenth = streams.size / 15
            if (fifteenth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(fifteenth) + streams.take(fifteenth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by fourteen fifteenths,
     * moving the last fifteenth of streams to the front while every
     * stream keeps its relative order, so a long playlist starts
     * fourteen fifteenths of the way in instead of always at the top.
     * Playlists with fewer than fifteen streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistByFourteenFifteenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FOURTEEN_FIFTEENTHS) { streams ->
            val fifteenth = streams.size / 15
            if (fifteenth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - fifteenth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a sixteenth: first part to
     * the end, relative order kept; too-short playlists unchanged,
     * duplicates kept. Caller confirms; order cannot be restored.
     */
    fun rotatePlaylistBySixteenth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_SIXTEENTH) { streams ->
            val sixteenth = streams.size / 16
            if (sixteenth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(sixteenth) + streams.take(sixteenth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates by fifteen sixteenths: last sixteenth to
     * the front, relative order kept; too-short playlists
     * unchanged, duplicates kept. Caller confirms first.
     */
    fun rotatePlaylistByFifteenSixteenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIFTEEN_SIXTEENTHS) { streams ->
            val sixteenth = streams.size / 16
            if (sixteenth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - sixteenth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a seventeenth: first part to
     * the end, relative order kept; too-short playlists unchanged,
     * duplicates kept. Caller confirms; order cannot be restored.
     */
    fun rotatePlaylistBySeventeenth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_SEVENTEENTH) { streams ->
            val seventeenth = streams.size / 17
            if (seventeenth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(seventeenth) + streams.take(seventeenth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by sixteen seventeenths,
     * moving the last seventeenth of streams to the front while every
     * stream keeps its relative order, so a long playlist starts
     * sixteen seventeenths of the way in instead of always at the top.
     * Playlists with fewer than seventeen streams are left unchanged.
     * Duplicates are kept. The previous order cannot be restored
     * in one step, so the caller confirms first, like the other
     * reorders.
     */
    fun rotatePlaylistBySixteenSeventeenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_SIXTEEN_SEVENTEENTHS) { streams ->
            val seventeenth = streams.size / 17
            if (seventeenth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - seventeenth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by an eighteenth: first part to
     * the end, relative order kept; too-short playlists unchanged,
     * duplicates kept. Caller confirms; order cannot be restored.
     */
    fun rotatePlaylistByEighteenth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_EIGHTEENTH) { streams ->
            val eighteenth = streams.size / 18
            if (eighteenth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(eighteenth) + streams.take(eighteenth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by seventeen eighteenths,
     * moving the last eighteenth to the front, relative order kept,
     * so playback starts seventeen eighteenths in. Fewer than
     * eighteen streams are unchanged; duplicates are kept. The
     * previous order cannot be restored, so the caller confirms.
     */
    fun rotatePlaylistBySeventeenEighteenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_SEVENTEEN_EIGHTEENTHS) { streams ->
            val eighteenth = streams.size / 18
            if (eighteenth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - eighteenth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates the saved playlist by a nineteenth: first
     * nineteenth to the end, relative order kept; fewer than
     * nineteen unchanged, duplicates kept. Caller confirms first.
     */
    fun rotatePlaylistByNineteenth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_NINETEENTH) { streams ->
            val nineteenth = streams.size / 19
            if (nineteenth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(nineteenth) + streams.take(nineteenth)).map { it.streamId }
            }
        }
    }

    /**
     * FlipPipe: rotates by eighteen nineteenths: last nineteenth to
     * the front, order kept; fewer than nineteen unchanged.
     */
    fun rotatePlaylistByEighteenNineteenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_EIGHTEEN_NINETEENTHS) { streams ->
            val nineteenth = streams.size / 19
            if (nineteenth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - nineteenth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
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
        filterPlaylist(playlistId, BulkOperation.REMOVE_SHORT_TRACKS) { streams ->
            streams.filter {
                val duration = it.streamEntity.duration
                duration <= 0 || duration >= 60
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes every medium stream (one to ten minutes)
     * from the saved playlist, like the play queue's
     * remove-medium-tracks, completing the short/medium/long/live
     * set. Short, long and unknown-duration streams are kept.
     * Removal cannot be undone, so the caller confirms first, like
     * remove-short-tracks.
     */
    fun removeMediumTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_MEDIUM_TRACKS) { streams ->
            streams.filter {
                val duration = it.streamEntity.duration
                duration <= 0 || duration < 60 || duration > 600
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
        filterPlaylist(playlistId, BulkOperation.REMOVE_LONG_TRACKS) { streams ->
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
        filterPlaylist(playlistId, BulkOperation.REMOVE_LIVE_TRACKS) { streams ->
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
        filterPlaylist(playlistId, BulkOperation.KEEP_ONE_PER_ARTIST) { streams ->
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
        filterPlaylist(playlistId, BulkOperation.REMOVE_DUPLICATE_TITLES) { streams ->
            val seenTitles = mutableSetOf<String>()
            streams.filter { entry ->
                val title = entry.streamEntity.title.trim().lowercase()
                title.isEmpty() || seenTitles.add(title)
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only the first track of each duration in the
     * saved playlist, like the play queue's keep-one-per-duration.
     * A saved channel often holds the same song at the same length
     * from several uploads, and pruning those repeats meant deleting
     * each one. Streams with unknown duration (live streams report
     * none) are all kept. Removal cannot be undone, so the caller
     * confirms first, like keep-one-per-artist.
     */
    fun keepOneTrackPerDuration(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONE_PER_DURATION) { streams ->
            val seenDurations = mutableSetOf<Long>()
            streams.filter { entry ->
                val duration = entry.streamEntity.duration
                duration <= 0 || seenDurations.add(duration.toLong())
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only short streams (under a minute) in the
     * saved playlist, removing medium, long and unknown-duration
     * streams. The complement of remove-short-tracks: a playlist
     * saved for shorts, intros and interludes can be pruned to
     * just those without deleting the rest one by one. Removal
     * cannot be undone, so the caller confirms first, like
     * keep-one-per-duration.
     */
    fun keepOnlyShortTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_SHORT_TRACKS) { streams ->
            streams.filter {
                val duration = it.streamEntity.duration
                duration in 1 until 60
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only medium streams (one to ten minutes) in
     * the saved playlist, removing short, long and unknown-duration
     * streams. The complement of remove-medium-tracks: a playlist
     * of ordinary songs can be pruned of shorts, full sets and live
     * streams without deleting the rest one by one. Removal cannot
     * be undone, so the caller confirms first, like
     * keep-only-short-tracks.
     */
    fun keepOnlyMediumTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_MEDIUM_TRACKS) { streams ->
            streams.filter {
                val duration = it.streamEntity.duration
                duration in 60..600
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only long streams (over ten minutes) in the
     * saved playlist, removing short, medium and unknown-duration
     * streams. The complement of remove-long-tracks: a playlist of
     * full sets and compilations can be pruned of ordinary songs
     * and live streams without deleting the rest one by one.
     * Removal cannot be undone, so the caller confirms first, like
     * keep-only-medium-tracks.
     */
    fun keepOnlyLongTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_LONG_TRACKS) { streams ->
            streams.filter {
                it.streamEntity.duration > 600
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only live streams (unknown duration) in the
     * saved playlist, removing short, medium and long streams. The
     * complement of remove-live-tracks, completing the keep-only
     * short/medium/long/live set: a playlist saved for live radio
     * or ongoing streams can be pruned of ordinary songs without
     * deleting them one by one. Removal cannot be undone, so the
     * caller confirms first, like keep-only-long-tracks.
     */
    fun keepOnlyLiveTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_LIVE_TRACKS) { streams ->
            streams.filter {
                it.streamEntity.duration <= 0
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes every stream with no artist in the saved
     * playlist, keeping only tracks whose uploader name or URL is
     * known. Imports and old saves can leave blank-artist rows that
     * sort and spread-artists cannot group, and pruning them meant
     * deleting each one by hand. Removal cannot be undone, so the
     * caller confirms first, like keep-only-live-tracks.
     */
    fun removeNoArtistTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_NO_ARTIST_TRACKS) { streams ->
            streams.filter { entry ->
                artistKey(entry) != null
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only streams with no artist in the saved
     * playlist, removing every track whose uploader name or URL is
     * known. The complement of remove-no-artist-tracks: a playlist
     * kept as a to-sort pile of blank-artist imports can be pruned
     * of the already-identified tracks without deleting them one by
     * one. Removal cannot be undone, so the caller confirms first,
     * like remove-no-artist-tracks.
     */
    fun keepOnlyNoArtistTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_NO_ARTIST_TRACKS) { streams ->
            streams.filter { entry ->
                artistKey(entry) == null
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes every stream with a blank title from the
     * saved playlist, keeping only named tracks. Imports and old
     * saves can leave untitled rows that cannot be told apart on a
     * small screen, and remove-duplicate-titles deliberately keeps
     * them all, so pruning them meant deleting each one by hand.
     * Removal cannot be undone, so the caller confirms first, like
     * remove-no-artist-tracks.
     */
    fun removeNoTitleTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_NO_TITLE_TRACKS) { streams ->
            streams.filter { entry ->
                entry.streamEntity.title.isNotBlank()
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only streams with a blank title in the saved
     * playlist, removing every named track. The complement of
     * remove-no-title-tracks: a playlist kept as a to-sort pile of
     * untitled imports can be pruned of the already-named tracks
     * without deleting them one by one. Removal cannot be undone,
     * so the caller confirms first, like keep-only-no-artist-tracks.
     */
    fun keepOnlyNoTitleTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_NO_TITLE_TRACKS) { streams ->
            streams.filter { entry ->
                entry.streamEntity.title.isBlank()
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes every stream with no thumbnail from the
     * saved playlist, keeping only tracks with artwork. Imports
     * and old saves can leave rows whose thumbnail never arrived;
     * on a small screen those blank rows are hard to tell apart
     * while browsing by cover, and pruning them meant deleting
     * each one by hand. Removal cannot be undone, so the caller
     * confirms first, like remove-no-title-tracks.
     */
    fun removeNoThumbnailTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_NO_THUMBNAIL_TRACKS) { streams ->
            streams.filter { entry ->
                !entry.streamEntity.thumbnailUrl.isNullOrBlank()
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only streams with no thumbnail in the saved
     * playlist, removing every track with artwork. The complement
     * of remove-no-thumbnail-tracks: a playlist kept as a to-fix
     * pile of rows whose artwork never arrived can be pruned of
     * the already-covered tracks without deleting them one by
     * one. Removal cannot be undone, so the caller confirms
     * first, like keep-only-no-title-tracks.
     */
    fun keepOnlyNoThumbnailTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_NO_THUMBNAIL_TRACKS) { streams ->
            streams.filter { entry ->
                entry.streamEntity.thumbnailUrl.isNullOrBlank()
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes every stream with no uploader link from
     * the saved playlist, keeping only tracks whose channel can
     * be opened. A track can carry an artist name yet no channel
     * URL (imports, old saves), so remove-no-artist-tracks keeps
     * it while there is still no way to reach more from that
     * artist; pruning those rows meant deleting each one by
     * hand. Removal cannot be undone, so the caller confirms
     * first, like keep-only-no-thumbnail-tracks.
     */
    fun removeNoUploaderLinkTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_NO_UPLOADER_LINK_TRACKS) { streams ->
            streams.filter { entry ->
                !entry.streamEntity.uploaderUrl.isNullOrBlank()
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only streams with no uploader link in the
     * saved playlist, removing every track whose channel can be
     * opened. The complement of remove-no-uploader-link-tracks:
     * a playlist kept as a to-fix pile of rows whose channel link
     * never arrived can be pruned of the already-linked tracks
     * without deleting them one by one. Removal cannot be
     * undone, so the caller confirms first, like
     * keep-only-no-thumbnail-tracks.
     */
    fun keepOnlyNoUploaderLinkTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_NO_UPLOADER_LINK_TRACKS) { streams ->
            streams.filter { entry ->
                entry.streamEntity.uploaderUrl.isNullOrBlank()
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes every stream with no view count from
     * the saved playlist, keeping only tracks whose popularity
     * is known. Imports and old saves can carry a null or
     * negative view count while every other field looks fine,
     * so no earlier clean-up catches those rows and pruning
     * them meant deleting each one by hand. A genuine zero
     * view count is known and stays. Removal cannot be
     * undone, so the caller confirms first, like
     * keep-only-no-uploader-link-tracks.
     */
    fun removeNoViewCountTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_NO_VIEW_COUNT_TRACKS) { streams ->
            streams.filter { entry ->
                (entry.streamEntity.viewCount ?: -1) >= 0
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only streams with no view count in the
     * saved playlist, removing every track whose popularity is
     * known. The complement of remove-no-view-count-tracks: a
     * playlist kept as a to-fix pile of rows whose view count
     * never arrived can be pruned of the already-known tracks
     * without deleting them one by one. A genuine zero view
     * count is known and goes. Removal cannot be undone, so
     * the caller confirms first, like
     * keep-only-no-uploader-link-tracks.
     */
    fun keepOnlyNoViewCountTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_NO_VIEW_COUNT_TRACKS) { streams ->
            streams.filter { entry ->
                (entry.streamEntity.viewCount ?: -1) < 0
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes every stream with no upload date from
     * the saved playlist, keeping only tracks whose date is
     * known in either form. Imports and old saves can carry
     * neither a parsed nor a textual upload date while every
     * other field looks fine, so no earlier clean-up catches
     * those rows and pruning them meant deleting each one by
     * hand. A track with either date form stays. Removal
     * cannot be undone, so the caller confirms first, like
     * keep-only-no-view-count-tracks.
     */
    fun removeNoUploadDateTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_NO_UPLOAD_DATE_TRACKS) { streams ->
            streams.filter { entry ->
                entry.streamEntity.uploadDate != null ||
                    !entry.streamEntity.textualUploadDate.isNullOrBlank()
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: keeps only streams with no upload date in the
     * saved playlist, removing every track whose date is known
     * in either form. The complement of
     * remove-no-upload-date-tracks: a playlist kept as a to-fix
     * pile of rows whose upload date never arrived can be
     * pruned of the already-dated tracks without deleting them
     * one by one. A track with either date form goes. Removal
     * cannot be undone, so the caller confirms first, like
     * keep-only-no-view-count-tracks.
     */
    fun keepOnlyNoUploadDateTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_NO_UPLOAD_DATE_TRACKS) { streams ->
            streams.filter { entry ->
                entry.streamEntity.uploadDate == null &&
                    entry.streamEntity.textualUploadDate.isNullOrBlank()
            }.map { it.streamId }
        }
    }

    /**
     * FlipPipe: removes streams whose stream link never arrived
     * (blank url) from the saved playlist, keeping only tracks
     * that can actually be opened and played. Imported or
     * half-saved rows can carry a title with no link behind it,
     * and pruning those meant deleting each one by hand. Removal
     * cannot be undone, so the caller confirms first, like
     * keep-only-no-upload-date-tracks.
     */
    fun removeNoStreamLinkTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_NO_STREAM_LINK_TRACKS) { streams ->
            streams.filter { entry ->
                entry.streamEntity.url.isNotBlank()
            }.map { it.streamId }
        }
    }
    /**
     * FlipPipe: keeps only streams with no stream link (blank
     * url) in the saved playlist, removing every track that can
     * be opened. The complement of
     * remove-no-stream-link-tracks: a playlist kept as a to-fix
     * pile of imported rows whose link never arrived can be
     * pruned of the already-openable tracks without deleting
     * them one by one. Removal cannot be undone, so the caller
     * confirms first, like keep-only-no-upload-date-tracks.
     */
    fun keepOnlyNoStreamLinkTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_NO_STREAM_LINK_TRACKS) { streams ->
            streams.filter { entry ->
                entry.streamEntity.url.isBlank()
            }.map { it.streamId }
        }
    }
    /**
     * FlipPipe: removes every stream with no watch history from the
     * saved playlist, keeping only tracks already heard. The
     * complement of remove-watched: saving a whole channel mixes
     * hundreds of unheard tracks in with the few already known, and
     * pruning to the known ones meant deleting the rest one by one.
     * Removal cannot be undone, so the caller confirms first, like
     * remove-duplicate-titles.
     */
    fun removeUnwatchedStreams(playlistId: Long) {
        _workState.value = WorkState.Loading

        val historyIdsMaybe = recordManager.getStreamHistorySortedById()
            .firstElement()
            .map { historyList -> historyList.map { it.streamId } }

        val disposable = playlistManager.getPlaylistStreams(playlistId)
            .firstElement()
            .zipWith(historyIdsMaybe) { playlist, historyStreamIds ->
                val itemsToKeep = playlist.filter {
                    Collections.binarySearch(historyStreamIds, it.streamId) >= 0
                }
                val thumbnailRemoved = itemsToKeep.size < playlist.size &&
                    !playlistManager.getIsPlaylistThumbnailPermanent(playlistId) &&
                    playlist.any {
                        it !in itemsToKeep &&
                            playlistManager.getPlaylistThumbnailStreamId(playlistId) ==
                            it.streamEntity.uid
                    }
                WatchedRemovalPlan(
                    itemsToKeep = itemsToKeep,
                    thumbnailVideoRemoved = thumbnailRemoved,
                    removedCount = computeRemovedCount(playlist.size, itemsToKeep.size)
                )
            }
            .subscribeOn(Schedulers.io())
            .flatMap { plan ->
                if (plan.removedCount == 0) {
                    Maybe.just(0)
                } else {
                    playlistManager.updateJoin(playlistId, plan.itemsToKeep.map { it.streamId })
                        .andThen(
                            Completable.fromAction {
                                if (plan.thumbnailVideoRemoved) {
                                    updateThumbnailUrl(playlistId, plan.itemsToKeep)
                                }
                            }
                        )
                        .andThen(Maybe.just(plan.removedCount))
                }
            }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { removedCount ->
                    _workState.value = WorkState.Success(
                        BulkOperation.REMOVE_UNWATCHED,
                        removedCount
                    )
                },
                { _workState.value = WorkState.Error(it) }
            )

        disposables.add(disposable)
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
        operation: BulkOperation,
        comparator: Comparator<PlaylistStreamEntry>
    ) {
        reorderPlaylist(playlistId, operation) { streams ->
            streams.sortedWith(comparator).map { it.streamId }
        }
    }
    private fun reorderPlaylist(
        playlistId: Long,
        operation: BulkOperation,
        reorder: (List<PlaylistStreamEntry>) -> List<Long>
    ) {
        mutatePlaylist(playlistId, operation) { streams ->
            val originalIds = streams.map { it.streamId }
            val reorderedIds = reorder(streams)
            Pair(reorderedIds, computeReorderedCount(originalIds, reorderedIds))
        }
    }
    private fun filterPlaylist(
        playlistId: Long,
        operation: BulkOperation,
        filter: (List<PlaylistStreamEntry>) -> List<Long>
    ) {
        mutatePlaylist(playlistId, operation) { streams ->
            val keptIds = filter(streams)
            Pair(keptIds, computeRemovedCount(streams.size, keptIds.size))
        }
    }
    private fun mutatePlaylist(
        playlistId: Long,
        operation: BulkOperation,
        transform: (List<PlaylistStreamEntry>) -> Pair<List<Long>, Int>
    ) {
        _workState.value = WorkState.Loading

        val disposable = playlistManager.getPlaylistStreams(playlistId)
            .firstElement()
            .subscribeOn(Schedulers.io())
            .flatMap { streams ->
                val (newIds, affectedCount) = transform(streams)
                if (affectedCount == 0) {
                    Maybe.just(0)
                } else {
                    playlistManager.updateJoin(playlistId, newIds)
                        .andThen(Maybe.just(affectedCount))
                }
            }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(
                { affectedCount ->
                    _workState.value = WorkState.Success(operation, affectedCount)
                },
                { _workState.value = WorkState.Error(it) }
            )

        disposables.add(disposable)
    }
    companion object {
        @JvmStatic
        fun computeRemovedCount(originalSize: Int, keptSize: Int): Int {
            return (originalSize - keptSize).coerceAtLeast(0)
        }
        @JvmStatic
        fun computeReorderedCount(originalIds: List<Long>, newIds: List<Long>): Int {
            return if (originalIds.size <= 1 || newIds == originalIds) {
                0
            } else {
                newIds.size
            }
        }
        @JvmStatic
        fun computeShuffledCount(originalSize: Int): Int {
            return if (originalSize <= 1) 0 else originalSize
        }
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
