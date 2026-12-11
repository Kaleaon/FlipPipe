package org.schabi.newpipe.util;

import android.view.KeyEvent;
import android.view.View;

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

    private KeyHelper() {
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
                if (event.getAction() == KeyEvent.ACTION_DOWN
                        && (keyCode == KeyEvent.KEYCODE_MENU
                        || keyCode == KeyEvent.KEYCODE_STAR)) {
                    return v.performLongClick();
                }
                return false;
            });
        }
    }
}
