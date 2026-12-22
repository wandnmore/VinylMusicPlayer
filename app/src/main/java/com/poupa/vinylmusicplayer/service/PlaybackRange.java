package com.poupa.vinylmusicplayer.service;

import android.content.Context;

public final class PlaybackRange {
    private static final String STORE = "song_playback_ranges";
    static final PlaybackRange FULL = new PlaybackRange(0, 0);
    public final int start;
    public final int end; // zero means the original end

    public PlaybackRange(int start, int end) {
        this.start = start;
        this.end = end;
    }

    public boolean valid(long duration) {
        return start >= 0 && start < duration && (end == 0 || (end > start && end <= duration));
    }

    public int until(int duration) {
        return end == 0 ? duration : Math.min(end, duration);
    }

    int length(int duration) {
        return until(duration) - start;
    }

    int clamp(int position, int duration) {
        return Math.max(start, Math.min(position, until(duration)));
    }

    public static PlaybackRange read(Context context, String uri, long duration) {
        long packed = context.getSharedPreferences(STORE, 0).getLong(uri, 0);
        PlaybackRange range = new PlaybackRange((int) (packed >>> 32), (int) packed);
        return range.valid(duration) ? range : FULL;
    }

    public void save(Context context, String uri) {
        var edit = context.getSharedPreferences(STORE, 0).edit();
        if (start == 0 && end == 0) edit.remove(uri);
        else edit.putLong(uri, ((long) start << 32) | end);
        edit.apply();
    }
}
