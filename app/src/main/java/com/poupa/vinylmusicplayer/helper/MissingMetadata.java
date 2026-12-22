package com.poupa.vinylmusicplayer.helper;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.discog.Discography;
import com.poupa.vinylmusicplayer.glide.audiocover.AbsCoverFetcher;
import com.poupa.vinylmusicplayer.helper.menu.ActionSheet;
import com.poupa.vinylmusicplayer.helper.menu.PlaybackOptions;
import com.poupa.vinylmusicplayer.model.Song;
import com.poupa.vinylmusicplayer.ui.activities.tageditor.SongTagEditorActivity;
import com.poupa.vinylmusicplayer.util.AlbumArtwork;
import com.poupa.vinylmusicplayer.util.AutoCloseAudioFile;
import com.poupa.vinylmusicplayer.util.MusicUtil;
import com.poupa.vinylmusicplayer.util.SAFUtil;

import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MissingMetadata implements DefaultLifecycleObserver {
    private static final int[] LABELS = {R.string.metadata_all, R.string.artist, R.string.album,
            R.string.metadata_art, R.string.lyrics};
    private static final int ARTIST = 1, ALBUM = 2, ART = 4, LYRICS = 8, UNREADABLE = 16;

    private static final class Row {
        final Song song;
        final int missing;
        Row(Song song, int missing) {
            this.song = song;
            this.missing = missing;
        }
    }

    private final FragmentActivity activity;
    private final LibrarySheet sheet;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<Row> results = new ArrayList<>();
    private final List<Row> visible = new ArrayList<>();
    private final LibrarySheet.Rows<Row> adapter;
    private final LinearLayout filters;
    private int filter, checked, total;
    private Song edited;
    private final Map<Long, Boolean> customArtwork = new java.util.concurrent.ConcurrentHashMap<>();
    private final androidx.lifecycle.Observer<Long> artObserver = albumId -> {
        customArtwork.put(albumId, AlbumArtwork.file(albumId).isFile());
        refresh();
    };

    public static void show(FragmentActivity activity) {
        new MissingMetadata(activity).open();
    }

    private MissingMetadata(FragmentActivity host) {
        activity = host;
        sheet = new LibrarySheet(host, host.getString(R.string.missing_metadata));
        HorizontalScrollView scroll = new HorizontalScrollView(host);
        filters = new LinearLayout(host);
        scroll.addView(filters);
        scroll.setHorizontalScrollBarEnabled(false);
        sheet.body.addView(scroll, 3);
        for (int i = 0; i < LABELS.length; i++) {
            TextView button = new TextView(host);
            button.setText(LABELS[i]);
            button.setGravity(Gravity.CENTER);
            button.setMinHeight(sheet.dp(48));
            button.setPadding(sheet.dp(14), 0, sheet.dp(14), 0);
            final int index = i;
            button.setOnClickListener(v -> {
                filter = index;
                refresh();
                sheet.list.setSelection(0);
            });
            filters.addView(button);
        }
        adapter = new LibrarySheet.Rows<Row>(host, visible) {
            String title(Row item) {
                return item.song.getTitle();
            }
            String detail(Row item) {
                String source = item.song.artistNames.isEmpty() || (item.missing & ARTIST) != 0
                        ? new File(item.song.data).getName() : TextUtils.join(", ", item.song.artistNames);
                if (item.missing == UNREADABLE) return source + "\n" + host.getString(R.string.metadata_unreadable);
                List<String> fields = new ArrayList<>();
                for (int i = 1; i < LABELS.length; i++) {
                    if ((item.missing & (1 << (i - 1))) != 0) fields.add(host.getString(LABELS[i]));
                }
                return source + "\n" + host.getString(R.string.metadata_fields, TextUtils.join("  \u00b7  ", fields));
            }
        };
        sheet.list.setAdapter(adapter);
        sheet.list.setOnItemClickListener((parent, view, position, id) -> actions(visible.get(position).song));
    }

    private void open() {
        sheet.setOnDismissListener(dialog -> {
            worker.shutdownNow();
            activity.getLifecycle().removeObserver(this);
            AlbumArtwork.updates().removeObserver(artObserver);
        });
        sheet.show();
        activity.getLifecycle().addObserver(this);
        AlbumArtwork.updates().observe(activity, artObserver);
        sheet.subtitle.setText(R.string.import_searching);
        worker.execute(() -> {
            List<Song> songs = Discography.getInstance().getAllSongs(null);
            songs.sort(Comparator.comparing(Song::getTitle, String.CASE_INSENSITIVE_ORDER));
            Map<File, File[]> sidecars = new HashMap<>();
            Map<File, Boolean> covers = new HashMap<>();
            List<Row> batch = new ArrayList<>();
            long last = 0;
            int count = 0;
            for (Song song : songs) {
                if (worker.isShutdown()) return;
                int flags = inspect(activity.getApplicationContext(), song, sidecars, covers);
                if (flags != 0) batch.add(new Row(song, flags));
                count++;
                long now = android.os.SystemClock.elapsedRealtime();
                if (now - last > 350 && count < songs.size()) {
                    publish(batch, count, songs.size());
                    batch = new ArrayList<>();
                    last = now;
                }
            }
            publish(batch, count, songs.size());
        });
    }

    private void publish(List<Row> batch, int count, int size) {
        activity.runOnUiThread(() -> {
            if (!sheet.isShowing()) return;
            results.addAll(batch);
            checked = count;
            total = size;
            refresh();
        });
    }

    private void refresh() {
        for (int i = 0; i < filters.getChildCount(); i++) {
            TextView button = (TextView) filters.getChildAt(i);
            button.setSelected(i == filter);
            button.setTextColor(i == filter ? 0xff1ed760 : 0xffdddddd);
        }
        visible.clear();
        for (Row row : results) {
            int flags = row.missing;
            if ((flags & ART) != 0 && Boolean.TRUE.equals(customArtwork.get(row.song.albumId))) flags &= ~ART;
            if (flags != 0 && (filter == 0 || (flags & (1 << (filter - 1))) != 0)) {
                visible.add(flags == row.missing ? row : new Row(row.song, flags));
            }
        }
        adapter.notifyDataSetChanged();
        if (checked < total) sheet.subtitle.setText(activity.getString(R.string.metadata_progress, checked, total));
        else if (visible.isEmpty()) sheet.subtitle.setText(R.string.metadata_empty);
        else sheet.subtitle.setText(activity.getString(R.string.metadata_results, visible.size(), total));
    }

    private void actions(Song song) {
        ActionSheet menu = new ActionSheet(activity, song.getTitle(), song);
        menu.row(activity.getString(R.string.edit_metadata_lyrics), R.drawable.ic_file_music_white_24dp, () -> {
            edited = song;
            SongTagEditorActivity.edit(activity, Collections.singletonList(song));
        });
        menu.row(activity.getString(R.string.change_album_art), R.drawable.ic_album_white_24dp,
                () -> PlaybackOptions.artwork(activity, song));
        menu.show();
    }

    @Override public void onResume(LifecycleOwner owner) {
        if (edited == null || worker.isShutdown()) return;
        Song song = edited;
        edited = null;
        worker.execute(() -> {
            int flags = inspect(activity.getApplicationContext(), song, new HashMap<>(), new HashMap<>());
            activity.runOnUiThread(() -> {
                if (!sheet.isShowing()) return;
                Song updated = Discography.getInstance().getSong(song.id);
                for (int i = 0; i < results.size(); i++) {
                    if (results.get(i).song.id != song.id) continue;
                    if (flags == 0) results.remove(i);
                    else results.set(i, new Row(updated == Song.EMPTY_SONG ? song : updated, flags));
                    break;
                }
                refresh();
            });
        });
    }

    @Override public void onDestroy(LifecycleOwner owner) { sheet.dismiss(); }

    private int inspect(Context context, Song song, Map<File, File[]> sidecars, Map<File, Boolean> covers) {
        try (AutoCloseAudioFile audio = SAFUtil.loadReadOnlyAudioFile(context, song)) {
            if (audio == null) return UNREADABLE;
            Tag tag = audio.get().getTagOrCreateDefault();
            int flags = 0;
            String artist = tag.getFirst(FieldKey.ARTIST).trim();
            String album = tag.getFirst(FieldKey.ALBUM).trim();
            if (MusicUtil.isArtistNameUnknown(artist) || "unknown artist".equalsIgnoreCase(artist)) flags |= ARTIST;
            if (MusicUtil.isAlbumNameUnknown(album) || "unknown album".equalsIgnoreCase(album)) flags |= ALBUM;
            File dir = new File(song.data).getParentFile();
            if (tag.getFirstArtwork() == null
                    && !covers.computeIfAbsent(dir, AbsCoverFetcher::hasFolderArtwork)) {
                customArtwork.computeIfAbsent(song.albumId, id -> AlbumArtwork.file(id).isFile());
                flags |= ART;
            }
            if (tag.getFirst(FieldKey.LYRICS).trim().isEmpty()) {
                File[] files = sidecars.computeIfAbsent(dir, folder -> {
                    File[] matches = folder == null ? null : folder.listFiles((parent, name) -> {
                        String lower = name.toLowerCase(Locale.ROOT);
                        return lower.endsWith(".lrc") || lower.endsWith(".txt");
                    });
                    return matches == null ? new File[0] : matches;
                });
                if (files.length == 0 || TextUtils.isEmpty(MusicUtil.withExternalLyrics(song, null, files))) flags |= LYRICS;
            }
            return flags;
        } catch (Exception | NoSuchMethodError | VerifyError e) {
            return UNREADABLE;
        }
    }
}
