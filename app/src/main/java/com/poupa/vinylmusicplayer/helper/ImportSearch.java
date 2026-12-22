package com.poupa.vinylmusicplayer.helper;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class ImportSearch {
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern BREAKS = Pattern.compile("[^\\p{L}\\p{N}]+");

    static String query(String label) {
        String first = label.split("\\n", 2)[0].trim();
        if (first.matches("(?i).*\\.(mp3|flac|m4a|ogg|opus|wav|aac|wma|aiff|alac|mp4)($|[?#].*)")) {
            first = first.replaceFirst("(?i)(\\.(?:mp3|flac|m4a|ogg|opus|wav|aac|wma|aiff|alac|mp4))[?#].*$", "$1").replace('\\', '/');
            first = first.substring(first.lastIndexOf('/') + 1, first.lastIndexOf('.'));
            first = first.replaceFirst("^\\d{1,3}[-. _]+", "").replace('_', ' ');
        }
        return first;
    }

    static String normalize(String text) {
        String plain = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return BREAKS.matcher(MARKS.matcher(plain).replaceAll("")).replaceAll(" ").trim();
    }

    static int score(String indexed, String[] words) {
        int score = 0;
        for (String word : words) {
            if (indexed.contains(word)) score += word.length() + 1;
        }
        return score;
    }
}

