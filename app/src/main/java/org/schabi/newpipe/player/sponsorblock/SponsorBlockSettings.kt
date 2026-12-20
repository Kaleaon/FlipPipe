package org.schabi.newpipe.player.sponsorblock

import android.content.Context
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R

object SponsorBlockSettings {
    @JvmStatic
    fun isEnabled(context: Context): Boolean = PreferenceManager
        .getDefaultSharedPreferences(context)
        .getBoolean(context.getString(R.string.sponsorblock_enabled_key), false)

    @JvmStatic
    fun getEnabledCategories(context: Context): Set<SponsorBlockCategory> {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val categories = LinkedHashSet<SponsorBlockCategory>()
        if (prefs.getBoolean(
                context.getString(R.string.sponsorblock_category_sponsor_key),
                true
            )
        ) {
            categories.add(SponsorBlockCategory.SPONSOR)
        }
        if (prefs.getBoolean(
                context.getString(R.string.sponsorblock_category_music_offtopic_key),
                true
            )
        ) {
            categories.add(SponsorBlockCategory.MUSIC_OFFTOPIC)
        }
        if (prefs.getBoolean(
                context.getString(R.string.sponsorblock_category_intro_key),
                false
            )
        ) {
            categories.add(SponsorBlockCategory.INTRO)
        }
        if (prefs.getBoolean(
                context.getString(R.string.sponsorblock_category_outro_key),
                false
            )
        ) {
            categories.add(SponsorBlockCategory.OUTRO)
        }
        return categories
    }

    @JvmStatic
    fun isShowSkipToastEnabled(context: Context): Boolean = PreferenceManager
        .getDefaultSharedPreferences(context)
        .getBoolean(context.getString(R.string.sponsorblock_show_toast_key), true)

    @JvmStatic
    fun getApiBaseUrl(context: Context): String {
        val defaultUrl = context.getString(R.string.sponsorblock_api_url_default)
        val raw = PreferenceManager
            .getDefaultSharedPreferences(context)
            .getString(context.getString(R.string.sponsorblock_api_url_key), defaultUrl)
            .orEmpty()
        return SponsorBlockClient.normalizeBaseUrl(raw.ifBlank { defaultUrl })
    }
}
