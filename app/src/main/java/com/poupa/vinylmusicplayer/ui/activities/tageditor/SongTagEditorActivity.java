package com.poupa.vinylmusicplayer.ui.activities.tageditor;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.io.InputStream;
import java.io.IOException;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.viewbinding.ViewBinding;

import com.kabouzeid.appthemehelper.util.ToolbarContentTintHelper;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.databinding.ActivitySongTagEditorBinding;
import com.poupa.vinylmusicplayer.discog.Discography;
import com.poupa.vinylmusicplayer.model.Song;
import com.poupa.vinylmusicplayer.util.AutoCloseAudioFile;
import com.poupa.vinylmusicplayer.util.OopsHandler;

import org.jaudiotagger.tag.FieldKey;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public class SongTagEditorActivity extends AbsTagEditorActivity implements TextWatcher {

    private static final String IDS = "selected_song_ids";
    private static final long ALL = Long.MIN_VALUE;

    public static class Drafts extends ViewModel {
        final Map<Long, String> lyrics = new HashMap<>();
        long target = ALL;
        boolean initialized;
    }

    private Drafts drafts;
    private boolean bulk;
    private final ActivityResultLauncher<String[]> picker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::importLyrics);

    public static void edit(Activity activity, Collection<? extends Song> selection) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (Song song : selection) if (song.id != Song.EMPTY_SONG.id) ids.add(song.id);
        if (ids.isEmpty()) return;
        Intent intent = new Intent(activity, SongTagEditorActivity.class);
        intent.putExtra(EXTRA_ID, ids.iterator().next());
        if (ids.size() > 1) {
            long[] selected = new long[ids.size()];
            int i = 0;
            for (long id : ids) selected[i++] = id;
            intent.putExtra(IDS, selected);
        }
        activity.startActivity(intent);
    }

    private void importLyrics(Uri uri) {
        if (uri == null) return;
        long target = drafts.target;
        new Thread(() -> {
            try (InputStream stream = getContentResolver().openInputStream(uri)) {
                if (stream == null) throw new IOException();
                String text = LyricsText.read(stream);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (bulk) drafts.lyrics.put(target, text);
                    if (target == drafts.target) lyrics.setText(text);
                    dataChanged();
                });
            } catch (IOException | SecurityException e) {
                runOnUiThread(() -> Toast.makeText(this, R.string.invalid_lyric_file, Toast.LENGTH_LONG).show());
            }
        }, "Read lyrics").start();
    }

    EditText songTitle;
    EditText albumTitle;
    private final Map<FieldKey, String> original = new EnumMap<>(FieldKey.class);
    EditText artist;
    EditText albumArtist;
    EditText genre;
    EditText year;
    EditText trackNumber;
    EditText discNumber;
    EditText lyrics;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (isFinishing()) return;
        setNoImageMode();

        //noinspection ConstantConditions
        getSupportActionBar().setTitle(bulk ? getString(R.string.bulk_tag_title, songs.size())
                : getString(R.string.edit_metadata_lyrics));
    }

    @Override
    protected void setUpViews() {
        super.setUpViews();

        drafts = new ViewModelProvider(this).get(Drafts.class);
        findViewById(R.id.import_lyrics).setOnClickListener(v -> picker.launch(new String[]{"*/*"}));
        if (bulk) {
            setupBulkLyrics();
        } else if (!fillViewsWithFileTags()) {
            android.widget.Toast.makeText(this, R.string.tag_read_failed, android.widget.Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        original.putAll(fields());
        if (bulk && !drafts.lyrics.isEmpty()) dataChanged();
        albumArtist.addTextChangedListener(this);
        songTitle.addTextChangedListener(this);
        albumTitle.addTextChangedListener(this);
        artist.addTextChangedListener(this);
        genre.addTextChangedListener(this);
        year.addTextChangedListener(this);
        trackNumber.addTextChangedListener(this);
        discNumber.addTextChangedListener(this);
        lyrics.addTextChangedListener(this);

        // Dont wrap text if line too long, make it scrollable
        // https://stackoverflow.com/questions/5146207/disable-word-wrap-in-an-android-multi-line-textview
        artist.setHorizontallyScrolling(true);
    }

    private void setupBulkLyrics() {
        findViewById(R.id.bulk_help).setVisibility(View.VISIBLE);
        findViewById(R.id.lyrics_help).setVisibility(View.VISIBLE);
        Spinner target = findViewById(R.id.lyrics_target);
        target.setVisibility(View.VISIBLE);
        // Keep drafts and their target together, independent of view restoration order.
        target.setSaveEnabled(false);
        lyrics.setSaveEnabled(false);
        List<String> choices = new ArrayList<>();
        int selected = 0;
        for (Song song : songs) {
            if (drafts.target == song.id) selected = choices.size();
            choices.add((choices.size() + 1) + ". " + song.title + "  \u00b7  " + song.albumName);
        }
        choices.add(getString(R.string.bulk_lyrics_all));
        if (drafts.target == ALL && drafts.initialized) selected = songs.size();
        drafts.initialized = true;
        drafts.target = selected == songs.size() ? ALL : songs.get(selected).id;
        lyrics.setText(drafts.lyrics.get(drafts.target));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        target.setAdapter(adapter);
        target.setSelection(selected);
        target.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onNothingSelected(AdapterView<?> parent) {}
            @Override public void onItemSelected(AdapterView<?> parent, View view, int index, long id) {
                long next = index == songs.size() ? ALL : songs.get(index).id;
                if (next == drafts.target) return;
                drafts.target = next;
                lyrics.setText(drafts.lyrics.get(next));
            }
        });
    }

    Map<Long, String> lyricsSnapshot() {
        Map<Long, String> result = new HashMap<>(drafts.lyrics);
        result.remove(ALL);
        return result;
    }

    private boolean fillViewsWithFileTags() {
        try (AutoCloseAudioFile audio = getAudioFile()) {
            if (audio != null) {
                songTitle.setText(getSongTitle(audio.get()));
                albumTitle.setText(getAlbumTitle(audio.get()));
                albumArtist.setText(getAlbumArtistName(audio.get()));
                artist.setText(getArtistName(audio.get()));
                genre.setText(getGenreName(audio.get()));
                year.setText(getSongYear(audio.get()));
                trackNumber.setText(getTrackNumber(audio.get()));
                discNumber.setText(getDiscNumber(audio.get()));
                lyrics.setText(getLyrics(audio.get()));
                return true;
            }
        } catch (Exception e) {
            OopsHandler.collectStackTrace(e);
        }
        return false;
    }

    @Override
    protected void loadCurrentImage() {

    }

    @Override
    protected void getImageFromLastFM() {

    }

    @Override
    protected void searchImageOnWeb() {

    }

    @Override
    protected void deleteImage() {

    }

    @Override
    protected void save() {
        Map<FieldKey, String> changed = fields();
        if (!bulk) {
            changed.entrySet().removeIf(entry -> entry.getValue().equals(original.get(entry.getKey())));
            if (!changed.isEmpty()) writeValuesToFiles(changed, null);
            return;
        }
        changed.remove(FieldKey.LYRICS);
        changed.entrySet().removeIf(entry -> entry.getValue().trim().isEmpty());
        if (drafts.lyrics.containsKey(ALL)) changed.put(FieldKey.LYRICS, drafts.lyrics.get(ALL));
        int count = changed.isEmpty() ? drafts.lyrics.size() : songs.size();
        if (count == 0) {
            Toast.makeText(this, R.string.bulk_no_changes, Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder preview = new StringBuilder();
        for (Map.Entry<FieldKey, String> field : changed.entrySet()) {
            if (field.getKey() == FieldKey.LYRICS) preview.append(getString(R.string.bulk_lyrics_warning));
            else preview.append(field.getKey().name().replace('_', ' ')).append("  ").append(field.getValue());
            preview.append('\n');
        }
        for (Song song : songs) {
            if (drafts.lyrics.containsKey(song.id)) preview.append(getString(R.string.lyrics))
                    .append("  ").append(song.title).append('\n');
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(getString(R.string.bulk_save, count))
                .setMessage(preview.toString().trim())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> writeValuesToFiles(changed, null))
                .show();
    }

    void onTagsWritten(Map<FieldKey, String> saved) {
        if (bulk) {
            finish();
            return;
        }
        original.putAll(saved);
    }

    private Map<FieldKey, String> fields() {
        Map<FieldKey, String> fieldKeyValueMap = new EnumMap<>(FieldKey.class);

        fieldKeyValueMap.put(FieldKey.TITLE, songTitle.getText().toString());
        fieldKeyValueMap.put(FieldKey.ALBUM, albumTitle.getText().toString());
        fieldKeyValueMap.put(FieldKey.ALBUM_ARTIST, albumArtist.getText().toString());
        fieldKeyValueMap.put(FieldKey.ARTIST, artist.getText().toString());
        fieldKeyValueMap.put(FieldKey.GENRE, genre.getText().toString());
        fieldKeyValueMap.put(FieldKey.YEAR, year.getText().toString());
        fieldKeyValueMap.put(FieldKey.TRACK, trackNumber.getText().toString());
        fieldKeyValueMap.put(FieldKey.DISC_NO, discNumber.getText().toString());
        fieldKeyValueMap.put(FieldKey.LYRICS, lyrics.getText().toString());

        return fieldKeyValueMap;
    }

    @Override
    @NonNull
    protected ViewBinding getViewBinding() {
        ActivitySongTagEditorBinding binding = ActivitySongTagEditorBinding.inflate(LayoutInflater.from(this));

        songTitle = binding.title1;
        albumTitle = binding.title2;
        albumArtist = binding.albumArtist;
        artist = binding.artist;
        genre = binding.genre;
        year = binding.year;
        trackNumber = binding.trackNumber;
        discNumber = binding.discNumber;
        lyrics = binding.lyrics;

        fab = binding.playPauseFab;
        observableScrollView = binding.observableScrollView;
        toolbar = binding.toolbar;
        image = binding.image;
        header = binding.header;

        return binding;
    }

    @NonNull
    @Override
    protected List<Song> getSongs() {
        ArrayList<Song> songs = new ArrayList<>(1);
        long[] ids = getIntent().getLongArrayExtra(IDS);
        bulk = ids != null;
        if (ids == null) ids = new long[]{getId()};
        for (long id : ids) {
            Song song = Discography.getInstance().getSong(id);
            if (song.id == Song.EMPTY_SONG.id) {
                Toast.makeText(this, R.string.bulk_missing, Toast.LENGTH_LONG).show();
                songs.clear();
                break;
            }
            songs.add(song);
        }
        return songs;
    }

    @Override
    protected void loadImageFromFile(Uri imageFilePath) {

    }

    @Override
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {

    }

    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {

    }

    @Override
    public void afterTextChanged(Editable s) {
        if (bulk && s == lyrics.getText()) {
            if (s.toString().trim().isEmpty()) drafts.lyrics.remove(drafts.target);
            else drafts.lyrics.put(drafts.target, s.toString());
        }
        dataChanged();
    }

    @Override
    protected void setColors(int color) {
        super.setColors(color);
        int toolbarTitleColor = ToolbarContentTintHelper.toolbarTitleColor(this, color);
        songTitle.setTextColor(toolbarTitleColor);
        albumTitle.setTextColor(toolbarTitleColor);
    }
}
