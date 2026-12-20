package org.schabi.newpipe.player.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.os.Handler;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.widget.RelativeLayout;

import androidx.appcompat.widget.AppCompatImageButton;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.exoplayer2.ExoPlayer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.InOrder;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.schabi.newpipe.databinding.PlayerBinding;
import org.schabi.newpipe.info_list.StreamSegmentAdapter;
import org.schabi.newpipe.ktx.AnimationType;
import org.schabi.newpipe.ktx.ViewUtils;
import org.schabi.newpipe.player.Player;
import org.schabi.newpipe.player.playqueue.PlayQueueAdapter;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class MainPlayerUiFocusTest {

    private MainPlayerUi mainPlayerUi;
    private Player player;
    private ExoPlayer exoPlayer;
    private PlayerBinding binding;

    private RelativeLayout rootView;
    private RelativeLayout playbackControlRoot;
    private RelativeLayout itemsListPanel;
    private RecyclerView itemsList;
    private AppCompatImageButton itemsListClose;
    private AppCompatImageButton queueButton;
    private AppCompatImageButton segmentsButton;
    private AppCompatImageButton playPauseButton;
    private AppCompatImageButton shuffleButton;
    private AppCompatImageButton repeatButton;
    private AppCompatImageButton addToPlaylistButton;
    private AppCompatTextView itemsListHeaderTitle;
    private AppCompatTextView itemsListHeaderDuration;
    private PlayQueueAdapter playQueueAdapter;
    private StreamSegmentAdapter segmentAdapter;
    private Handler controlsVisibilityHandler;

    private AtomicReference<View.OnClickListener> itemsListCloseClickListener;
    private MockedStatic<Log> mockedLog;

    @Before
    public void setUp() throws Exception {
        mockedLog = mockStatic(Log.class);
        mainPlayerUi = mock(MainPlayerUi.class, CALLS_REAL_METHODS);
        player = mock(Player.class);
        exoPlayer = mock(ExoPlayer.class);
        binding = mock(PlayerBinding.class);

        rootView = mock(RelativeLayout.class);
        playbackControlRoot = mock(RelativeLayout.class);
        itemsListPanel = mock(RelativeLayout.class);
        itemsList = mock(RecyclerView.class);
        itemsListClose = mock(AppCompatImageButton.class);
        queueButton = mock(AppCompatImageButton.class);
        segmentsButton = mock(AppCompatImageButton.class);
        playPauseButton = mock(AppCompatImageButton.class);
        shuffleButton = mock(AppCompatImageButton.class);
        repeatButton = mock(AppCompatImageButton.class);
        addToPlaylistButton = mock(AppCompatImageButton.class);
        itemsListHeaderTitle = mock(AppCompatTextView.class);
        itemsListHeaderDuration = mock(AppCompatTextView.class);
        playQueueAdapter = mock(PlayQueueAdapter.class);
        segmentAdapter = mock(StreamSegmentAdapter.class);
        controlsVisibilityHandler = mock(Handler.class);

        itemsListCloseClickListener = new AtomicReference<>();
        doAnswer(invocation -> {
            itemsListCloseClickListener.set(invocation.getArgument(0));
            return null;
        }).when(itemsListClose).setOnClickListener(any());

        when(binding.getRoot()).thenReturn(rootView);
        setField(binding, PlayerBinding.class, "playbackControlRoot", playbackControlRoot);
        setField(binding, PlayerBinding.class, "itemsListPanel", itemsListPanel);
        setField(binding, PlayerBinding.class, "itemsList", itemsList);
        setField(binding, PlayerBinding.class, "itemsListClose", itemsListClose);
        setField(binding, PlayerBinding.class, "queueButton", queueButton);
        setField(binding, PlayerBinding.class, "segmentsButton", segmentsButton);
        setField(binding, PlayerBinding.class, "playPauseButton", playPauseButton);
        setField(binding, PlayerBinding.class, "shuffleButton", shuffleButton);
        setField(binding, PlayerBinding.class, "repeatButton", repeatButton);
        setField(binding, PlayerBinding.class, "addToPlaylistButton", addToPlaylistButton);
        setField(binding, PlayerBinding.class, "itemsListHeaderTitle", itemsListHeaderTitle);
        setField(binding, PlayerBinding.class, "itemsListHeaderDuration", itemsListHeaderDuration);
        setField(binding, PlayerBinding.class, "playbackControlsShadow", mock(View.class));
        setField(binding, PlayerBinding.class, "playerTopShadow", mock(View.class));
        setField(binding, PlayerBinding.class, "playerBottomShadow", mock(View.class));

        when(player.getContext()).thenReturn(mock(Context.class));
        when(player.getExoPlayer()).thenReturn(exoPlayer);
        when(exoPlayer.getCurrentPosition()).thenReturn(0L);
        when(player.getFragmentListener()).thenReturn(Optional.empty());
        when(player.getCurrentStreamInfo()).thenReturn(Optional.empty());
        when(player.getPlayQueue()).thenReturn(null);

        setField(mainPlayerUi, PlayerUi.class, "context", player.getContext());
        setField(mainPlayerUi, PlayerUi.class, "player", player);
        setField(mainPlayerUi, VideoPlayerUi.class, "binding", binding);
        setField(mainPlayerUi, VideoPlayerUi.class, "controlsVisibilityHandler",
                controlsVisibilityHandler);
        setField(mainPlayerUi, MainPlayerUi.class, "playQueueAdapter", playQueueAdapter);
        setField(mainPlayerUi, MainPlayerUi.class, "segmentAdapter", segmentAdapter);
    }

    @After
    public void tearDown() {
        if (mockedLog != null) {
            mockedLog.close();
        }
    }

    @Test
    public void onQueueClickedAnimatesVisibleBeforeRequestingFocusAndHidingControls() {
        final AtomicInteger panelVisibility = new AtomicInteger(View.GONE);
        final List<String> callOrder = new ArrayList<>();
        when(itemsListPanel.requestFocus()).thenAnswer(invocation -> {
            assertEquals("itemsListPanel must be VISIBLE before requestFocus()",
                    View.VISIBLE, panelVisibility.get());
            callOrder.add("requestFocus");
            return true;
        });
        doAnswer(invocation -> {
            callOrder.add("hideControls");
            return null;
        }).when(mainPlayerUi).hideControls(0, 0);

        try (MockedStatic<ViewUtils> viewUtils = mockStatic(ViewUtils.class);
             MockedConstruction<ItemTouchHelper> ignored =
                     mockConstruction(ItemTouchHelper.class)) {
            viewUtils.when(() -> ViewUtils.animate(eq(itemsListPanel), eq(true),
                    eq(VideoPlayerUi.DEFAULT_CONTROLS_DURATION),
                    eq(AnimationType.SLIDE_AND_ALPHA)))
                    .thenAnswer(invocation -> {
                        panelVisibility.set(View.VISIBLE);
                        callOrder.add("animateVisible");
                        return null;
                    });

            mainPlayerUi.onQueueClicked();

            assertTrue(mainPlayerUi.isAnyListViewOpen());
            assertEquals(Arrays.asList("animateVisible", "requestFocus", "hideControls"),
                    callOrder);
        }
    }

    @Test
    public void onSegmentsClickedAnimatesVisibleBeforeRequestingFocusAndHidingControls() {
        final AtomicInteger panelVisibility = new AtomicInteger(View.GONE);
        final List<String> callOrder = new ArrayList<>();
        when(itemsListPanel.requestFocus()).thenAnswer(invocation -> {
            assertEquals("itemsListPanel must be VISIBLE before requestFocus()",
                    View.VISIBLE, panelVisibility.get());
            callOrder.add("requestFocus");
            return true;
        });
        doAnswer(invocation -> {
            callOrder.add("hideControls");
            return null;
        }).when(mainPlayerUi).hideControls(0, 0);

        try (MockedStatic<ViewUtils> viewUtils = mockStatic(ViewUtils.class)) {
            viewUtils.when(() -> ViewUtils.animate(eq(itemsListPanel), eq(true),
                    eq(VideoPlayerUi.DEFAULT_CONTROLS_DURATION),
                    eq(AnimationType.SLIDE_AND_ALPHA)))
                    .thenAnswer(invocation -> {
                        panelVisibility.set(View.VISIBLE);
                        callOrder.add("animateVisible");
                        return null;
                    });

            mainPlayerUi.onSegmentsClicked();

            assertTrue(mainPlayerUi.isAnyListViewOpen());
            assertEquals(Arrays.asList("animateVisible", "requestFocus", "hideControls"),
                    callOrder);
        }
    }

    @Test
    public void userCloseFromQueueRestoresControlsAndFocusesQueueButton() {
        when(queueButton.getVisibility()).thenReturn(View.VISIBLE);
        doNothing().when(mainPlayerUi).showControlsThenHide();

        try (MockedStatic<ViewUtils> viewUtils = mockStatic(ViewUtils.class);
             MockedConstruction<ItemTouchHelper> ignored =
                     mockConstruction(ItemTouchHelper.class)) {
            mainPlayerUi.onQueueClicked();

            final View.OnClickListener closeListener = itemsListCloseClickListener.get();
            assertNotNull(closeListener);
            closeListener.onClick(itemsListClose);

            assertFalse(mainPlayerUi.isAnyListViewOpen());
            verify(itemsListPanel).clearFocus();
            final InOrder order = inOrder(mainPlayerUi, queueButton);
            order.verify(mainPlayerUi).showControlsThenHide();
            order.verify(queueButton).requestFocus();
            verify(playPauseButton, never()).requestFocus();
        }
    }

    @Test
    public void userCloseFromSegmentsRestoresControlsAndFocusesSegmentsButton() {
        when(segmentsButton.getVisibility()).thenReturn(View.VISIBLE);
        doNothing().when(mainPlayerUi).showControlsThenHide();

        try (MockedStatic<ViewUtils> viewUtils = mockStatic(ViewUtils.class)) {
            mainPlayerUi.onSegmentsClicked();

            final View.OnClickListener closeListener = itemsListCloseClickListener.get();
            assertNotNull(closeListener);
            closeListener.onClick(itemsListClose);

            assertFalse(mainPlayerUi.isAnyListViewOpen());
            verify(itemsListPanel).clearFocus();
            final InOrder order = inOrder(mainPlayerUi, segmentsButton);
            order.verify(mainPlayerUi).showControlsThenHide();
            order.verify(segmentsButton).requestFocus();
            verify(playPauseButton, never()).requestFocus();
        }
    }

    @Test
    public void userCloseFallsBackToPlayPauseWhenTriggerButtonIsGone() {
        when(segmentsButton.getVisibility()).thenReturn(View.GONE);
        doNothing().when(mainPlayerUi).showControlsThenHide();

        try (MockedStatic<ViewUtils> viewUtils = mockStatic(ViewUtils.class)) {
            mainPlayerUi.onSegmentsClicked();

            mainPlayerUi.closeItemsList(true);

            assertFalse(mainPlayerUi.isAnyListViewOpen());
            verify(itemsListPanel).clearFocus();
            verify(mainPlayerUi).showControlsThenHide();
            verify(segmentsButton, never()).requestFocus();
            verify(playPauseButton).requestFocus();
        }
    }

    @Test
    public void lifecycleCloseClearsPanelFocusWithoutShowingControlsOrStealingFocus() {
        when(queueButton.getVisibility()).thenReturn(View.VISIBLE);
        doNothing().when(mainPlayerUi).showControlsThenHide();

        try (MockedStatic<ViewUtils> viewUtils = mockStatic(ViewUtils.class);
             MockedConstruction<ItemTouchHelper> ignored =
                     mockConstruction(ItemTouchHelper.class)) {
            mainPlayerUi.onQueueClicked();

            mainPlayerUi.closeItemsList();

            assertFalse(mainPlayerUi.isAnyListViewOpen());
            verify(itemsListPanel).clearFocus();
            verify(mainPlayerUi, never()).showControlsThenHide();
            verify(queueButton, never()).requestFocus();
            verify(segmentsButton, never()).requestFocus();
            verify(playPauseButton, never()).requestFocus();
            viewUtils.verify(() -> ViewUtils.animate(eq(itemsListPanel), eq(false),
                    eq(VideoPlayerUi.DEFAULT_CONTROLS_DURATION),
                    eq(AnimationType.SLIDE_AND_ALPHA), eq(0L), any(Runnable.class)));
        }
    }

    @Test
    public void onKeyDownRecoversFocusToItemsListPanelWhenListOpenWithoutFocus()
            throws Exception {
        setField(mainPlayerUi, MainPlayerUi.class, "isQueueVisible", true);
        when(itemsListPanel.hasFocus()).thenReturn(false);
        when(rootView.hasFocus()).thenReturn(true);
        when(playbackControlRoot.hasFocus()).thenReturn(false);

        final int[] dpadKeys = {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER
        };
        for (final int keyCode : dpadKeys) {
            assertTrue("Expected keyCode " + keyCode + " to recover focus",
                    mainPlayerUi.onKeyDown(keyCode));
        }

        verify(itemsListPanel, times(dpadKeys.length)).requestFocus();
        verify(mainPlayerUi, never()).showControlsThenHide();
        verify(playPauseButton, never()).requestFocus();
    }

    @Test
    public void onKeyDownPreservesNormalNavigationWhenItemsListPanelHasFocus()
            throws Exception {
        setField(mainPlayerUi, MainPlayerUi.class, "areSegmentsVisible", true);
        when(itemsListPanel.hasFocus()).thenReturn(true);

        assertFalse(mainPlayerUi.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN));
        assertFalse(mainPlayerUi.onKeyDown(KeyEvent.KEYCODE_DPAD_UP));
        assertFalse(mainPlayerUi.onKeyDown(KeyEvent.KEYCODE_DPAD_CENTER));

        verify(itemsListPanel, never()).requestFocus();
        verify(mainPlayerUi, never()).showControlsThenHide();
        verify(mainPlayerUi, never()).hideControls(anyLong(), anyLong());
        verify(playPauseButton, never()).requestFocus();
    }

    private static void setField(final Object target, final Class<?> ownerClass,
                                 final String fieldName, final Object value) throws Exception {
        final Field field = ownerClass.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
