package com.poupa.vinylmusicplayer.ui.activities.tageditor;

import org.junit.Test;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class LyricsTextTest {
    @Test public void preservesTimingAndUnicode() throws IOException {
        String text = "\ufeff[00:02.30]Caf\u00e9\r\nv1: <00:05.001>line";
        assertEquals("[00:02.30]Caf\u00e9\nv1: <00:05.001>line",
                LyricsText.read(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))));
    }

    @Test public void rejectsInvalidInput() {
        for (byte[] bytes : new byte[][]{{}, {32, 10}, {0, 1}, {(byte) 0xff}, new byte[262145]}) {
            try {
                LyricsText.read(new ByteArrayInputStream(bytes));
                fail("Expected an invalid lyrics file");
            } catch (IOException expected) {
                // Refuse to replace lyrics with invalid text.
            }
        }
    }
}
