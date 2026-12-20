package org.schabi.newpipe.util;

import androidx.annotation.Nullable;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class ArtistSpreadHelperTest {

    private static final class Track {
        final String id;
        @Nullable
        final String artist;

        Track(final String id, @Nullable final String artist) {
            this.id = id;
            this.artist = artist;
        }

        @Override
        public String toString() {
            return id + "(" + artist + ")";
        }
    }

    // Reference cubic implementation matching the original PlayQueue / LocalPlaylistViewModel
    // algorithm for exact output-equivalence testing.
    private static <T> List<T> spreadCubicBaseline(
            final List<T> items,
            @Nullable final String initialPreviousArtist,
            final Function<T, String> keyExtractor) {
        final List<T> remaining = new ArrayList<>(items);
        final List<T> spread = new ArrayList<>(items.size());
        String previousArtist = initialPreviousArtist;
        while (!remaining.isEmpty()) {
            int chosenIndex = -1;
            int chosenCount = -1;
            for (int i = 0; i < remaining.size(); i++) {
                final T candidate = remaining.get(i);
                final String artist = keyExtractor.apply(candidate);
                if (artist != null && artist.equals(previousArtist)) {
                    continue;
                }
                int count = 0;
                for (final T other : remaining) {
                    if (artist == null ? other == candidate
                            : artist.equals(keyExtractor.apply(other))) {
                        count++;
                    }
                }
                if (count > chosenCount) {
                    chosenIndex = i;
                    chosenCount = count;
                }
            }
            if (chosenIndex < 0) {
                spread.addAll(remaining);
                break;
            }
            final T chosen = remaining.remove(chosenIndex);
            spread.add(chosen);
            previousArtist = keyExtractor.apply(chosen);
        }
        return spread;
    }

    @Test
    public void emptyAndSingleItemInputs() {
        assertEquals(
                Collections.emptyList(),
                ArtistSpreadHelper.spread(Collections.emptyList(), null, t -> null));

        final Track single = new Track("T0", "A");
        assertEquals(
                List.of(single),
                ArtistSpreadHelper.spread(List.of(single), "A", t -> t.artist));
    }

    @Test
    public void tieBreakingAfterPartialConsumptionUsesCurrentHeadIndex() {
        // Indices: 0:A1, 1:B1, 2:C1, 3:B2, 4:A2, 5:A3
        // Step 1: A(3, head 0) -> A1; remaining A(2, head 4), B(2, head 1), C(1, head 2)
        // Step 2: B(2, head 1) beats A(2, head 4) -> B1; remaining A(2, head 4), C(1, head 2),
        //         B(1, head 3)
        // Step 3: A(2, head 4) -> A2; remaining C(1, head 2), B(1, head 3), A(1, head 5)
        // Step 4: all size 1; C(head 2) must beat B(head 3) and A(head 5), even though
        //         A and B were first seen earlier than C.
        final List<Track> tracks = List.of(
                new Track("A1", "A"),
                new Track("B1", "B"),
                new Track("C1", "C"),
                new Track("B2", "B"),
                new Track("A2", "A"),
                new Track("A3", "A"));

        final List<Track> expected = spreadCubicBaseline(tracks, null, t -> t.artist);
        final List<Track> actual = ArtistSpreadHelper.spread(tracks, null, t -> t.artist);

        assertEquals(expected, actual);
        assertEquals(
                List.of("A1", "B1", "A2", "C1", "B2", "A3"),
                actual.stream().map(t -> t.id).toList());
    }

    @Test
    public void consecutiveNullArtistTracksNeverBlockEachOther() {
        final List<Track> tracks = List.of(
                new Track("U1", null),
                new Track("U2", null),
                new Track("A1", "A"),
                new Track("U3", null));

        final List<Track> expected = spreadCubicBaseline(tracks, null, t -> t.artist);
        final List<Track> actual = ArtistSpreadHelper.spread(tracks, null, t -> t.artist);

        assertEquals(expected, actual);
        assertEquals(
                List.of("U1", "U2", "A1", "U3"),
                actual.stream().map(t -> t.id).toList());
    }

    @Test
    public void dominantArtistTailDrainsInOriginalOrder() {
        final List<Track> tracks = List.of(
                new Track("A1", "A"),
                new Track("A2", "A"),
                new Track("A3", "A"),
                new Track("A4", "A"),
                new Track("B1", "B"));

        final List<Track> expected = spreadCubicBaseline(tracks, "A", t -> t.artist);
        final List<Track> actual = ArtistSpreadHelper.spread(tracks, "A", t -> t.artist);

        assertEquals(expected, actual);
        assertEquals(
                List.of("B1", "A1", "A2", "A3", "A4"),
                actual.stream().map(t -> t.id).toList());
    }

    @Test
    public void matchesCubicBaselineAcrossRandomizedInputs() {
        final Random random = new Random(42L);
        final String[] artistPool = {null, "A", "B", "C", "D", "E", "F"};

        for (int trial = 0; trial < 40; trial++) {
            final int count = random.nextInt(45);
            final List<Track> tracks = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                final String artist = artistPool[random.nextInt(artistPool.length)];
                tracks.add(new Track("T" + i, artist));
            }
            final String initialPrev = artistPool[random.nextInt(artistPool.length)];

            final List<Track> expected =
                    spreadCubicBaseline(tracks, initialPrev, t -> t.artist);
            final List<Track> actual =
                    ArtistSpreadHelper.spread(tracks, initialPrev, t -> t.artist);

            assertEquals("Mismatch on trial " + trial, expected, actual);
        }
    }

    @Test
    public void fiveHundredTracksTenArtistsFastAndExactKeyEvaluations() {
        final int totalTracks = 500;
        final int artistCount = 10;
        final List<Track> tracks = new ArrayList<>(totalTracks);
        for (int i = 0; i < totalTracks; i++) {
            tracks.add(new Track("T" + i, "Artist " + (i % artistCount)));
        }

        // Warm up JIT briefly before timing.
        ArtistSpreadHelper.spread(tracks, null, t -> t.artist);

        final AtomicInteger keyCalls = new AtomicInteger(0);
        final long startNanos = System.nanoTime();
        final List<Track> result = ArtistSpreadHelper.spread(tracks, null, t -> {
            keyCalls.incrementAndGet();
            return t.artist;
        });
        final long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertEquals(totalTracks, result.size());
        assertEquals(totalTracks, keyCalls.get());
        assertTrue("Expected < 50 ms for 500 tracks, took " + elapsedMs + " ms",
                elapsedMs < 50L);

        for (int i = 1; i < result.size(); i++) {
            assertNotEquals(
                    "Adjacent tracks at " + i + " share artist",
                    result.get(i - 1).artist,
                    result.get(i).artist);
        }
    }
}
