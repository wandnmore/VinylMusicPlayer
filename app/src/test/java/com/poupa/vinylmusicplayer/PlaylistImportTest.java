package com.poupa.vinylmusicplayer;

import com.poupa.vinylmusicplayer.helper.PlaylistImport;
import org.junit.Test;
import java.io.*;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.assertEquals;

public class PlaylistImportTest {
    private PlaylistImport parse(String text, boolean csv) throws IOException {
        PlaylistImport p = new PlaylistImport();
        p.add(0, "/music/a.mp3", "Hello, World", Collections.singletonList("Me"), "Album");
        p.add(1, "/one/b.mp3", "Other", Collections.singletonList("You"), "Live");
        p.add(2, "/two/b.mp3", "Other", Collections.singletonList("You"), "Studio");
        p.read(new BufferedReader(new StringReader(text)), csv);
        return p;
    }

    @Test public void convertedAndAmbiguousFiles() throws IOException {
        PlaylistImport p = parse("\uFEFF#EXTM3U\nC:\\Music\\A.flac\nb.mp3\n/two/b.mp3\n"
                + "#EXTINF:30,Me - Hello, World\nmissing.mp3", false);
        assertEquals(Arrays.asList(0, 2, 0), p.matches);
        assertEquals(1, p.missing.size());
    }

    @Test public void csvColumns() throws IOException {
        PlaylistImport p = parse("\uFEFFArtist Name(s),Track Name,Album Name\n"
                + "You,Other,Live\nMe,\"Hello, World\",Album\nYou,Other,\n", true);
        assertEquals(Arrays.asList(1, 0), p.matches);
        assertEquals(1, p.missing.size());
    }

    @Test public void onlySkippedTracksAreListed() throws IOException {
        assertEquals(Arrays.asList("b.mp3", "Singer - Song\nmissing.mp3", "b.mp3"),
                parse("a.mp3\nb.mp3\n#EXTINF:30,Singer - Song\nmissing.mp3\nb.mp3", false).missing);
        assertEquals(Arrays.asList("You — Other", "Singer — Song (Record)"),
                parse("Title,Artist,Album\nOther,You,\nSong,Singer,Record", true).missing);
        assertEquals(Collections.emptyList(), parse("a.mp3", false).missing);
    }

    @Test(expected = IOException.class) public void malformedCsv() throws IOException {
        parse("Title,Artist\n\"Unclosed,Me", true);
    }
}
