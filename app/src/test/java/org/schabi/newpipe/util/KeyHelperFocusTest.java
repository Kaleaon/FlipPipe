package org.schabi.newpipe.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;

import androidx.recyclerview.widget.RecyclerView;

import org.junit.Test;

public class KeyHelperFocusTest {

    @Test
    public void clampPositionHandlesEmptyAndBounds() {
        assertEquals(RecyclerView.NO_POSITION, KeyHelper.clampPosition(0, 0));
        assertEquals(RecyclerView.NO_POSITION, KeyHelper.clampPosition(2, -1));
        assertEquals(0, KeyHelper.clampPosition(-3, 4));
        assertEquals(0, KeyHelper.clampPosition(0, 1));
        assertEquals(2, KeyHelper.clampPosition(2, 5));
        assertEquals(3, KeyHelper.clampPosition(4, 4));
    }

    @Test
    public void clampAdapterPositionAppliesHeaderOffset() {
        assertEquals(RecyclerView.NO_POSITION, KeyHelper.clampAdapterPosition(0, 0, 1));
        assertEquals(1, KeyHelper.clampAdapterPosition(0, 3, 1));
        assertEquals(3, KeyHelper.clampAdapterPosition(3, 3, 1));
        assertEquals(2, KeyHelper.clampAdapterPosition(2, 5, 0));
        assertEquals(0, KeyHelper.clampAdapterPosition(-1, 2, -2));
    }

    @Test
    public void isFocusInOrUnanchoredRespectsExternalLeafControls() {
        final Activity activity = mock(Activity.class);
        final RecyclerView recyclerView = mock(RecyclerView.class);

        final View child = mock(View.class);
        when(recyclerView.getFocusedChild()).thenReturn(child);
        assertTrue(KeyHelper.isFocusInOrUnanchored(activity, recyclerView));

        when(recyclerView.getFocusedChild()).thenReturn(null);
        when(recyclerView.hasFocus()).thenReturn(false);
        when(activity.getCurrentFocus()).thenReturn(null);
        assertTrue(KeyHelper.isFocusInOrUnanchored(activity, recyclerView));

        final ViewGroup container = mock(ViewGroup.class);
        when(activity.getCurrentFocus()).thenReturn(container);
        assertTrue(KeyHelper.isFocusInOrUnanchored(activity, recyclerView));

        final Button toolbarButton = mock(Button.class);
        when(activity.getCurrentFocus()).thenReturn(toolbarButton);
        assertFalse(KeyHelper.isFocusInOrUnanchored(activity, recyclerView));
    }

    @Test
    public void focusClampedItemFocusesSurvivingNeighborAfterPendingUpdates() {
        final RecyclerView recyclerView = mock(RecyclerView.class);
        final RecyclerView.Adapter<?> adapter = mock(RecyclerView.Adapter.class);
        final View itemView = mock(View.class);
        final RecyclerView.ViewHolder holder = new TestViewHolder(itemView);

        runPostedImmediately(recyclerView);
        when(recyclerView.getAdapter()).thenReturn((RecyclerView.Adapter) adapter);
        when(adapter.getItemCount()).thenReturn(3);
        when(recyclerView.hasPendingAdapterUpdates()).thenReturn(true, false);
        when(recyclerView.findViewHolderForAdapterPosition(2)).thenReturn(holder);
        when(itemView.isFocusable()).thenReturn(true);

        // Deleting last item at index 3 leaves 3 items -> clamps to index 2.
        KeyHelper.focusClampedItem(recyclerView, 3, 3, null);

        verify(recyclerView).postOnAnimation(any(Runnable.class));
        verify(itemView).requestFocus();
    }

    @Test
    public void focusClampedItemFocusesFallbackWhenEmpty() {
        final RecyclerView recyclerView = mock(RecyclerView.class);
        final View fallback = mock(View.class);

        runPostedImmediately(fallback);
        when(fallback.isShown()).thenReturn(true);
        when(fallback.isFocusable()).thenReturn(true);

        KeyHelper.focusClampedItem(recyclerView, 0, 0, fallback);

        verify(fallback).requestFocus();
        verify(recyclerView, never()).post(any(Runnable.class));
    }

    @Test
    public void focusItemScrollsAndRetriesWhenOffScreen() {
        final RecyclerView recyclerView = mock(RecyclerView.class);
        final RecyclerView.Adapter<?> adapter = mock(RecyclerView.Adapter.class);
        final View itemView = mock(View.class);
        final RecyclerView.ViewHolder holder = new TestViewHolder(itemView);

        runPostedImmediately(recyclerView);
        when(recyclerView.getAdapter()).thenReturn((RecyclerView.Adapter) adapter);
        when(adapter.getItemCount()).thenReturn(10);
        when(recyclerView.getVisibility()).thenReturn(View.VISIBLE);
        when(recyclerView.findViewHolderForAdapterPosition(7)).thenReturn(null, holder);
        when(itemView.isFocusable()).thenReturn(true);

        KeyHelper.focusItem(recyclerView, 7, null);

        verify(recyclerView).scrollToPosition(7);
        verify(itemView).requestFocus();
    }

    private static void runPostedImmediately(final View view) {
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(0)).run();
            return true;
        }).when(view).post(any(Runnable.class));
        doAnswer(invocation -> {
            ((Runnable) invocation.getArgument(0)).run();
            return null;
        }).when(view).postOnAnimation(any(Runnable.class));
    }

    private static final class TestViewHolder extends RecyclerView.ViewHolder {
        TestViewHolder(final View itemView) {
            super(itemView);
        }
    }
}
