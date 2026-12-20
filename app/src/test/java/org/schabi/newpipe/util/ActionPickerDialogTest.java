package org.schabi.newpipe.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.DialogInterface;
import android.view.KeyEvent;

import org.junit.Test;
import org.schabi.newpipe.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

public class ActionPickerDialogTest {

    @Test
    public void formatLabelsPrefixesOneThroughNineWhenAtMostNineEntries() {
        final List<ActionPickerDialog.Entry> entries = Arrays.asList(
                ActionPickerDialog.Entry.of("All related", () -> { }),
                ActionPickerDialog.Entry.of("Shortest 25", () -> { }),
                ActionPickerDialog.Entry.of("Longest 25", () -> { })
        );

        final CharSequence[] formatted = ActionPickerDialog.formatLabels(entries);

        assertArrayEquals(
                new CharSequence[]{
                        " 1.  All related",
                        " 2.  Shortest 25",
                        " 3.  Longest 25"
                },
                formatted
        );
    }

    @Test
    public void formatLabelsOmitsPrefixWhenMoreThanNineEntries() {
        final List<ActionPickerDialog.Entry> entries = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            entries.add(ActionPickerDialog.Entry.of("Item " + i, () -> { }));
        }

        final CharSequence[] formatted = ActionPickerDialog.formatLabels(entries);

        assertEquals(10, formatted.length);
        assertEquals("Item 1", formatted[0]);
        assertEquals("Item 10", formatted[9]);
    }

    @Test
    public void keyListenerDigitPressDismissesAndRunsMatchingEntry() {
        final AtomicInteger ran = new AtomicInteger(-1);
        final List<ActionPickerDialog.Entry> entries = Arrays.asList(
                ActionPickerDialog.Entry.of("First", () -> ran.set(0)),
                ActionPickerDialog.Entry.of("Second", () -> ran.set(1)),
                ActionPickerDialog.Entry.of("Third", () -> ran.set(2))
        );
        final DialogInterface dialog = mock(DialogInterface.class);
        final KeyEvent event = mock(KeyEvent.class);
        when(event.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        when(event.getRepeatCount()).thenReturn(0);

        final DialogInterface.OnKeyListener listener =
                ActionPickerDialog.createKeyListener(entries);

        assertTrue(listener.onKey(dialog, KeyEvent.KEYCODE_2, event));
        verify(dialog, times(1)).dismiss();
        assertEquals(1, ran.get());
    }

    @Test
    public void keyListenerHeldDigitRepeatIsConsumedAndIgnored() {
        final AtomicInteger count = new AtomicInteger(0);
        final List<ActionPickerDialog.Entry> entries = Arrays.asList(
                ActionPickerDialog.Entry.of("First", count::incrementAndGet)
        );
        final DialogInterface dialog = mock(DialogInterface.class);
        final KeyEvent repeatEvent = mock(KeyEvent.class);
        when(repeatEvent.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        when(repeatEvent.getRepeatCount()).thenReturn(1);

        final DialogInterface.OnKeyListener listener =
                ActionPickerDialog.createKeyListener(entries);

        assertTrue(listener.onKey(dialog, KeyEvent.KEYCODE_1, repeatEvent));
        verify(dialog, never()).dismiss();
        assertEquals(0, count.get());
    }

    @Test
    public void keyListenerOutOfRangeDigitIsConsumedWithoutAction() {
        final AtomicInteger count = new AtomicInteger(0);
        final List<ActionPickerDialog.Entry> entries = Arrays.asList(
                ActionPickerDialog.Entry.of("First", count::incrementAndGet),
                ActionPickerDialog.Entry.of("Second", count::incrementAndGet)
        );
        final DialogInterface dialog = mock(DialogInterface.class);
        final KeyEvent event = mock(KeyEvent.class);
        when(event.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        when(event.getRepeatCount()).thenReturn(0);

        final DialogInterface.OnKeyListener listener =
                ActionPickerDialog.createKeyListener(entries);

        assertTrue(listener.onKey(dialog, KeyEvent.KEYCODE_6, event));
        verify(dialog, never()).dismiss();
        assertEquals(0, count.get());
    }

    @Test
    public void keyListenerDigitKeyUpIsConsumedWithoutAction() {
        final AtomicInteger count = new AtomicInteger(0);
        final List<ActionPickerDialog.Entry> entries = Arrays.asList(
                ActionPickerDialog.Entry.of("First", count::incrementAndGet)
        );
        final DialogInterface dialog = mock(DialogInterface.class);
        final KeyEvent upEvent = mock(KeyEvent.class);
        when(upEvent.getAction()).thenReturn(KeyEvent.ACTION_UP);
        when(upEvent.getRepeatCount()).thenReturn(0);

        final DialogInterface.OnKeyListener listener =
                ActionPickerDialog.createKeyListener(entries);

        assertTrue(listener.onKey(dialog, KeyEvent.KEYCODE_1, upEvent));
        verify(dialog, never()).dismiss();
        assertEquals(0, count.get());
    }

    @Test
    public void keyListenerNonDigitKeysPassThrough() {
        final List<ActionPickerDialog.Entry> entries = Arrays.asList(
                ActionPickerDialog.Entry.of("First", () -> { })
        );
        final DialogInterface dialog = mock(DialogInterface.class);
        final KeyEvent event = mock(KeyEvent.class);
        when(event.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        when(event.getRepeatCount()).thenReturn(0);

        final DialogInterface.OnKeyListener listener =
                ActionPickerDialog.createKeyListener(entries);

        assertFalse(listener.onKey(dialog, KeyEvent.KEYCODE_DPAD_DOWN, event));
        assertFalse(listener.onKey(dialog, KeyEvent.KEYCODE_DPAD_CENTER, event));
        assertFalse(listener.onKey(dialog, KeyEvent.KEYCODE_BACK, event));
        assertFalse(listener.onKey(dialog, KeyEvent.KEYCODE_0, event));
    }

    @Test
    public void buildModeEntriesMapsFourModesInExpectedOrder() {
        final Context context = mock(Context.class);
        when(context.getString(R.string.play)).thenReturn("Play");
        when(context.getString(R.string.enqueue_stream)).thenReturn("Enqueue");
        when(context.getString(R.string.enqueue_next_stream)).thenReturn("Enqueue next");
        when(context.getString(R.string.shuffle)).thenReturn("Shuffle");

        final List<ActionPickerDialog.PlayMode> dispatched = new ArrayList<>();
        final ActionPickerDialog.PlaySlice slice =
                ActionPickerDialog.PlaySlice.of("Shortest 25", dispatched::add);

        final List<ActionPickerDialog.Entry> modes =
                ActionPickerDialog.buildModeEntries(context, slice);

        assertEquals(4, modes.size());
        assertEquals("Play", modes.get(0).getLabel());
        assertEquals("Enqueue", modes.get(1).getLabel());
        assertEquals("Enqueue next", modes.get(2).getLabel());
        assertEquals("Shuffle", modes.get(3).getLabel());

        for (final ActionPickerDialog.Entry entry : modes) {
            entry.run();
        }
        assertEquals(
                Arrays.asList(
                        ActionPickerDialog.PlayMode.PLAY,
                        ActionPickerDialog.PlayMode.ENQUEUE,
                        ActionPickerDialog.PlayMode.ENQUEUE_NEXT,
                        ActionPickerDialog.PlayMode.SHUFFLE
                ),
                dispatched
        );
    }

    @Test
    public void formatLabelsArrayPrefixesWhenAtMostNine() {
        final CharSequence[] formatted = ActionPickerDialog.formatLabels(
                new CharSequence[]{"Most played", "Last played"}
        );

        assertArrayEquals(
                new CharSequence[]{" 1.  Most played", " 2.  Last played"},
                formatted
        );
    }

    @Test
    public void indexKeyListenerDismissesAndInvokesConsumer() {
        final AtomicInteger selected = new AtomicInteger(-1);
        final IntConsumer consumer = selected::set;
        final DialogInterface dialog = mock(DialogInterface.class);
        final KeyEvent event = mock(KeyEvent.class);
        when(event.getAction()).thenReturn(KeyEvent.ACTION_DOWN);
        when(event.getRepeatCount()).thenReturn(0);

        final DialogInterface.OnKeyListener listener =
                ActionPickerDialog.createIndexKeyListener(3, consumer);

        assertTrue(listener.onKey(dialog, KeyEvent.KEYCODE_3, event));
        verify(dialog, times(1)).dismiss();
        assertEquals(2, selected.get());
    }
}
