package org.schabi.newpipe.local.playlist

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalPlaylistBulkOperationsTest {

    @Test
    fun allOneHundredTwentyThreeBulkOperationsAreDefined() {
        assertEquals(123, LocalPlaylistViewModel.BulkOperation.entries.size)
    }

    @Test
    fun computeRemovedCountHandlesRemovalsAndNoOp() {
        assertEquals(3, LocalPlaylistViewModel.computeRemovedCount(5, 2))
        assertEquals(0, LocalPlaylistViewModel.computeRemovedCount(5, 5))
        assertEquals(0, LocalPlaylistViewModel.computeRemovedCount(2, 5))
    }

    @Test
    fun computeReorderedCountDetectsAlreadyOrderedAndSmallLists() {
        assertEquals(0, LocalPlaylistViewModel.computeReorderedCount(emptyList(), emptyList()))
        assertEquals(0, LocalPlaylistViewModel.computeReorderedCount(listOf(1L), listOf(1L)))
        assertEquals(
            0,
            LocalPlaylistViewModel.computeReorderedCount(listOf(1L, 2L, 3L), listOf(1L, 2L, 3L))
        )
        assertEquals(
            3,
            LocalPlaylistViewModel.computeReorderedCount(listOf(1L, 2L, 3L), listOf(3L, 2L, 1L))
        )
    }

    @Test
    fun computeShuffledCountHandlesEmptySingleAndMultiple() {
        assertEquals(0, LocalPlaylistViewModel.computeShuffledCount(0))
        assertEquals(0, LocalPlaylistViewModel.computeShuffledCount(1))
        assertEquals(4, LocalPlaylistViewModel.computeShuffledCount(4))
    }

    @Test
    fun workStateSuccessCarriesOperationAndCount() {
        val state = LocalPlaylistViewModel.WorkState.Success(
            LocalPlaylistViewModel.BulkOperation.REMOVE_DUPLICATES,
            2
        )
        assertEquals(LocalPlaylistViewModel.BulkOperation.REMOVE_DUPLICATES, state.operation)
        assertEquals(2, state.affectedCount)
    }
}
