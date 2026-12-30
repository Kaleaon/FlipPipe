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
        ROTATE_BY_TWENTIETH,
        ROTATE_BY_NINETEEN_TWENTIETHS,
        ROTATE_BY_TWENTY_FIRST,
        ROTATE_BY_TWENTY_TWENTY_FIRSTS,
        ROTATE_BY_TWENTY_SECOND,
        ROTATE_BY_TWENTY_ONE_TWENTY_SECONDS,
        ROTATE_BY_TWENTY_THIRD,
        ROTATE_BY_TWENTY_TWO_TWENTY_THIRDS,
        ROTATE_BY_TWENTY_FOURTH,
        ROTATE_BY_TWENTY_THREE_TWENTY_FOURTHS,
        ROTATE_BY_TWENTY_FIFTH,
        ROTATE_BY_TWENTY_FOUR_TWENTY_FIFTHS,
        ROTATE_BY_TWENTY_SIXTH,
        ROTATE_BY_TWENTY_FIVE_TWENTY_SIXTHS,
        ROTATE_BY_TWENTY_SEVENTH,
        ROTATE_BY_TWENTY_SIX_TWENTY_SEVENTHS,
        ROTATE_BY_TWENTY_EIGHTH,
        ROTATE_BY_TWENTY_SEVEN_TWENTY_EIGHTHS,
        ROTATE_BY_TWENTY_NINTH,
        ROTATE_BY_TWENTY_EIGHT_TWENTY_NINTHS,
        ROTATE_BY_THIRTIETH,
        ROTATE_BY_TWENTY_NINE_THIRTIETHS,
        ROTATE_BY_THIRTY_FIRST,
        ROTATE_BY_THIRTY_THIRTY_FIRSTS,
        ROTATE_BY_THIRTY_SECOND,
        ROTATE_BY_THIRTY_ONE_THIRTY_SECONDS,
        ROTATE_BY_THIRTY_THIRD,
        ROTATE_BY_THIRTY_TWO_THIRTY_THIRDS,
        ROTATE_BY_THIRTY_FOURTH,
        ROTATE_BY_THIRTY_THREE_THIRTY_FOURTHS,
        ROTATE_BY_THIRTY_FIFTH,
        ROTATE_BY_THIRTY_FOUR_THIRTY_FIFTHS,
        ROTATE_BY_THIRTY_SIXTH,
        ROTATE_BY_THIRTY_FIVE_THIRTY_SIXTHS,
        ROTATE_BY_THIRTY_SEVENTH,
        ROTATE_BY_THIRTY_SIX_THIRTY_SEVENTHS,
        ROTATE_BY_THIRTY_EIGHTH,
        ROTATE_BY_THIRTY_SEVEN_THIRTY_EIGHTHS,
        ROTATE_BY_THIRTY_NINTH,
        ROTATE_BY_THIRTY_EIGHT_THIRTY_NINTHS,
        ROTATE_BY_FORTIETH,
        ROTATE_BY_THIRTY_NINE_FORTIETHS,
        ROTATE_BY_FORTY_FIRST,
        ROTATE_BY_FORTY_FORTY_FIRSTS,
        ROTATE_BY_FORTY_SECOND,
        ROTATE_BY_FORTY_ONE_FORTY_SECONDS,
        ROTATE_BY_FORTY_THIRD,
        ROTATE_BY_FORTY_TWO_FORTY_THIRDS,
        ROTATE_BY_FORTY_FOURTH,
        ROTATE_BY_FORTY_THREE_FORTY_FOURTHS,
        ROTATE_BY_FORTY_FIFTH,
        ROTATE_BY_FORTY_FOUR_FORTY_FIFTHS,
        ROTATE_BY_FORTY_SIXTH,
        ROTATE_BY_FORTY_FIVE_FORTY_SIXTHS,
        ROTATE_BY_FORTY_SEVENTH,
        ROTATE_BY_FORTY_SIX_FORTY_SEVENTHS,
        ROTATE_BY_FORTY_EIGHTH,
        ROTATE_BY_FORTY_SEVEN_FORTY_EIGHTHS,
        ROTATE_BY_FORTY_NINTH,
        ROTATE_BY_FORTY_EIGHT_FORTY_NINTHS,
        ROTATE_BY_FIFTIETH,
        ROTATE_BY_FORTY_NINE_FIFTIETHS,
        ROTATE_BY_FIFTY_FIRST,
        ROTATE_BY_FIFTY_FIFTY_FIRSTS,
        ROTATE_BY_FIFTY_SECOND,
        ROTATE_BY_FIFTY_ONE_FIFTY_SECONDS,
        ROTATE_BY_FIFTY_THIRD,
        ROTATE_BY_FIFTY_TWO_FIFTY_THIRDS,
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

    /** Removes watched streams in the background; survives fragment destruction
     * as it is not disposed when the ViewModel is cleared (to fix #8888). */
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

    /** Removes duplicate streams from the playlist. */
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
    fun reversePlaylist(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.REVERSE) { streams ->
            streams.reversed().map { it.streamId }
        }
    }
    fun shufflePlaylist(playlistId: Long) {
        mutatePlaylist(playlistId, BulkOperation.SHUFFLE) { streams ->
            val shuffledIds = streams.shuffled().map { it.streamId }
            Pair(shuffledIds, computeShuffledCount(streams.size))
        }
    }
    fun spreadArtists(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.SPREAD_ARTISTS) { streams ->
            ArtistSpreadHelper.spread(streams, null, ::artistKey)
                .map { it.streamId }
        }
    }
    fun groupArtists(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.GROUP_ARTISTS) { streams ->
            streams.withIndex()
                .groupBy { (index, entry) ->
                    artistKey(entry) ?: "\u0000unknown-$index"
                }
                .values.flatten().map { it.value.streamId }
        }
    }
    fun moveFirstTrackToEnd(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.MOVE_FIRST_TO_END) { streams ->
            if (streams.size <= 1) {
                streams.map { it.streamId }
            } else {
                (streams.drop(1) + streams.first()).map { it.streamId }
            }
        }
    }
    fun moveLastTrackToStart(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.MOVE_LAST_TO_START) { streams ->
            if (streams.size <= 1) {
                streams.map { it.streamId }
            } else {
                (listOf(streams.last()) + streams.dropLast(1)).map { it.streamId }
            }
        }
    }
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

    fun rotatePlaylistByTwentieth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTIETH) { streams ->
            val twentieth = streams.size / 20
            if (twentieth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(twentieth) + streams.take(twentieth)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByNineteenTwentieths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_NINETEEN_TWENTIETHS) { streams ->
            val twentieth = streams.size / 20
            if (twentieth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - twentieth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByTwentyFirst(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_FIRST) { s ->
            val part = s.size / 21
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByTwentyTwentyFirsts(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_TWENTY_FIRSTS) { streams ->
            val twentyFirst = streams.size / 21
            if (twentyFirst == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - twentyFirst
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByTwentySecond(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_SECOND) { s ->
            val part = s.size / 22
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByTwentyOneTwentySeconds(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_ONE_TWENTY_SECONDS) { streams ->
            val twentySecond = streams.size / 22
            if (twentySecond == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - twentySecond
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }
    fun rotatePlaylistByTwentyThird(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_THIRD) { s ->
            val part = s.size / 23
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByTwentyTwoTwentyThirds(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_TWO_TWENTY_THIRDS) { streams ->
            val twentyThird = streams.size / 23
            if (twentyThird == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - twentyThird
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByTwentyFourth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_FOURTH) { streams ->
            val twentyFourth = streams.size / 24
            if (twentyFourth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(twentyFourth) + streams.take(twentyFourth)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByTwentyThreeTwentyFourths(playlistId: Long) {
        reorderPlaylist(
            playlistId,
            BulkOperation.ROTATE_BY_TWENTY_THREE_TWENTY_FOURTHS
        ) { streams ->
            val twentyFourth = streams.size / 24
            if (twentyFourth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - twentyFourth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByTwentyFifth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_FIFTH) { streams ->
            val twentyFifth = streams.size / 25
            if (twentyFifth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(twentyFifth) + streams.take(twentyFifth)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByTwentyFourTwentyFifths(playlistId: Long) {
        reorderPlaylist(
            playlistId,
            BulkOperation.ROTATE_BY_TWENTY_FOUR_TWENTY_FIFTHS
        ) { streams ->
            val twentyFifth = streams.size / 25
            if (twentyFifth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - twentyFifth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByTwentySixth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_SIXTH) { streams ->
            val twentySixth = streams.size / 26
            if (twentySixth == 0) {
                streams.map { it.streamId }
            } else {
                (streams.drop(twentySixth) + streams.take(twentySixth)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByTwentyFiveTwentySixths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_FIVE_TWENTY_SIXTHS) { s ->
            val part = s.size / 26
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByTwentySeventh(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_SEVENTH) { s ->
            val part = s.size / 27
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByTwentySixTwentySevenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_SIX_TWENTY_SEVENTHS) { s ->
            val part = s.size / 27
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByTwentyEighth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_EIGHTH) { s ->
            val part = s.size / 28
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByTwentySevenTwentyEighths(playlistId: Long) {
        reorderPlaylist(
            playlistId,
            BulkOperation.ROTATE_BY_TWENTY_SEVEN_TWENTY_EIGHTHS
        ) { streams ->
            val twentyEighth = streams.size / 28
            if (twentyEighth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - twentyEighth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByTwentyNinth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_NINTH) { s ->
            val part = s.size / 29
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByTwentyEightTwentyNinths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_TWENTY_EIGHT_TWENTY_NINTHS) { s ->
            val part = s.size / 29
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtieth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTIETH) { s ->
            val part = s.size / 30
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByTwentyNineThirtieths(playlistId: Long) {
        reorderPlaylist(
            playlistId,
            BulkOperation.ROTATE_BY_TWENTY_NINE_THIRTIETHS
        ) { streams ->
            val thirtieth = streams.size / 30
            if (thirtieth == 0) {
                streams.map { it.streamId }
            } else {
                val split = streams.size - thirtieth
                (streams.drop(split) + streams.take(split)).map { it.streamId }
            }
        }
    }

    fun rotatePlaylistByThirtyFirst(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_FIRST) { s ->
            val part = s.size / 31
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtyThirtyFirsts(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_THIRTY_FIRSTS) { s ->
            val part = s.size / 31
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtySecond(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_SECOND) { s ->
            val part = s.size / 32
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtyOneThirtySeconds(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_ONE_THIRTY_SECONDS) { s ->
            val part = s.size / 32
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtyThird(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_THIRD) { s ->
            val part = s.size / 33
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtyTwoThirtyThirds(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_TWO_THIRTY_THIRDS) { s ->
            val part = s.size / 33
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByThirtyFourth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_FOURTH) { streams ->
            val part = streams.size / 34
            (streams.drop(part) + streams.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtyThreeThirtyFourths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_THREE_THIRTY_FOURTHS) { s ->
            val part = s.size / 34
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByThirtyFifth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_FIFTH) { streams ->
            val part = streams.size / 35
            (streams.drop(part) + streams.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtyFourThirtyFifths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_FOUR_THIRTY_FIFTHS) { s ->
            val part = s.size / 35
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByThirtySixth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_SIXTH) { s ->
            val part = s.size / 36
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtyFiveThirtySixths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_FIVE_THIRTY_SIXTHS) { s ->
            val part = s.size / 36
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByThirtySeventh(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_SEVENTH) { s ->
            val part = s.size / 37
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtySixThirtySevenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_SIX_THIRTY_SEVENTHS) { s ->
            val part = s.size / 37
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByThirtyEighth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_EIGHTH) { s ->
            val part = s.size / 38
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtySevenThirtyEighths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_SEVEN_THIRTY_EIGHTHS) { s ->
            val part = s.size / 38
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByThirtyNinth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_NINTH) { s ->
            val part = s.size / 39
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtyEightThirtyNinths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_EIGHT_THIRTY_NINTHS) { s ->
            val part = s.size / 39
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFortieth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTIETH) { s ->
            val part = s.size / 40
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByThirtyNineFortieths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_THIRTY_NINE_FORTIETHS) { s ->
            val part = s.size / 40
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFortyFirst(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_FIRST) { s ->
            val part = s.size / 41
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortyFortyFirsts(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_FORTY_FIRSTS) { s ->
            val part = s.size / 41
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortySecond(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_SECOND) { s ->
            val part = s.size / 42
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortyOneFortySeconds(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_ONE_FORTY_SECONDS) { s ->
            val part = s.size / 42
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortyThird(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_THIRD) { s ->
            val part = s.size / 43
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortyTwoFortyThirds(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_TWO_FORTY_THIRDS) { s ->
            val part = s.size / 43
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortyFourth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_FOURTH) { s ->
            val part = s.size / 44
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortyThreeFortyFourths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_THREE_FORTY_FOURTHS) { s ->
            val part = s.size / 44
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortyFifth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_FIFTH) { s ->
            val part = s.size / 45
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortyFourFortyFifths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_FOUR_FORTY_FIFTHS) { s ->
            val part = s.size / 45
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortySixth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_SIXTH) { s ->
            val part = s.size / 46
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortyFiveFortySixths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_FIVE_FORTY_SIXTHS) { s ->
            val part = s.size / 46
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }

    fun rotatePlaylistByFortySeventh(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_SEVENTH) { s ->
            val part = s.size / 47
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFortySixFortySevenths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_SIX_FORTY_SEVENTHS) { s ->
            val part = s.size / 47
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFortyEighth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_EIGHTH) { s ->
            val part = s.size / 48
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFortySevenFortyEighths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_SEVEN_FORTY_EIGHTHS) { s ->
            val part = s.size / 48
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFortyNinth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_NINTH) { s ->
            val part = s.size / 49
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFortyEightFortyNinths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_EIGHT_FORTY_NINTHS) { s ->
            val part = s.size / 49
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFiftieth(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIFTIETH) { s ->
            val part = s.size / 50
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFortyNineFiftieths(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FORTY_NINE_FIFTIETHS) { s ->
            val part = s.size / 50
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFiftyFirst(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIFTY_FIRST) { s ->
            val part = s.size / 51
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFiftyFiftyFirsts(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIFTY_FIFTY_FIRSTS) { s ->
            val part = s.size / 51
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFiftySecond(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIFTY_SECOND) { s ->
            val part = s.size / 52
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFiftyOneFiftySeconds(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIFTY_ONE_FIFTY_SECONDS) { s ->
            val part = s.size / 52
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFiftyThird(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIFTY_THIRD) { s ->
            val part = s.size / 53
            (s.drop(part) + s.take(part)).map { it.streamId }
        }
    }
    fun rotatePlaylistByFiftyTwoFiftyThirds(playlistId: Long) {
        reorderPlaylist(playlistId, BulkOperation.ROTATE_BY_FIFTY_TWO_FIFTY_THIRDS) { s ->
            val part = s.size / 53
            val split = if (part == 0) 0 else s.size - part
            (s.drop(split) + s.take(split)).map { it.streamId }
        }
    }
    fun removeShortTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_SHORT_TRACKS) { streams ->
            streams.filter {
                val duration = it.streamEntity.duration
                duration <= 0 || duration >= 60
            }.map { it.streamId }
        }
    }
    fun removeMediumTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_MEDIUM_TRACKS) { streams ->
            streams.filter {
                val duration = it.streamEntity.duration
                duration <= 0 || duration < 60 || duration > 600
            }.map { it.streamId }
        }
    }
    fun removeLongTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_LONG_TRACKS) { streams ->
            streams.filter {
                val duration = it.streamEntity.duration
                duration <= 0 || duration <= 600
            }.map { it.streamId }
        }
    }
    fun removeLiveTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_LIVE_TRACKS) { streams ->
            streams.filter {
                it.streamEntity.duration > 0
            }.map { it.streamId }
        }
    }
    fun keepOneTrackPerArtist(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONE_PER_ARTIST) { streams ->
            val seenArtists = mutableSetOf<String>()
            streams.filter { entry ->
                val artist = artistKey(entry)
                artist == null || seenArtists.add(artist)
            }.map { it.streamId }
        }
    }
    fun removeDuplicateTitles(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.REMOVE_DUPLICATE_TITLES) { streams ->
            val seenTitles = mutableSetOf<String>()
            streams.filter { entry ->
                val title = entry.streamEntity.title.trim().lowercase()
                title.isEmpty() || seenTitles.add(title)
            }.map { it.streamId }
        }
    }

    /** FlipPipe: keeps only first track per duration; unknown kept. */
    fun keepOneTrackPerDuration(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONE_PER_DURATION) { streams ->
            val seenDurations = mutableSetOf<Long>()
            streams.filter { entry ->
                val duration = entry.streamEntity.duration
                duration <= 0 || seenDurations.add(duration.toLong())
            }.map { it.streamId }
        }
    }

    /** FlipPipe: keeps only short streams (under a minute); caller confirms. */
    fun keepOnlyShortTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_SHORT_TRACKS) { streams ->
            streams.filter {
                val duration = it.streamEntity.duration
                duration in 1 until 60
            }.map { it.streamId }
        }
    }

    /** FlipPipe: keeps only medium streams (one to ten minutes); caller confirms. */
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
     * FlipPipe: keeps only streams with no stream link (blank url),
     * removing every openable track; complement of
     * remove-no-stream-link-tracks. Caller confirms first.
     */
    fun keepOnlyNoStreamLinkTracks(playlistId: Long) {
        filterPlaylist(playlistId, BulkOperation.KEEP_ONLY_NO_STREAM_LINK_TRACKS) { streams ->
            streams.filter { entry ->
                entry.streamEntity.url.isBlank()
            }.map { it.streamId }
        }
    }

    /** FlipPipe: removes streams with no watch history; caller confirms. */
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
