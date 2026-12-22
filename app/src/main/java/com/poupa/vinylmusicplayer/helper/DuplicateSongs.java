package com.poupa.vinylmusicplayer.helper;

import android.app.Activity;
import android.content.ContentUris;
import android.database.ContentObserver;
import android.os.Build;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.dialogs.helper.DeleteSongsHelper;
import com.poupa.vinylmusicplayer.discog.Discography;
import com.poupa.vinylmusicplayer.model.Song;
import com.poupa.vinylmusicplayer.util.MusicUtil;
import java.util.*;

public final class DuplicateSongs implements DefaultLifecycleObserver {
    private final FragmentActivity activity;
    private final ActivityResultLauncher<IntentSenderRequest> delete;
    private final List<Entry> rows = new ArrayList<>();
    private final Map<Long, Song> selected = new LinkedHashMap<>();
    private final List<Song> pending = new ArrayList<>();
    private LibrarySheet sheet;
    private TextView button;
    private int generation;

    public DuplicateSongs(FragmentActivity activity) {
        this.activity = activity;
        activity.getLifecycle().addObserver(this);
        delete = activity.registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), result -> {
            if (result.getResultCode() == Activity.RESULT_OK) {
                List<Song> removed = new ArrayList<>(pending);
                MusicPlayerRemote.removeFromQueue(removed);
                for (Song song : removed) selected.remove(song.id);
                new Thread(() -> Discography.getInstance().removeSongByPath(
                        removed.stream().map(song -> song.data).toArray(String[]::new)), "Removed duplicates").start();
                if (sheet != null) reload();
            }
            pending.clear();
            updateButton();
        });
    }

    @Override public void onDestroy(LifecycleOwner owner) {
        if (sheet != null) sheet.dismiss();
    }

    private static String key(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static final class Entry {
        final Song song;
        final boolean heading;

        Entry(Song song, boolean heading) {
            this.song = song;
            this.heading = heading;
        }
    }

    public void show() {
        if (sheet != null) return;
        sheet = new LibrarySheet(activity, activity.getString(R.string.duplicate_songs));
        sheet.subtitle.setText(R.string.import_searching);
        button = new TextView(activity);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(sheet.dp(54));
        button.setTextSize(16);
        button.setOnClickListener(v -> confirm());
        sheet.body.addView(button);
        sheet.list.setAdapter(new LibrarySheet.Rows<Entry>(activity, rows) {
            @Override public boolean areAllItemsEnabled() { return false; }
            @Override public boolean isEnabled(int position) { return !rows.get(position).heading; }
            String title(Entry entry) {
                Song song = entry.song;
                return entry.heading ? song.title : song.albumName + " \u00b7 " + MusicUtil.getReadableDurationString(song.duration);
            }
            String detail(Entry entry) {
                return entry.heading ? android.text.TextUtils.join(", ", entry.song.artistNames) : entry.song.data;
            }
            int color(Entry entry) { return entry.heading ? 0xff1ed760 : 0xffffffff; }
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                LinearLayout box = (LinearLayout) super.getView(position, recycled, parent);
                Entry entry = getItem(position);
                TextView title = (TextView) box.getChildAt(0);
                boolean checked = !entry.heading && selected.containsKey(entry.song.id);
                title.setCompoundDrawablePadding(sheet.dp(10));
                title.setCompoundDrawablesRelativeWithIntrinsicBounds(entry.heading ? 0 :
                        checked ? R.drawable.duplicate_checked : R.drawable.duplicate_unchecked, 0, 0, 0);
                box.setSelected(checked);
                if (checked) box.setBackgroundColor(0x261ed760);
                return box;
            }
        });
        sheet.list.setOnItemClickListener((parent, view, position, id) -> {
            if (!pending.isEmpty()) return;
            Song song = rows.get(position).song;
            if (selected.remove(song.id) == null) selected.put(song.id, song);
            updateButton();
            sheet.list.invalidateViews();
        });
        sheet.setOnDismissListener(dialog -> {
            if (Build.VERSION.SDK_INT < 30) activity.getContentResolver().unregisterContentObserver(observer);
            generation++;
            selected.clear();
            rows.clear();
            sheet = null;
            button = null;
        });
        if (Build.VERSION.SDK_INT < 30) {
            activity.getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer);
        }
        sheet.show();
        updateButton();
        reload();
    }

    private final ContentObserver observer = new ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) {
            if (sheet != null) reload();
        }
    };

    private void updateButton() {
        if (button == null) return;
        button.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        button.setEnabled(pending.isEmpty());
        button.setTextColor(0xffff8585);
        button.setText(activity.getString(R.string.delete_copies, selected.size()));
    }

    private void confirm() {
        List<Song> copies = new ArrayList<>(selected.values());
        if (copies.isEmpty()) return;
        StringBuilder paths = new StringBuilder();
        boolean wholeGroup = false;
        int count = 0, marked = 0;
        for (Entry entry : rows) {
            if (entry.heading) {
                if (count > 0 && marked == count) wholeGroup = true;
                count = marked = 0;
            } else {
                count++;
                if (selected.containsKey(entry.song.id)) marked++;
            }
        }
        if (wholeGroup || (count > 0 && count == marked)) paths.append(activity.getString(R.string.all_copies_warning)).append("\n\n");
        for (Song song : copies) paths.append(song.data).append("\n\n");
        new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.delete_copies, copies.size()))
                .setMessage(paths.toString().trim())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.delete_action, (dialog, which) -> requestDelete(copies))
                .show();
    }

    private void requestDelete(List<Song> copies) {
        if (Build.VERSION.SDK_INT < 30) {
            DeleteSongsHelper.delete(copies, activity.getSupportFragmentManager(), "DELETE_DUPLICATE");
            return;
        }
        List<android.net.Uri> uris = new ArrayList<>();
        for (Song song : copies) uris.add(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, song.id));
        try {
            var request = MediaStore.createDeleteRequest(activity.getContentResolver(), uris);
            pending.addAll(copies);
            updateButton();
            delete.launch(new IntentSenderRequest.Builder(request).build());
        } catch (IllegalArgumentException | SecurityException e) {
            pending.clear();
            updateButton();
            android.widget.Toast.makeText(activity, R.string.duplicate_failed, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void reload() {
        int request = ++generation;
        new Thread(() -> {
            Set<Long> available = new HashSet<>();
            try (var cursor = activity.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Audio.Media._ID}, null, null, null)) {
                if (cursor != null) while (cursor.moveToNext()) available.add(cursor.getLong(0));
            } catch (SecurityException ignored) {
                // A library permission change will be reflected when the library reloads.
            }
            Map<String, List<Song>> groups = new TreeMap<>();
            Set<String> paths = new HashSet<>();
            for (Song song : Discography.getInstance().getAllSongs(null)) {
                if (!available.contains(song.id) || song.data == null || song.data.isEmpty() || !paths.add(song.data)) continue;
                String artist = song.artistNames.isEmpty() ? "" : key(song.artistNames.get(0));
                String title = key(song.title);
                if (title.isEmpty()) continue;
                groups.computeIfAbsent(title + "\n" + artist, ignored -> new ArrayList<>()).add(song);
            }
            List<Entry> fresh = new ArrayList<>();
            Set<Long> duplicates = new HashSet<>();
            for (List<Song> group : groups.values()) {
                if (group.size() < 2) continue;
                group.sort(Comparator.comparing(song -> song.data));
                fresh.add(new Entry(group.get(0), true));
                for (Song song : group) {
                    duplicates.add(song.id);
                    fresh.add(new Entry(song, false));
                }
            }
            activity.runOnUiThread(() -> {
                if (sheet == null || generation != request) return;
                int first = sheet.list.getFirstVisiblePosition();
                View top = sheet.list.getChildAt(0);
                int offset = top == null ? 0 : top.getTop();
                if (first < rows.size()) {
                    Song anchor = rows.get(first).song;
                    for (int i = 0; i < fresh.size(); i++) {
                        if (fresh.get(i).song.id == anchor.id && fresh.get(i).heading == rows.get(first).heading) {
                            first = i;
                            break;
                        }
                    }
                }
                selected.keySet().retainAll(duplicates);
                rows.clear();
                rows.addAll(fresh);
                sheet.subtitle.setText(rows.isEmpty() ? R.string.duplicate_empty : R.string.duplicate_select_hint);
                ((android.widget.ArrayAdapter<?>) sheet.list.getAdapter()).notifyDataSetChanged();
                if (!rows.isEmpty()) sheet.list.setSelectionFromTop(Math.min(first, rows.size()-1), offset);
                updateButton();
            });
        }, "Duplicate songs").start();
    }
}
