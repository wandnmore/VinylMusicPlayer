package com.poupa.vinylmusicplayer.ui.activities.tageditor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

final class LyricsText {
    private LyricsText() {}

    static String read(InputStream stream) throws IOException {
        byte[] bytes = new byte[256 * 1024 + 1];
        int length = 0;
        while (length < bytes.length) {
            int read = stream.read(bytes, length, bytes.length - length);
            if (read < 0) break;
            length += read;
        }
        if (length == bytes.length) throw new IOException();
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, length)).toString();
        if (text.startsWith("\ufeff")) text = text.substring(1);
        if (text.indexOf(0) >= 0 || text.trim().isEmpty()) throw new IOException();
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }
}
