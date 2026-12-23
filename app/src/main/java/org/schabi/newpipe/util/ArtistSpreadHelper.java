package org.schabi.newpipe.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.Function;

/**
 * Utility for spreading tracks so consecutive tracks by the same artist are avoided whenever
 * possible, while preserving each artist's relative track order.
 */
public final class ArtistSpreadHelper {

    private ArtistSpreadHelper() {
    }

    /**
     * Reorders {@code items} so tracks sharing the same non-null artist key are separated as
     * evenly as their counts allow. At each step, the eligible artist with the most remaining
     * tracks is chosen, breaking ties by the smallest original index of each artist's next
     * unplaced track. Tracks whose extracted key is {@code null} are each treated as their own
     * distinct artist and never block adjacent tracks.
     *
     * @param items                 the items to spread (not mutated)
     * @param initialPreviousArtist optional artist key already preceding {@code items}
     * @param keyExtractor          extracts a nullable artist key once per item
     * @param <T>                   item type
     * @return a new list containing all items in spread order
     */
    @NonNull
    public static <T> List<T> spread(
            @NonNull final List<T> items,
            @Nullable final String initialPreviousArtist,
            @NonNull final Function<T, String> keyExtractor) {
        final int size = items.size();
        final List<T> result = new ArrayList<>(size);
        if (size == 0) {
            return result;
        }

        final Map<String, ArtistBucket<T>> bucketsByKey = new HashMap<>();
        // PriorityQueue(Comparator) requires API 24; the
        // (initialCapacity, Comparator) constructor exists since API 1.
        final PriorityQueue<ArtistBucket<T>> heap = new PriorityQueue<>(11,
                (a, b) -> {
                    final int countCompare = Integer.compare(b.items.size(), a.items.size());
                    if (countCompare != 0) {
                        return countCompare;
                    }
                    return Integer.compare(a.headIndex(), b.headIndex());
                });

        for (int i = 0; i < size; i++) {
            final T item = items.get(i);
            final String key = keyExtractor.apply(item);
            if (key == null) {
                final ArtistBucket<T> singleton = new ArtistBucket<>(null);
                singleton.items.addLast(new IndexedItem<>(item, i));
                heap.add(singleton);
            } else {
                ArtistBucket<T> bucket = bucketsByKey.get(key);
                if (bucket == null) {
                    bucket = new ArtistBucket<>(key);
                    bucketsByKey.put(key, bucket);
                }
                bucket.items.addLast(new IndexedItem<>(item, i));
            }
        }
        heap.addAll(bucketsByKey.values());

        String previousArtist = initialPreviousArtist;
        while (!heap.isEmpty()) {
            final ArtistBucket<T> top = heap.poll();
            if (top.artistKey != null && top.artistKey.equals(previousArtist)) {
                final ArtistBucket<T> second = heap.poll();
                if (second == null) {
                    // Only the blocked artist remains; drain its tracks in original order.
                    for (final IndexedItem<T> remaining : top.items) {
                        result.add(remaining.item);
                    }
                    break;
                }
                heap.add(top);
                final IndexedItem<T> chosen = second.items.pollFirst();
                result.add(chosen.item);
                previousArtist = second.artistKey;
                if (!second.items.isEmpty()) {
                    heap.add(second);
                }
            } else {
                final IndexedItem<T> chosen = top.items.pollFirst();
                result.add(chosen.item);
                previousArtist = top.artistKey;
                if (!top.items.isEmpty()) {
                    heap.add(top);
                }
            }
        }

        return result;
    }

    /**
     * Reorders {@code items} so tracks sharing the same non-null key
     * play together, groups in order of first appearance and each
     * group's tracks in their original order - the inverse of
     * {@link #spread}. Tracks whose key is {@code null} are each
     * their own group at their original position among the groups.
     *
     * @param items        the items to group (not mutated)
     * @param keyExtractor extracts a nullable key once per item
     * @param <T>          item type
     * @return a new list containing all items in grouped order
     */
    @NonNull
    public static <T> List<T> group(
            @NonNull final List<T> items,
            @NonNull final Function<T, String> keyExtractor) {
        final Map<String, List<T>> groups = new LinkedHashMap<>();
        int singletons = 0;
        for (final T item : items) {
            String key = keyExtractor.apply(item);
            if (key == null) {
                key = "\0singleton" + singletons++;
            }
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(item);
        }
        final List<T> result = new ArrayList<>(items.size());
        for (final List<T> group : groups.values()) {
            result.addAll(group);
        }
        return result;
    }

    private static final class IndexedItem<T> {
        final T item;
        final int originalIndex;

        IndexedItem(final T item, final int originalIndex) {
            this.item = item;
            this.originalIndex = originalIndex;
        }
    }

    private static final class ArtistBucket<T> {
        @Nullable
        final String artistKey;
        final ArrayDeque<IndexedItem<T>> items = new ArrayDeque<>();

        ArtistBucket(@Nullable final String artistKey) {
            this.artistKey = artistKey;
        }

        int headIndex() {
            return items.peekFirst().originalIndex;
        }
    }
}
