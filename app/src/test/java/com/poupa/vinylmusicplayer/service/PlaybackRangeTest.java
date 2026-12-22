package com.poupa.vinylmusicplayer.service;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlaybackRangeTest {
    @Test public void optionalBounds() {
        assertEquals(65000, PlaybackRange.FULL.length(65000));
        assertEquals(25000, new PlaybackRange(40000, 0).length(65000));
        assertEquals(49000, new PlaybackRange(0, 49000).length(65000));
    }

    @Test public void seeksStayInsideSelection() {
        PlaybackRange range = new PlaybackRange(40000, 49000);
        assertTrue(range.valid(65000));
        assertEquals(9000, range.length(65000));
        assertEquals(40000, range.clamp(0, 65000));
        assertEquals(45000, range.clamp(45000, 65000));
        assertEquals(49000, range.clamp(60000, 65000));
    }

    @Test public void invalidIntervals() {
        assertFalse(new PlaybackRange(10, 10).valid(30));
        assertFalse(new PlaybackRange(20, 10).valid(30));
        assertFalse(new PlaybackRange(0, 31).valid(30));
        assertFalse(new PlaybackRange(30, 0).valid(30));
        assertFalse(new PlaybackRange(-1, 0).valid(30));
    }
}
