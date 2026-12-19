package org.schabi.newpipe.player.sponsorblock

class SponsorBlockSkipController {
    var currentVideoId: String? = null
        private set

    private var segments: List<SponsorBlockSegment> = emptyList()
    private val skippedSegmentUuids = HashSet<String>()
    private var lastSkippedSegment: SponsorBlockSegment? = null

    fun reset(videoId: String?) {
        currentVideoId = videoId
        segments = emptyList()
        skippedSegmentUuids.clear()
        lastSkippedSegment = null
    }

    fun setSegments(videoId: String, loadedSegments: List<SponsorBlockSegment>): Boolean {
        if (videoId != currentVideoId) {
            return false
        }
        segments = loadedSegments
        return true
    }

    fun getSchedulableSegments(
        enabledCategories: Set<SponsorBlockCategory>
    ): List<SponsorBlockSegment> {
        if (enabledCategories.isEmpty() || segments.isEmpty()) {
            return emptyList()
        }
        return segments.filter { segment ->
            segment.category in enabledCategories && segment.uuid !in skippedSegmentUuids
        }
    }

    fun findActiveSegment(
        positionMs: Long,
        enabledCategories: Set<SponsorBlockCategory>
    ): SponsorBlockSegment? {
        if (enabledCategories.isEmpty() || segments.isEmpty()) {
            return null
        }
        return segments.firstOrNull { segment ->
            segment.category in enabledCategories &&
                segment.uuid !in skippedSegmentUuids &&
                positionMs >= segment.startMs &&
                positionMs < segment.endMs - MIN_REMAINING_SKIP_MS
        }
    }

    fun markSkipped(segment: SponsorBlockSegment): Boolean {
        if (!skippedSegmentUuids.add(segment.uuid)) {
            return false
        }
        lastSkippedSegment = segment
        return true
    }

    fun consumeUndoTarget(): SponsorBlockSegment? {
        val target = lastSkippedSegment ?: return null
        lastSkippedSegment = null
        return target
    }

    fun isUuidSkipped(uuid: String): Boolean = uuid in skippedSegmentUuids

    companion object {
        private const val MIN_REMAINING_SKIP_MS = 250L
    }
}
