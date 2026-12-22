package com.poupa.vinylmusicplayer.service;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.widget.ArrayAdapter;
import android.widget.ListView;

import androidx.appcompat.app.AlertDialog;

import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.model.Song;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A row represents a playback attempt, including very short skips. */
public final class ListeningStats {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static Store store;
    private static synchronized Store database(Context context) {
        if (store == null) store = new Store(context.getApplicationContext());
        return store;
    }

    private static final class Store extends SQLiteOpenHelper {
        Store(Context context) { super(context, "listening.db", null, 2); }
        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE plays (session TEXT PRIMARY KEY, track INTEGER, title TEXT, " +
                    "artist TEXT, album TEXT, started INTEGER, listened INTEGER, position INTEGER, " +
                    "duration INTEGER, seeks INTEGER, outcome TEXT, credits TEXT, album_credit TEXT)");
            db.execSQL("CREATE INDEX track_history ON plays(track,started)");
            db.execSQL("CREATE INDEX play_dates ON plays(started)");
        }
        @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE plays ADD COLUMN credits TEXT");
                db.execSQL("ALTER TABLE plays ADD COLUMN album_credit TEXT");
                db.execSQL("CREATE INDEX play_dates ON plays(started)");
            }
        }
    }

    private final Store db;
    private Session current, tail;
    private long checkpoint;

    ListeningStats(Context context) { db = database(context); }

    private final class Session {
        final ContentValues values = new ContentValues();
        long resumed = -1;
        long heard;
        int seeks;

        Session(Song song) {
            values.put("session", UUID.randomUUID().toString());
            values.put("track", song.id);
            values.put("title", song.getTitle());
            values.put("artist", TextUtils.join(", ", song.getArtistNames()));
            values.put("album", song.albumName);
            values.put("credits", TextUtils.join("\u001f", song.artistNames));
            values.put("album_credit", TextUtils.join(", ", song.albumArtistNames));
            values.put("duration", song.duration);
            values.put("started", System.currentTimeMillis());
        }

        void resume() {
            if (resumed < 0) resumed = SystemClock.elapsedRealtime();
        }

        void save(String outcome, int position, boolean stop) {
            long now = SystemClock.elapsedRealtime();
            if (resumed >= 0) {
                heard += now - resumed;
                resumed = stop ? -1 : now;
            }
            values.put("listened", heard);
            if (outcome.equals("completed")) values.put("position", values.getAsLong("duration"));
            else if (position >= 0) values.put("position", position);
            values.put("seeks", seeks);
            values.put("outcome", outcome);
            ContentValues snapshot = new ContentValues(values);
            IO.execute(() -> db.getWritableDatabase().replace("plays", null, snapshot));
        }
    }

    void start(Song song, int position) {
        if (song.id == Song.EMPTY_SONG.id) return;
        if (current == null) current = new Session(song);
        current.resume();
        if (tail != null) tail.resume();
        current.save("started", position, false);
        checkpoint = SystemClock.elapsedRealtime();
    }

    void pause(int position) {
        if (current != null) current.save("paused", position, true);
        if (tail != null) tail.save("paused", -1, true);
    }

    void checkpoint(int position) {
        long now = SystemClock.elapsedRealtime();
        if (now - checkpoint < 5000) return;
        checkpoint = now;
        if (current != null) current.save("started", position, false);
    }

    void seek() {
        if (current != null) current.seeks++;
        endTail(false);
    }

    void overlap(int position) {
        tail = current;
        current = null;
        if (tail != null) tail.save("fading", position, false);
    }

    void endTail(boolean completed) {
        if (tail != null) tail.save(completed ? "completed" : "interrupted", -1, true);
        tail = null;
    }

    void finish(String outcome, int position) {
        if (current != null) current.save(outcome, position, true);
        current = null;
        endTail(false);
    }

    public static final class Entry {
        public final long track;
        public final String title, subtitle;
        public long listened;
        public int plays, skips;

        Entry(long track, String title, String subtitle) {
            this.track = track;
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    public static final class Report {
        public long listened;
        public int plays, skips;
        public final List<Entry> ranking = new ArrayList<>();
    }

    public interface Callback { void loaded(Report report); }

    private static String label(String value, String fallback) {
        return TextUtils.isEmpty(value) || "<unknown>".equals(value) ? fallback : value;
    }

    public static android.content.SharedPreferences filters(Context context) {
        return context.getSharedPreferences("statistics_filters", Context.MODE_PRIVATE);
    }

    public static void load(Activity activity, long since, int category, Callback callback) {
        Store source = database(activity);
        String unknownArtist = activity.getString(R.string.stats_no_artist);
        String unknownAlbum = activity.getString(R.string.stats_no_album);
        IO.execute(() -> {
            long minimum = filters(activity).getInt("seconds", 0) * 1000L;
            boolean includeMissing = filters(activity).getBoolean("include_missing", true);
            Map<Long, Song> available = includeMissing ? null :
                    com.poupa.vinylmusicplayer.discog.Discography.getInstance().getAllSongsById();
            Report report = new Report();
            Map<String, Entry> entries = new HashMap<>();
            String sql = "SELECT track,title,artist,album,listened,outcome,credits,album_credit " +
                    "FROM plays WHERE started>=? ORDER BY started DESC";
            try (Cursor c = source.getReadableDatabase().rawQuery(sql, new String[]{Long.toString(since)})) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    if (available != null && !available.containsKey(id)) continue;
                    String artist = label(c.getString(2), unknownArtist);
                    long heard = c.getLong(4);
                    int skipped = "skipped".equals(c.getString(5)) ? 1 : 0;
                    report.listened += heard;
                    report.skips += skipped;
                    if (heard < minimum) continue;
                    report.plays++;
                    if (category == 1) {
                        String credits = c.getString(6);
                        String[] artists = TextUtils.isEmpty(credits) ? artist.split(", ") : credits.split("\u001f");
                        HashSet<String> seen = new HashSet<>();
                        for (String name : artists) {
                            String key = name.trim().toLowerCase(Locale.ROOT);
                            if (seen.add(key)) count(entries, key, id, name.trim(), "", heard, skipped);
                        }
                    } else if (category == 2) {
                        String album = label(c.getString(3), unknownAlbum);
                        String credit = label(c.getString(7), artist);
                        count(entries, (album + "\u001f" + credit).toLowerCase(Locale.ROOT),
                                id, album, credit, heard, skipped);
                    } else {
                        count(entries, Long.toString(id), id, c.getString(1), artist, heard, skipped);
                    }
                }
            }
            report.ranking.addAll(entries.values());
            report.ranking.sort((a, b) -> {
                int result = Integer.compare(b.plays, a.plays);
                if (result == 0) result = Long.compare(b.listened, a.listened);
                return result == 0 ? a.title.compareToIgnoreCase(b.title) : result;
            });
            activity.runOnUiThread(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) callback.loaded(report);
            });
        });
    }

    private static void count(Map<String, Entry> entries, String key, long id, String title,
                              String subtitle, long heard, int skips) {
        Entry entry = entries.computeIfAbsent(key, k -> new Entry(id, title, subtitle));
        entry.plays++;
        entry.listened += heard;
        entry.skips += skips;
    }

    public static void history(Activity activity, Entry entry, long since) {
        Store source = database(activity);
        IO.execute(() -> {
            ArrayList<String> labels = new ArrayList<>();
            String sql = "SELECT started,listened,outcome,position,seeks FROM plays " +
                    "WHERE track=? AND started>=? ORDER BY started DESC";
            DateFormat date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
            try (Cursor c = source.getReadableDatabase().rawQuery(sql,
                    new String[]{Long.toString(entry.track), Long.toString(since)})) {
                while (c.moveToNext()) {
                    labels.add(String.format(Locale.getDefault(), "%s · %s%n%s listened · Seeks %d%nPosition %s",
                            date.format(new Date(c.getLong(0))), c.getString(2),
                            time(c.getLong(1)), c.getInt(4), time(c.getLong(3))));
                }
            }
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                ListView list = new ListView(activity);
                list.setAdapter(new ArrayAdapter<>(activity, R.layout.listening_stat, labels));
                new AlertDialog.Builder(activity).setTitle(entry.title).setView(list)
                        .setPositiveButton(android.R.string.ok, null).show();
            });
        });
    }

    private static String time(long millis) {
        return DateUtils.formatElapsedTime(millis / 1000);
    }
}
