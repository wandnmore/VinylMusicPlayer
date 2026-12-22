package com.poupa.vinylmusicplayer.helper;

import androidx.annotation.NonNull;
import com.poupa.vinylmusicplayer.model.Song;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import java.util.function.Function;

public final class ShuffleHelper {
    private ShuffleHelper() {}

    public static <T extends Song> void makeShuffleList(@NonNull List<T> songs, int current) {
        shuffle(songs, current, new Random());
    }

    private static String artist(Song song) {
        if (!song.artistNames.isEmpty()) {
            String name = song.artistNames.get(0).trim().toLowerCase(Locale.ROOT);
            if (!name.isEmpty()) return "artist:" + name;
        }
        return "album:" + song.albumId;
    }

    static <T extends Song> void shuffle(List<T> songs, int current, Random random) {
        if (songs.size() < 2) return;
        T first = current >= 0 ? songs.get(current) : null;
        List<T> remaining = new ArrayList<>(songs);
        if (first != null) remaining.remove(current);
        List<T> ordered = spread(remaining, first, ShuffleHelper::artist, true, random);
        if (first != null) ordered.add(0, first);
        Collections.copy(songs, ordered);
    }

    private static final class Group<T> {
        final int index;
        List<T> tracks = new ArrayList<>();
        int used;
        double due;

        Group(int index) { this.index = index; }
        int left() { return tracks.size() - used; }

        // Give every occurrence a random point within its share of the mix.
        void schedule(Random random) {
            due = (used + random.nextDouble()) / tracks.size();
        }
    }

    private static <T extends Song, K> List<T> spread(List<T> songs, T first,
            Function<T, K> key, boolean byArtist, Random random) {
        if (songs.size() < 2) return songs;
        Map<K, Group<T>> groups = new HashMap<>();
        for (T song : songs) {
            groups.computeIfAbsent(key.apply(song), k -> new Group<>(groups.size())).tracks.add(song);
        }
        Group<T> previous = first == null ? null : groups.get(key.apply(first));
        Comparator<Group<T>> byTime = Comparator.<Group<T>>comparingDouble(g -> g.due)
                .thenComparingInt(g -> g.index);
        TreeSet<Group<T>> timeline = new TreeSet<>(byTime);
        TreeSet<Group<T>> largest = new TreeSet<>(Comparator.<Group<T>>comparingInt(Group::left)
                .reversed().thenComparing(byTime));
        for (Group<T> group : groups.values()) {
            if (byArtist) {
                group.tracks = spread(group.tracks, group == previous ? first : null,
                        song -> song.albumId, false, random);
            } else {
                Collections.shuffle(group.tracks, random);
            }
            group.schedule(random);
            timeline.add(group);
            largest.add(group);
        }

        List<T> output = new ArrayList<>(songs.size());
        while (!timeline.isEmpty()) {
            // A majority needs every other slot to avoid a run at the end.
            Group<T> next = largest.first();
            if (next.left() <= (songs.size() - output.size()) / 2) next = timeline.first();
            if (next == previous && timeline.size() > 1) {
                next = timeline.first() == previous ? timeline.higher(previous) : timeline.first();
            }
            timeline.remove(next);
            largest.remove(next);
            output.add(next.tracks.get(next.used++));
            if (next.left() > 0) {
                next.schedule(random);
                timeline.add(next);
                largest.add(next);
            }
            previous = next;
        }
        return output;
    }
}
