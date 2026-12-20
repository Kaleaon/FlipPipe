package org.schabi.newpipe.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class QueuePickerHelperTest {

    private static StreamInfoItem stream(final String name, final long durationSeconds) {
        final StreamInfoItem item = new StreamInfoItem(
                0, "https://example.com/" + name, name, StreamType.VIDEO_STREAM);
        item.setDuration(durationSeconds);
        return item;
    }

    @Test
    public void sliceStreamsAllReturnsCopyInOriginalOrder() {
        final List<StreamInfoItem> input = Arrays.asList(
                stream("Live", -1),
                stream("Long", 600),
                stream("Short", 30)
        );
        final List<StreamInfoItem> result =
                QueuePickerHelper.sliceStreams(input, QueuePickerHelper.DurationSlice.ALL);
        assertNotSame(input, result);
        assertEquals(3, result.size());
        assertEquals("Live", result.get(0).getName());
        assertEquals("Long", result.get(1).getName());
        assertEquals("Short", result.get(2).getName());
    }

    @Test
    public void sliceStreamsShortestFiltersNonPositiveAndBreaksTiesCaseInsensitively() {
        final List<StreamInfoItem> input = Arrays.asList(
                stream("Live", -1),
                stream("Unknown", 0),
                stream("zebra", 120),
                stream("Alpha", 120),
                stream("beta", 60),
                stream("Long", 600)
        );
        final List<StreamInfoItem> result =
                QueuePickerHelper.sliceStreams(input, QueuePickerHelper.DurationSlice.SHORTEST);
        assertEquals(4, result.size());
        assertEquals("beta", result.get(0).getName());
        assertEquals("Alpha", result.get(1).getName());
        assertEquals("zebra", result.get(2).getName());
        assertEquals("Long", result.get(3).getName());
    }

    @Test
    public void sliceStreamsLongestFiltersNonPositiveAndBreaksTiesCaseInsensitively() {
        final List<StreamInfoItem> input = Arrays.asList(
                stream("Live", -1),
                stream("Unknown", 0),
                stream("zebra", 300),
                stream("Alpha", 300),
                stream("short", 45),
                stream("Longest", 900)
        );
        final List<StreamInfoItem> result =
                QueuePickerHelper.sliceStreams(input, QueuePickerHelper.DurationSlice.LONGEST);
        assertEquals(4, result.size());
        assertEquals("Longest", result.get(0).getName());
        assertEquals("Alpha", result.get(1).getName());
        assertEquals("zebra", result.get(2).getName());
        assertEquals("short", result.get(3).getName());
    }

    @Test
    public void sliceStreamsRespectsDefaultCapOf25() {
        final List<StreamInfoItem> input = new ArrayList<>();
        for (int i = 1; i <= 40; i++) {
            input.add(stream("Track " + i, i * 10L));
        }
        final List<StreamInfoItem> shortest =
                QueuePickerHelper.sliceStreams(input, QueuePickerHelper.DurationSlice.SHORTEST);
        assertEquals(QueuePickerHelper.DEFAULT_SLICE_LIMIT, shortest.size());
        assertEquals(10L, shortest.get(0).getDuration());
        assertEquals(250L, shortest.get(24).getDuration());

        final List<StreamInfoItem> longest =
                QueuePickerHelper.sliceStreams(input, QueuePickerHelper.DurationSlice.LONGEST);
        assertEquals(QueuePickerHelper.DEFAULT_SLICE_LIMIT, longest.size());
        assertEquals(400L, longest.get(0).getDuration());
        assertEquals(160L, longest.get(24).getDuration());
    }

    @Test
    public void sliceStreamsHandlesNullEmptyNullNamesAndNonPositiveLimit() {
        assertTrue(QueuePickerHelper.sliceStreams(null,
                QueuePickerHelper.DurationSlice.SHORTEST).isEmpty());
        assertTrue(QueuePickerHelper.sliceStreams(Collections.emptyList(),
                QueuePickerHelper.DurationSlice.LONGEST).isEmpty());

        final List<StreamInfoItem> withEmptyNameAndNullItem = Arrays.asList(
                stream("", 100),
                stream("A", 100),
                null
        );
        final List<StreamInfoItem> shortest =
                QueuePickerHelper.sliceStreams(withEmptyNameAndNullItem,
                        QueuePickerHelper.DurationSlice.SHORTEST);
        assertEquals(2, shortest.size());
        assertEquals("", shortest.get(0).getName());
        assertEquals("A", shortest.get(1).getName());

        assertTrue(QueuePickerHelper.sliceStreams(withEmptyNameAndNullItem,
                QueuePickerHelper.DurationSlice.SHORTEST, 0).isEmpty());
    }
}
