package org.schabi.newpipe.util;

import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.widget.PopupMenu;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.player.PlayerType;
import org.schabi.newpipe.player.helper.PlayerHolder;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;

/*
 * KeyHelper.java is part of FlipPipe, a fork of NewPipe.
 *
 * NewPipe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * NewPipe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with NewPipe.  If not, see <http://www.gnu.org/licenses/>.
 */

/**
 * FlipPipe: keypad equivalents for touch-only interactions. Flip phones
 * have no long-press, so the Menu key (or *) on a focused view runs the
 * same action as long-pressing it.
 */
public final class KeyHelper {

    private static final int MENU_MOVE_UP = 1;
    private static final int MENU_MOVE_DOWN = 2;
    private static final int MENU_REMOVE = 3;

    private KeyHelper() {
    }

    /**
     * Whether a key event is the context key (Menu or *) being pressed.
     * This is the keypad equivalent of long-press and of opening an
     * item's context menu.
     *
     * @param keyCode the key code from the key listener
     * @param event   the key event from the key listener
     * @return true if Menu or * was pressed down
     */
    public static boolean isContextKey(final int keyCode, final KeyEvent event) {
        return event.getAction() == KeyEvent.ACTION_DOWN
                && (keyCode == KeyEvent.KEYCODE_MENU
                || keyCode == KeyEvent.KEYCODE_STAR);
    }

    /**
     * Show a Move up / Move down (and optionally Remove) popup anchored
     * at a focused list item. This is the keypad equivalent of the
     * drag-handle reordering and swipe-to-delete that several lists
     * only offer by touch. Move entries are omitted at the ends of
     * the list.
     *
     * @param anchor      the focused item view to anchor the popup at
     * @param canMoveUp   whether the item can move up
     * @param canMoveDown whether the item can move down
     * @param moveUp      run when Move up is chosen
     * @param moveDown    run when Move down is chosen
     * @param remove      run when Remove is chosen, or null for no entry
     */
    public static void showReorderPopup(final View anchor,
                                        final boolean canMoveUp,
                                        final boolean canMoveDown,
                                        final Runnable moveUp,
                                        final Runnable moveDown,
                                        final Runnable remove) {
        final PopupMenu popupMenu = new PopupMenu(anchor.getContext(), anchor);
        if (canMoveUp) {
            popupMenu.getMenu().add(0, MENU_MOVE_UP, 0, R.string.move_up);
        }
        if (canMoveDown) {
            popupMenu.getMenu().add(0, MENU_MOVE_DOWN, 1, R.string.move_down);
        }
        if (remove != null) {
            popupMenu.getMenu().add(0, MENU_REMOVE, 2, R.string.remove);
        }
        popupMenu.setOnMenuItemClickListener(menuItem -> {
            switch (menuItem.getItemId()) {
                case MENU_MOVE_UP:
                    moveUp.run();
                    return true;
                case MENU_MOVE_DOWN:
                    moveDown.run();
                    return true;
                case MENU_REMOVE:
                    remove.run();
                    return true;
                default:
                    return false;
            }
        });
        popupMenu.show();
    }

    /**
     * FlipPipe: soft keys build the music queue from a focused stream
     * item - left enqueues it, right enqueues it next - without opening
     * the context dialog for every track. While the popup player is up
     * the soft keys keep their popup position/size job, so they fall
     * through then, as they do for non-playable stream types.
     *
     * @param context the context to enqueue from
     * @param item    the focused stream, or null if none is bound
     * @param left    {@code true} for the left soft key, {@code false}
     *                for the right soft key
     * @return {@code true} if the stream was enqueued; {@code false}
     *         lets the key fall through to the activity
     */
    public static boolean enqueueOnSoftKey(final Context context,
                                           final StreamInfoItem item,
                                           final boolean left) {
        if (item == null
                || PlayerHolder.getInstance().getType() == PlayerType.POPUP) {
            return false;
        }
        switch (item.getStreamType()) {
            case AUDIO_STREAM:
            case VIDEO_STREAM:
            case LIVE_STREAM:
            case AUDIO_LIVE_STREAM:
            case POST_LIVE_STREAM:
            case POST_LIVE_AUDIO_STREAM:
                break;
            case NONE:
            default:
                return false;
        }
        if (left) {
            NavigationHelper.enqueueOnPlayer(context, new SinglePlayQueue(item));
        } else {
            NavigationHelper.enqueueNextOnPlayer(context, new SinglePlayQueue(item));
        }
        return true;
    }

    /**
     * Make Menu/* on each given view perform its long-click action.
     * Views without a long-click action let the key fall through, since
     * {@link View#performLongClick()} returns false for them.
     *
     * @param views the views whose long-press action gets a key equivalent
     */
    public static void installLongClickKey(final View... views) {
        for (final View view : views) {
            view.setOnKeyListener((v, keyCode, event) -> {
                if (isContextKey(keyCode, event)) {
                    return v.performLongClick();
                }
                return false;
            });
        }
    }
}
