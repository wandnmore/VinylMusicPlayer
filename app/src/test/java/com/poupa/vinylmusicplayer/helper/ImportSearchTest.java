package com.poupa.vinylmusicplayer.helper;

import org.junit.Test;
import static org.junit.Assert.*;

public class ImportSearchTest {
    @Test public void metadataBeatsPath() {
        assertEquals("Artist - Song", ImportSearch.query("Artist - Song\n/a/b.mp3"));
    }

    @Test public void filenameOnly() {
        assertEquals("My Song", ImportSearch.query("C:\\Music\\03 - My_Song.FLAC"));
        assertEquals("Track #2", ImportSearch.query("/Music/Track #2.mp3"));
        assertEquals("Song", ImportSearch.query("https://example.org/Song.mp3?x=5"));
    }

    @Test public void accentAndPunctuationInsensitiveRanking() {
        String[] words = ImportSearch.normalize("Björk — Jóga (Live)").split(" ");
        int full = ImportSearch.score("bjork joga live", words);
        int partial = ImportSearch.score("bjork joga studio", words);
        assertTrue(full > partial && partial > 0);
        assertEquals(0, ImportSearch.score("unrelated", words));
    }
}
