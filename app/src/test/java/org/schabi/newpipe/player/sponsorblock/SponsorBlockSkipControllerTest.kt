package org.schabi.newpipe.player.sponsorblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorBlockSkipControllerTest {
    private val sponsorSegment = SponsorBlockSegment(
        uuid = "uuid-sponsor",
        category = SponsorBlockCategory.SPONSOR,
        startMs = 10_000L,
        endMs = 30_000L
    )
    private val introSegment = SponsorBlockSegment(
        uuid = "uuid-intro",
        category = SponsorBlockCategory.INTRO,
        startMs = 0L,
        endMs = 5_000L
    )

    @Test
    fun matchesOnlyEnabledCategoriesAndSkipsOnce() {
        val controller = SponsorBlockSkipController()
        controller.reset("dQw4w9WgXcQ")
        assertTrue(controller.setSegments("dQw4w9WgXcQ", listOf(introSegment, sponsorSegment)))

        val enabled = setOf(SponsorBlockCategory.SPONSOR)
        assertNull(controller.findActiveSegment(2_000L, enabled))
        assertEquals(sponsorSegment, controller.findActiveSegment(10_000L, enabled))
        assertEquals(sponsorSegment, controller.findActiveSegment(20_000L, enabled))

        assertTrue(controller.markSkipped(sponsorSegment))
        assertFalse(controller.markSkipped(sponsorSegment))
        assertNull(controller.findActiveSegment(15_000L, enabled))
    }

    @Test
    fun undoRestoresSegmentStartAndPreventsReskipping() {
        val controller = SponsorBlockSkipController()
        controller.reset("dQw4w9WgXcQ")
        controller.setSegments("dQw4w9WgXcQ", listOf(sponsorSegment))

        assertTrue(controller.markSkipped(sponsorSegment))
        val undoTarget = controller.consumeUndoTarget()
        assertEquals(sponsorSegment, undoTarget)
        assertNull(controller.consumeUndoTarget())

        // Segment UUID remains ignored so playback plays through without re-skipping.
        assertTrue(controller.isUuidSkipped(sponsorSegment.uuid))
        assertNull(
            controller.findActiveSegment(10_000L, setOf(SponsorBlockCategory.SPONSOR))
        )
    }

    @Test
    fun ignoresStaleSegmentsAfterTrackTransition() {
        val controller = SponsorBlockSkipController()
        controller.reset("videoA12345")
        controller.reset("videoB12345")

        assertFalse(controller.setSegments("videoA12345", listOf(sponsorSegment)))
        assertTrue(
            controller.getSchedulableSegments(setOf(SponsorBlockCategory.SPONSOR)).isEmpty()
        )
    }
}
