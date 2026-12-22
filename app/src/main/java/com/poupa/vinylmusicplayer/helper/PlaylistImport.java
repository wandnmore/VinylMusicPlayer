package com.poupa.vinylmusicplayer.helper;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PlaylistImport {
    private final Map<String, Integer> index = new HashMap<>();
    public final List<Integer> matches = new ArrayList<>();
    public final List<Integer> missingPositions = new ArrayList<>();
    public final List<String> missing = new ArrayList<>();

    private static String key(String value) {
        return value == null ? "" : value.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
    }

    private void put(String key, int id) {
        index.merge(key, id, (a, b) -> a.equals(b) ? a : -1);
    }

    private static String stem(String file) {
        int dot = file.lastIndexOf('.');
        return dot > 0 ? file.substring(0, dot) : file;
    }

    public void add(int id, String path, String title, List<String> artists, String album) {
        String full = key(path);
        String file = full.substring(full.lastIndexOf('/') + 1);
        put("path:" + full, id);
        put("file:" + file, id);
        put("stem:" + stem(file), id);
        put("title:" + key(title), id);
        for (String artist : artists) {
            String pair = key(artist) + " - " + key(title);
            put("pair:" + pair, id);
            put("album:" + key(album) + "\n" + pair, id);
        }
    }

    private void match(String path, String title, String artist, String album, String info) {
        String full = key(path);
        String file = full.substring(full.lastIndexOf('/') + 1);
        int id = -1;
        if (!file.isEmpty()) {
            id = index.getOrDefault("path:" + full, -1);
            if (id < 0) id = index.getOrDefault("file:" + file, -1);
            if (id < 0) id = index.getOrDefault("stem:" + stem(file), -1);
        }
        if (id < 0 && !info.isEmpty()) id = index.getOrDefault("pair:" + key(info), -1);
        if (id < 0 && !title.isEmpty()) {
            if (artist.isEmpty()) {
                id = index.getOrDefault("title:" + key(title), -1);
            } else {
                String pair = key(artist) + " - " + key(title);
                id = index.getOrDefault("album:" + key(album) + "\n" + pair, -1);
                if (id < 0) id = index.getOrDefault("pair:" + pair, -1);
            }
        }
        if (id >= 0) matches.add(id);
        else {
            String label = info.trim();
            if (!title.isEmpty()) {
                label = artist.isEmpty() ? title : artist + " — " + title;
                if (!album.isEmpty()) label += " (" + album + ")";
            }
            if (!path.isEmpty() && !path.equals(label)) {
                label = label.isEmpty() ? path : label + "\n" + path;
            }
            missingPositions.add(matches.size() + missing.size());
            missing.add(label.isEmpty() ? "#" + (matches.size() + missing.size() + 1) : label);
        }
    }

    public void read(BufferedReader reader, boolean csv) throws IOException {
        String line, info = "";
        int path = -1, title = -1, artist = -1, album = -1;
        char delimiter = 0;
        while ((line = reader.readLine()) != null) {
            if (line.startsWith("\uFEFF")) line = line.substring(1);
            if (line.trim().isEmpty()) continue;
            if (!csv) {
                line = line.trim();
                if (line.startsWith("#EXTINF:") && line.contains(",")) {
                    info = line.substring(line.indexOf(',') + 1);
                } else if (!line.startsWith("#")) {
                    match(line, "", "", "", info);
                    info = "";
                }
                continue;
            }
            boolean first = delimiter == 0;
            if (first) delimiter = line.contains("\t") ? '\t' : line.contains(";") && !line.contains(",") ? ';' : ',';
            List<String> row = fields(reader, line, delimiter);
            if (first) {
                for (int i = 0; i < row.size(); i++) {
                    switch (key(row.get(i)).replaceAll("[^a-z]", "")) {
                        case "path": case "filepath": case "file": case "filename": case "location": path = i; break;
                        case "trackname": case "tracktitle": case "songname": case "title": case "name": title = i; break;
                        case "artist": case "artists": case "artistname": case "artistnames": case "trackartist": artist = i; break;
                        case "album": case "albumname": album = i; break;
                    }
                }
                if (path >= 0 || title >= 0) continue;
                if (row.size() == 1) path = 0;
                title = 0;
                artist = 1;
            }
            match(at(row, path), at(row, title), at(row, artist), at(row, album), "");
        }
    }

    private static String at(List<String> row, int i) {
        return i >= 0 && i < row.size() ? row.get(i) : "";
    }

    private static List<String> fields(BufferedReader reader, String line, char delimiter) throws IOException {
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        while (true) {
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (c == '"' && quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    field.append(c);
                    i++;
                } else if (c == '"' && (quoted || field.length() == 0)) {
                    quoted = !quoted;
                } else if (c == delimiter && !quoted) {
                    row.add(field.toString().trim());
                    field.setLength(0);
                } else field.append(c);
            }
            if (!quoted) break;
            field.append('\n');
            line = reader.readLine();
            if (line == null) throw new IOException("Unclosed CSV quote");
        }
        row.add(field.toString().trim());
        return row;
    }
}
