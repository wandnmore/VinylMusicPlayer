package com.poupa.vinylmusicplayer.helper;

import org.junit.Test;
import java.io.BufferedReader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class ImportOrderTest {
    @Test public void keepsPositionsAcrossFormats() throws Exception {
        for (boolean csv : new boolean[]{true, false}) {
            PlaylistImport parser = new PlaylistImport();
            parser.add(0, "a.mp3", "A", List.of("X"), "");
            String input = csv ? "title\nLost\nA\nUnknown\nA\n" : "#EXTM3U\nlost.mp3\na.mp3\nunknown.mp3\na.mp3\n";
            parser.read(new BufferedReader(new StringReader(input)), csv);
            assertEquals(List.of(0, 2), parser.missingPositions);
            assertEquals(List.of(0, 0), parser.matches);
        }
    }

    @Test public void fillsGapsOutOfOrderAndReplacesOnlyOneOccurrence() {
        List<Long> slots = Arrays.asList(null, 2L, null, null, 2L, null);
        List<Long> list = new ArrayList<>(List.of(2L, 2L));
        for (int i : new int[]{5, 3, 0, 2}) {
            assertTrue(ImportOrder.assign(list, slots, i, i+1));
            slots.set(i, (long)i+1);
        }
        assertEquals(List.of(1L, 2L, 3L, 4L, 2L, 6L), list);
        assertTrue(ImportOrder.assign(list, slots, 4, 8));
        assertEquals(List.of(1L, 2L, 3L, 4L, 8L, 6L), list);
    }

    @Test public void preservesManualChangesAndRefusesAmbiguousReplacement() {
        List<Long> list = new ArrayList<>(List.of(7L, 1L, 3L, 8L));
        assertTrue(ImportOrder.assign(list, Arrays.asList(1L, null, 3L), 1, 2));
        assertEquals(List.of(7L, 1L, 2L, 3L, 8L), list);
        list.add(2L);
        assertFalse(ImportOrder.assign(list, List.of(1L, 2L, 3L), 1, 9));
        assertFalse(list.contains(9L));
    }
}
