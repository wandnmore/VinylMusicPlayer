package com.poupa.vinylmusicplayer.helper;

import com.poupa.vinylmusicplayer.model.Song;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ShuffleHelperTest {
    private Song song(int id, String artist, int album) {
        return new Song(id, "Song", id, 0, 1000, "", 0, 0, album, "", List.of(artist));
    }

    @Test public void separatesArtistsAndKeepsCurrentAndAllOccurrences() {
        Song a = song(1, "A", 1), b = song(2, "B", 2), c = song(3, "C", 3);
        for (int seed = 0; seed < 100; seed++) {
            List<Song> list = Arrays.asList(a, b, a, c, a, b, a);
            ShuffleHelper.shuffle(list, 2, new Random(seed));
            assertSame(a, list.get(0));
            assertEquals(2, Collections.frequency(list, b));
            assertEquals(1, Collections.frequency(list, c));
            for (int i = 1; i < list.size(); i++) assertNotSame(list.get(i-1), list.get(i));
        }
    }

    @Test public void mixesAlbumsAndVariesOrder() {
        Set<Long> starts = new HashSet<>();
        for (int seed = 0; seed < 50; seed++) {
            List<Song> tracks = new ArrayList<>();
            for (int i = 0; i < 12; i++) tracks.add(song(i, "Solo", i % 3));
            ShuffleHelper.shuffle(tracks, -1, new Random(seed));
            starts.add(tracks.get(0).id);
            for (int i = 1; i < tracks.size(); i++)
                assertNotEquals(tracks.get(i-1).albumId, tracks.get(i).albumId);
        }
        assertTrue(starts.size() > 1);
    }
}
