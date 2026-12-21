/*
 * SPDX-FileCopyrightText: 2026 Kaleaon
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package net.newpipe.app.screen.keypad

import newpipe.shared.generated.resources.Res
import newpipe.shared.generated.resources.keypad_action_call_end
import newpipe.shared.generated.resources.keypad_action_context_menu
import newpipe.shared.generated.resources.keypad_action_cross_screen
import newpipe.shared.generated.resources.keypad_action_del_item
import newpipe.shared.generated.resources.keypad_action_del_player
import newpipe.shared.generated.resources.keypad_action_dpad_center_back
import newpipe.shared.generated.resources.keypad_action_filter
import newpipe.shared.generated.resources.keypad_action_hash_player
import newpipe.shared.generated.resources.keypad_action_hash_search
import newpipe.shared.generated.resources.keypad_action_list_menus
import newpipe.shared.generated.resources.keypad_action_menu_nav
import newpipe.shared.generated.resources.keypad_action_modes
import newpipe.shared.generated.resources.keypad_action_multitap
import newpipe.shared.generated.resources.keypad_action_play_pause
import newpipe.shared.generated.resources.keypad_action_prev_next
import newpipe.shared.generated.resources.keypad_action_search_submit
import newpipe.shared.generated.resources.keypad_action_seek
import newpipe.shared.generated.resources.keypad_action_shuffle_button
import newpipe.shared.generated.resources.keypad_action_soft_enqueue
import newpipe.shared.generated.resources.keypad_action_soft_player
import newpipe.shared.generated.resources.keypad_action_speed
import newpipe.shared.generated.resources.keypad_action_spinner_step
import newpipe.shared.generated.resources.keypad_action_star_player
import newpipe.shared.generated.resources.keypad_key_call_end
import newpipe.shared.generated.resources.keypad_key_context_menu
import newpipe.shared.generated.resources.keypad_key_cross_screen
import newpipe.shared.generated.resources.keypad_key_del_item
import newpipe.shared.generated.resources.keypad_key_del_player
import newpipe.shared.generated.resources.keypad_key_dpad_center_back
import newpipe.shared.generated.resources.keypad_key_filter
import newpipe.shared.generated.resources.keypad_key_hash_player
import newpipe.shared.generated.resources.keypad_key_hash_search
import newpipe.shared.generated.resources.keypad_key_list_menus
import newpipe.shared.generated.resources.keypad_key_menu_nav
import newpipe.shared.generated.resources.keypad_key_modes
import newpipe.shared.generated.resources.keypad_key_multitap
import newpipe.shared.generated.resources.keypad_key_play_pause
import newpipe.shared.generated.resources.keypad_key_prev_next
import newpipe.shared.generated.resources.keypad_key_search_submit
import newpipe.shared.generated.resources.keypad_key_seek
import newpipe.shared.generated.resources.keypad_key_shuffle_button
import newpipe.shared.generated.resources.keypad_key_soft_enqueue
import newpipe.shared.generated.resources.keypad_key_soft_player
import newpipe.shared.generated.resources.keypad_key_speed
import newpipe.shared.generated.resources.keypad_key_spinner_step
import newpipe.shared.generated.resources.keypad_key_star_player
import newpipe.shared.generated.resources.keypad_section_browsing_queue
import newpipe.shared.generated.resources.keypad_section_mini_popup
import newpipe.shared.generated.resources.keypad_section_navigation
import newpipe.shared.generated.resources.keypad_section_playback
import newpipe.shared.generated.resources.keypad_section_search_forms
import org.jetbrains.compose.resources.StringResource

data class KeypadShortcut(
    val id: String,
    val keyRes: StringResource,
    val actionRes: StringResource
)

data class KeypadSection(
    val id: String,
    val titleRes: StringResource,
    val shortcuts: List<KeypadShortcut>
)

/**
 * Single source of truth for FlipPipe's structured keypad cheatsheet,
 * shared between the dedicated Keypad guide screen and About & FAQ.
 */
object KeypadGuideData {
    val sections: List<KeypadSection> = listOf(
        KeypadSection(
            id = "navigation",
            titleRes = Res.string.keypad_section_navigation,
            shortcuts = listOf(
                KeypadShortcut(
                    id = "nav_dpad",
                    keyRes = Res.string.keypad_key_dpad_center_back,
                    actionRes = Res.string.keypad_action_dpad_center_back
                ),
                KeypadShortcut(
                    id = "nav_menu",
                    keyRes = Res.string.keypad_key_menu_nav,
                    actionRes = Res.string.keypad_action_menu_nav
                ),
                KeypadShortcut(
                    id = "nav_hash",
                    keyRes = Res.string.keypad_key_hash_search,
                    actionRes = Res.string.keypad_action_hash_search
                )
            )
        ),
        KeypadSection(
            id = "browsing_queue",
            titleRes = Res.string.keypad_section_browsing_queue,
            shortcuts = listOf(
                KeypadShortcut(
                    id = "browse_context",
                    keyRes = Res.string.keypad_key_context_menu,
                    actionRes = Res.string.keypad_action_context_menu
                ),
                KeypadShortcut(
                    id = "browse_soft",
                    keyRes = Res.string.keypad_key_soft_enqueue,
                    actionRes = Res.string.keypad_action_soft_enqueue
                ),
                KeypadShortcut(
                    id = "browse_del",
                    keyRes = Res.string.keypad_key_del_item,
                    actionRes = Res.string.keypad_action_del_item
                ),
                KeypadShortcut(
                    id = "browse_shuffle_btn",
                    keyRes = Res.string.keypad_key_shuffle_button,
                    actionRes = Res.string.keypad_action_shuffle_button
                ),
                KeypadShortcut(
                    id = "browse_filter",
                    keyRes = Res.string.keypad_key_filter,
                    actionRes = Res.string.keypad_action_filter
                ),
                KeypadShortcut(
                    id = "browse_list_menus",
                    keyRes = Res.string.keypad_key_list_menus,
                    actionRes = Res.string.keypad_action_list_menus
                )
            )
        ),
        KeypadSection(
            id = "search_forms",
            titleRes = Res.string.keypad_section_search_forms,
            shortcuts = listOf(
                KeypadShortcut(
                    id = "form_multitap",
                    keyRes = Res.string.keypad_key_multitap,
                    actionRes = Res.string.keypad_action_multitap
                ),
                KeypadShortcut(
                    id = "form_submit",
                    keyRes = Res.string.keypad_key_search_submit,
                    actionRes = Res.string.keypad_action_search_submit
                ),
                KeypadShortcut(
                    id = "form_spinner",
                    keyRes = Res.string.keypad_key_spinner_step,
                    actionRes = Res.string.keypad_action_spinner_step
                )
            )
        ),
        KeypadSection(
            id = "playback",
            titleRes = Res.string.keypad_section_playback,
            shortcuts = listOf(
                KeypadShortcut(
                    id = "play_pause",
                    keyRes = Res.string.keypad_key_play_pause,
                    actionRes = Res.string.keypad_action_play_pause
                ),
                KeypadShortcut(
                    id = "play_prev_next",
                    keyRes = Res.string.keypad_key_prev_next,
                    actionRes = Res.string.keypad_action_prev_next
                ),
                KeypadShortcut(
                    id = "play_seek",
                    keyRes = Res.string.keypad_key_seek,
                    actionRes = Res.string.keypad_action_seek
                ),
                KeypadShortcut(
                    id = "play_speed",
                    keyRes = Res.string.keypad_key_speed,
                    actionRes = Res.string.keypad_action_speed
                ),
                KeypadShortcut(
                    id = "play_modes",
                    keyRes = Res.string.keypad_key_modes,
                    actionRes = Res.string.keypad_action_modes
                ),
                KeypadShortcut(
                    id = "play_call_end",
                    keyRes = Res.string.keypad_key_call_end,
                    actionRes = Res.string.keypad_action_call_end
                ),
                KeypadShortcut(
                    id = "play_cross_screen",
                    keyRes = Res.string.keypad_key_cross_screen,
                    actionRes = Res.string.keypad_action_cross_screen
                )
            )
        ),
        KeypadSection(
            id = "mini_popup",
            titleRes = Res.string.keypad_section_mini_popup,
            shortcuts = listOf(
                KeypadShortcut(
                    id = "mini_star",
                    keyRes = Res.string.keypad_key_star_player,
                    actionRes = Res.string.keypad_action_star_player
                ),
                KeypadShortcut(
                    id = "mini_hash",
                    keyRes = Res.string.keypad_key_hash_player,
                    actionRes = Res.string.keypad_action_hash_player
                ),
                KeypadShortcut(
                    id = "mini_soft",
                    keyRes = Res.string.keypad_key_soft_player,
                    actionRes = Res.string.keypad_action_soft_player
                ),
                KeypadShortcut(
                    id = "mini_del",
                    keyRes = Res.string.keypad_key_del_player,
                    actionRes = Res.string.keypad_action_del_player
                )
            )
        )
    )
}
