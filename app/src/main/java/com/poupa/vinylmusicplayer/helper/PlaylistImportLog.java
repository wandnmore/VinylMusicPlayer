package com.poupa.vinylmusicplayer.helper;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import com.poupa.vinylmusicplayer.helper.menu.ActionSheet;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;


import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.discog.Discography;
import com.poupa.vinylmusicplayer.model.Song;
import com.poupa.vinylmusicplayer.provider.StaticPlaylist;
import com.poupa.vinylmusicplayer.util.PlaylistsUtil;

import org.json.JSONArray;
import org.json.JSONException;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PlaylistImportLog {
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();

    private PlaylistImportLog() {}

    private static SharedPreferences history(Context context) {
        return context.getSharedPreferences("playlist_import_log", Context.MODE_PRIVATE);
    }

    // Keep indexes 0-4 compatible with old logs. Store the missing row
    // positions at 5 and the complete ordered source (including gaps) at 6.
    public static boolean record(Context context, String file, PlaylistImport parser, String name, List<Song> library) {
        String key = System.currentTimeMillis() + "_" + UUID.randomUUID();
        JSONArray slots = new JSONArray();
        int match = 0, missing = 0;
        while (match < parser.matches.size() || missing < parser.missing.size()) {
            if (missing < parser.missing.size() && parser.missingPositions.get(missing) == slots.length()) {
                slots.put(org.json.JSONObject.NULL);
                missing++;
            } else slots.put(library.get(parser.matches.get(match++)).id);
        }
        JSONArray group = new JSONArray().put(file).put(new JSONArray(parser.missing)).put(name)
                .put(parser.matches.isEmpty()).put(new JSONArray()).put(new JSONArray(parser.missingPositions)).put(slots);
        return history(context).edit().putString(key, group.toString()).commit();
    }

    private static final class Row {
        final String label;
        final String key;
        final int index;
        boolean added;
        String assigned = "";
        int position;
        int previous = -1;
        long previousId;
        boolean legacy;

        Row(String label, String key, int index, boolean added) {
            this.label = label;
            this.key = key;
            this.index = index;
            this.position = index;
            this.added = added;
        }

    }

    public static void show(Activity activity) {
        Context context = activity.getApplicationContext();
        worker.execute(() -> {
            Map<String, ?> records = history(context).getAll();
            List<String> keys = new ArrayList<>(records.keySet());
            Collections.sort(keys, Collections.reverseOrder());
            List<Row> rows = new ArrayList<>();
            DateFormat format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
            for (String key : keys) {
                try {
                    Date when = new Date(Long.parseLong(key.split("_", 2)[0]));
                    JSONArray group = new JSONArray((String) records.get(key));
                    JSONArray songs = group.getJSONArray(1);
                    JSONArray added = group.optJSONArray(4);
                    rows.add(new Row(context.getString(R.string.import_log_group, group.getString(0),
                            format.format(when), songs.length()), null, -1, false));
                    for (int i = 0; i < songs.length(); i++) {
                        Row row = new Row(songs.getString(i), key, i, added != null && added.optBoolean(i));
                        row.legacy = group.optJSONArray(5) == null;
                        if (!row.legacy) row.position = group.getJSONArray(5).getInt(i);
                        if (row.added && group.optJSONArray(7) != null) row.assigned = group.getJSONArray(7).optString(i, "");
                        rows.add(row);
                    }
                } catch (JSONException | NumberFormatException e) {
                    rows.add(new Row(context.getString(R.string.import_log_read_error), null, -1, false));
                }
            }
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                LibrarySheet dialog = new LibrarySheet(activity, activity.getString(R.string.import_log_title));
                if (rows.isEmpty()) dialog.subtitle.setText(R.string.import_log_empty);
                else {
                    dialog.subtitle.setText(R.string.clear_import_log);
                    dialog.subtitle.setTextColor(0xffff8585);
                    dialog.subtitle.setMinHeight(dialog.dp(48));
                    dialog.subtitle.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    dialog.subtitle.setOnClickListener(v -> {
                        ActionSheet confirm = new ActionSheet(activity, activity.getString(R.string.clear_import_log), null);
                        TextView note = confirm.text(activity.getString(R.string.clear_log_note), 15, 0xffcccccc);
                        int pad = confirm.dp(20);
                        note.setPadding(pad,pad,pad,pad);
                        confirm.body.addView(note);
                        confirm.row(activity.getString(R.string.clear_import_log), R.drawable.ic_delete_white_24dp, () -> {
                            history(context).edit().clear().apply();
                            dialog.dismiss();
                        }).setTextColor(0xffff8585);
                        confirm.row(activity.getString(android.R.string.cancel), 0, () -> {});
                        confirm.show();
                    });
                    LibrarySheet.Rows<Row> adapter = new LibrarySheet.Rows<Row>(activity, rows) {
                        @Override public boolean areAllItemsEnabled() { return false; }
                        @Override public boolean isEnabled(int position) { return rows.get(position).key != null; }
                        String title(Row row) {
                            if (row.key == null) return row.label.split("\n", 2)[0];
                            return (row.legacy ? "" : (row.position + 1) + ".  ") + row.label;
                        }
                        String detail(Row row) {
                            if (row.key == null) return row.label.substring(row.label.indexOf('\n') + 1);
                            return (row.assigned.isEmpty() ? "" : row.assigned + "  \u00b7  ")
                                    + activity.getString(row.added ? R.string.log_replace : R.string.log_assign);
                        }
                        int color(Row row) { return row.added ? 0xff1ed760 : 0xffffffff; }
                    };
                    dialog.list.setAdapter(adapter);
                    dialog.list.setOnItemClickListener((parent, view, position, id) ->
                            open(activity, rows.get(position), adapter));
                }
                dialog.show();
            });
        });
    }

    private static void open(Activity activity, Row row, ArrayAdapter<Row> log) {
        worker.execute(() -> {
            try {
                JSONArray group = new JSONArray(history(activity).getString(row.key, "[]"));
                String name = group.optString(2, "");
                List<String> names = new ArrayList<>();
                for (StaticPlaylist playlist : StaticPlaylist.getAllPlaylists()) names.add(playlist.getName());
                boolean create = group.optBoolean(3) && !names.contains(name);
                StaticPlaylist destination = row.legacy && row.added ? StaticPlaylist.getPlaylist(name) : null;
                List<? extends Song> existing = destination == null ? Collections.emptyList() : destination.asSongs();
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (!existing.isEmpty()) {
                        LibrarySheet old = new LibrarySheet(activity, activity.getString(R.string.log_previous));
                        old.subtitle.setText(R.string.log_legacy);
                        old.list.setAdapter(new LibrarySheet.Rows<Song>(activity, new ArrayList<>(existing)) {
                            String title(Song song) { return song.title; }
                            String detail(Song song) { return song.data; }
                        });
                        old.list.setOnItemClickListener((parent, view, index, id) -> {
                            old.dismiss();
                            row.previous = index;
                            row.previousId = existing.get(index).id;
                            search(activity, row, log, name, false);
                        });
                        old.show();
                        return;
                    }
                    if (create || (!group.optBoolean(3) && names.contains(name))) {
                        search(activity, row, log, name, create);
                        return;
                    }
                    // Old logs and renamed playlists have no reliable destination.
                    String base = group.optString(0).replaceFirst("\\.[^.]*$", "").trim();
                    if (base.isEmpty()) base = "Playlist";
                    String fresh = base;
                    for (int n = 2; names.contains(fresh); n++) fresh = base + " (" + n + ")";
                    String newName = fresh;
                    names.add(activity.getString(R.string.import_create, fresh));
                    ActionSheet choose = new ActionSheet(activity, activity.getString(R.string.import_choose), null);
                    for (int position = 0; position < names.size(); position++) {
                        int i = position;
                        choose.row(names.get(i), R.drawable.ic_queue_music_white_24dp, () -> {
                            boolean make = i == names.size() - 1;
                            search(activity, row, log, make ? newName : names.get(i), make);
                        });
                    }
                    choose.show();
                });
            } catch (JSONException e) {
                activity.runOnUiThread(() -> Toast.makeText(activity, R.string.import_log_read_error, Toast.LENGTH_SHORT).show());
            }
        });
    }

    private static final class Result {
        final Song song;
        final String indexed;
        int score;

        Result(Song song) {
            this.song = song;
            String text = song.title + "\n" + TextUtils.join(", ", song.getArtistNames()) + " · " + song.albumName;
            indexed = ImportSearch.normalize(text + " " + (song.data == null ? "" : new java.io.File(song.data).getName()));
        }

    }

    private static void search(Activity activity, Row row, ArrayAdapter<Row> log, String name, boolean create) {
        LibrarySheet dialog = new LibrarySheet(activity, activity.getString(R.string.import_add_to, name));
        EditText query = new EditText(activity);
        query.setSingleLine();
        query.setHint(R.string.import_search);
        query.setTextColor(0xffffffff);
        query.setHintTextColor(0xffaaaaaa);
        query.setText(ImportSearch.query(row.label));
        query.setSelectAllOnFocus(true);
        int pad = dialog.dp(18);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(pad, 0, pad, pad);
        dialog.body.addView(query, 2, params);
        TextView status = dialog.subtitle;
        status.setText(R.string.import_searching);
        ListView list = dialog.list;
        ArrayAdapter<Result> results = new LibrarySheet.Rows<Result>(activity, new ArrayList<>()) {
            String title(Result item) { return item.song.title; }
            String detail(Result item) { return TextUtils.join(", ", item.song.artistNames) + " \u00b7 " + item.song.albumName
                    + "\n" + item.song.data; }
        };
        list.setAdapter(results);
        dialog.show();
        List<Result> library = new ArrayList<>();
        worker.execute(() -> {
            for (Song song : Discography.getInstance().getAllSongs(null)) library.add(new Result(song));
        });
        Runnable update = () -> {
            String input = query.getText().toString();
            String[] words = ImportSearch.normalize(input).split(" ");
            worker.execute(() -> {
                List<Result> ranked = new ArrayList<>();
                for (Result item : library) {
                    item.score = ImportSearch.score(item.indexed, words);
                    if (item.score > 0) ranked.add(item);
                }
                Collections.sort(ranked, (a, b) -> Integer.compare(b.score, a.score));
                activity.runOnUiThread(() -> {
                    if (!dialog.isShowing() || !input.contentEquals(query.getText())) return;
                    results.clear();
                    results.addAll(ranked);
                    list.setSelection(0);
                    status.setText(ranked.isEmpty() ? R.string.import_search_empty : row.legacy && row.previous < 0 ? R.string.log_legacy_new : R.string.import_tap);
                });
            });
        };
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                results.clear();
                status.setText(R.string.import_searching);
                query.removeCallbacks(update);
                query.postDelayed(update, 180);
            }
        });
        update.run();
        list.setOnItemClickListener((parent, view, position, id) -> {
            Song song = results.getItem(position).song;
            list.setEnabled(false);
            query.setEnabled(false);
            dialog.setCancelable(false);

            worker.execute(() -> {
                int message = add(activity.getApplicationContext(), row, song, name, create);
                activity.runOnUiThread(() -> {
                    if (!dialog.isShowing()) return;
                    dialog.dismiss();
                    if (message != R.string.import_add_failed) {
                        row.added = true;
                        row.assigned = song.title;
                        log.notifyDataSetChanged();
                    }
                    Toast.makeText(activity, activity.getString(message, name), Toast.LENGTH_SHORT).show();
                });
            });
        });
    }

    private static int add(Context context, Row row, Song song, String name, boolean create) {
        try {
            JSONArray group = new JSONArray(history(context).getString(row.key, "[]"));
            JSONArray added = group.optJSONArray(4);
            if (added == null) added = new JSONArray();
            if (group.length() == 0) return R.string.import_add_failed;
            StaticPlaylist playlist = StaticPlaylist.getPlaylist(name);
            if (create != (playlist == null)) return R.string.import_add_failed;
            if (create) playlist = new StaticPlaylist(name);
            JSONArray source = group.optJSONArray(6);
            List<Long> slots = null;
            boolean same = !create && name.equals(group.optString(2));
            if (source != null) {
                slots = new ArrayList<>();
                for (int i = 0; i < source.length(); i++) {
                    if (!same) source.put(i, org.json.JSONObject.NULL);
                    slots.add(source.isNull(i) ? null : source.getLong(i));
                }
                if (!same) added = new JSONArray();
                source.put(row.position, song.id);
            }
            JSONArray labels = same ? group.optJSONArray(7) : null;
            if (labels == null) labels = new JSONArray();
            labels.put(row.index, song.title);
            added.put(row.index, true);
            group.put(2, name).put(3, false).put(4, added).put(7, labels);
            if (!playlist.assignImport(slots, row.position, song.id, row.previous, row.previousId))
                return R.string.import_add_failed;
            PlaylistsUtil.notifyChange(context);
            history(context).edit().putString(row.key, group.toString()).apply();
            return R.string.import_added;
        } catch (JSONException | RuntimeException e) {
            return R.string.import_add_failed;
        }
    }
}

