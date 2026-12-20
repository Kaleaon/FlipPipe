package org.schabi.newpipe.player.sponsorblock

import androidx.annotation.StringRes
import kotlin.math.roundToLong
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.schabi.newpipe.R

enum class SponsorBlockCategory(
    val apiName: String,
    @StringRes val labelResId: Int
) {
    SPONSOR("sponsor", R.string.sponsorblock_category_sponsor_title),
    MUSIC_OFFTOPIC("music_offtopic", R.string.sponsorblock_category_music_offtopic_title),
    INTRO("intro", R.string.sponsorblock_category_intro_title),
    OUTRO("outro", R.string.sponsorblock_category_outro_title);

    companion object {
        @JvmStatic
        fun fromApiName(apiName: String): SponsorBlockCategory? = entries.firstOrNull { it.apiName == apiName }
    }
}

data class SponsorBlockSegment(
    val uuid: String,
    val category: SponsorBlockCategory,
    val startMs: Long,
    val endMs: Long
)

@Serializable
internal data class HashPrefixVideoResponse(
    @SerialName("videoID")
    val videoId: String = "",
    @SerialName("segments")
    val segments: List<ApiSegment> = emptyList()
)

@Serializable
internal data class ApiSegment(
    @SerialName("segment")
    val segment: List<Double> = emptyList(),
    @SerialName("UUID")
    val uuid: String = "",
    @SerialName("category")
    val category: String = "",
    @SerialName("actionType")
    val actionType: String = "skip"
)

object SponsorBlockParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @JvmStatic
    fun parseHashPrefixResponse(
        responseBody: String,
        targetVideoId: String
    ): List<SponsorBlockSegment> {
        if (responseBody.isBlank() || targetVideoId.isBlank()) {
            return emptyList()
        }

        val videos = try {
            json.decodeFromString<List<HashPrefixVideoResponse>>(responseBody)
        } catch (_: Exception) {
            return emptyList()
        }

        val matchingVideo = videos.firstOrNull { it.videoId == targetVideoId }
            ?: return emptyList()

        return matchingVideo.segments
            .mapNotNull { apiSegment -> toDomainSegment(apiSegment) }
            .sortedBy { it.startMs }
    }

    private fun toDomainSegment(apiSegment: ApiSegment): SponsorBlockSegment? {
        if (apiSegment.actionType != "skip" || apiSegment.uuid.isBlank()) {
            return null
        }
        val category = SponsorBlockCategory.fromApiName(apiSegment.category) ?: return null
        if (apiSegment.segment.size < 2) {
            return null
        }
        val startSeconds = apiSegment.segment[0]
        val endSeconds = apiSegment.segment[1]
        if (!startSeconds.isFinite() || !endSeconds.isFinite()) {
            return null
        }
        val startMs = (startSeconds * 1000.0).roundToLong()
        val endMs = (endSeconds * 1000.0).roundToLong()
        if (startMs < 0L || endMs <= startMs) {
            return null
        }
        return SponsorBlockSegment(
            uuid = apiSegment.uuid,
            category = category,
            startMs = startMs,
            endMs = endMs
        )
    }
}
