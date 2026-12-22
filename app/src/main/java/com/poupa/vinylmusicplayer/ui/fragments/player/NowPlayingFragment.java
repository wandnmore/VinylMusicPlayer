package com.poupa.vinylmusicplayer.ui.fragments.player;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import com.poupa.vinylmusicplayer.util.NavigationUtil;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;


import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.databinding.FragmentNowPlayingBinding;
import com.poupa.vinylmusicplayer.helper.MusicPlayerRemote;
import com.poupa.vinylmusicplayer.model.Song;
import com.poupa.vinylmusicplayer.helper.menu.AlbumAccent;
import com.poupa.vinylmusicplayer.model.lyrics.AbsSynchronizedLyrics;
import com.poupa.vinylmusicplayer.model.lyrics.Lyrics;
import com.poupa.vinylmusicplayer.ui.activities.base.AbsSlidingMusicPanelActivity;
import com.poupa.vinylmusicplayer.ui.fragments.player.flat.FlatPlayerPlaybackControlsFragment;

public class NowPlayingFragment extends AbsPlayerFragment {
    private FragmentNowPlayingBinding binding;
    private View cover;
    private MenuItem toggle;
    private int automatic = 0xff333333;
    private int background = 0xff121212;
    private boolean expanded;
    private boolean reading;
    private androidx.recyclerview.widget.RecyclerView upcoming;
    private UpcomingAdapter queue;
    private boolean showingQueue;
    private boolean loading;
    private Lyrics lyrics;
    private Song displayedSong;
    private int active = -1;
    private long manualScrollUntil;
    private final Runnable tick = this::highlight;

    static int muted(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[1] *= 0.62f;
        hsv[2] = Math.max(0.13f, hsv[2] * 0.52f);
        return Color.HSVToColor(hsv);
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle state) {
        binding = FragmentNowPlayingBinding.inflate(inflater, parent, false);
        return binding.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        super.onViewCreated(view, state);
        toolbar = binding.playerToolbar;
        toolbar.inflateMenu(R.menu.menu_player);
        com.poupa.vinylmusicplayer.helper.menu.ActionSheet.attach(toolbar, NowPlayingFragment::currentTrack);
        toolbar.setNavigationIcon(R.drawable.ic_expand_more_white_24dp);
        toolbar.setNavigationOnClickListener(v -> host().collapsePanel());
        toolbar.setOnMenuItemClickListener(this);
        setUpPlayerToolbar();
        toolbar.getMenu().findItem(R.id.select_lyrics).setOnMenuItemClickListener(item -> {
            if (lyrics != null) {
                com.poupa.vinylmusicplayer.dialogs.LyricsDialog.create(lyrics)
                        .show(getParentFragmentManager(), "SELECT_LYRICS");
            }
            return true;
        });
        toggle = toolbar.getMenu().add(R.string.lyrics);
        toggle.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        toggle.setOnMenuItemClickListener(item -> {
            showLyrics(!reading);
            return true;
        });
        setUpSubFragments();
        var controls = (FlatPlayerPlaybackControlsFragment) getChildFragmentManager()
                .findFragmentById(R.id.playback_controls_fragment);
        controls.setDark(false);
        cover = getChildFragmentManager().findFragmentById(R.id.player_album_cover_fragment).requireView();
        binding.artArea.addOnLayoutChangeListener((area, l, t, r, b, ol, ot, or, ob) -> {
            int side = Math.min((int) ((r - l) * 0.85f), (int) ((b - t) * 0.95f));
            if (side > 0 && side != cover.getLayoutParams().width) {
                var params = cover.getLayoutParams();
                params.width = params.height = side;
                cover.setLayoutParams(params);
            }
        });
        binding.lyricsScroll.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                manualScrollUntil = android.os.SystemClock.uptimeMillis() + 4500;
            }
            return false;
        });
        upcoming = new androidx.recyclerview.widget.RecyclerView(requireContext());
        binding.artArea.addView(upcoming);
        upcoming.setVisibility(View.GONE);
        queue = new UpcomingAdapter(upcoming);
        binding.controlArea.findViewById(R.id.open_queue).setOnClickListener(v -> showQueue(!showingQueue));
        AlbumAccent.changes().observe(getViewLifecycleOwner(), id -> applyGradient());
        applyGradient();
        showLyrics(state != null && state.getBoolean("reading"));
        if (state != null && state.getBoolean("queue")) showQueue(true);
    }

    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("reading", reading);
        out.putBoolean("queue", showingQueue);
    }

    private AbsSlidingMusicPanelActivity host() {
        return (AbsSlidingMusicPanelActivity) requireActivity();
    }

    @Override public void onColorChanged(int color) {
        if (binding == null) return;
        automatic = color;
        applyGradient();
    }

    private void applyGradient() {
        if (binding == null) return;
        int accent = AlbumAccent.resolve(currentTrack().albumId, automatic);
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        hsv[1] = Math.min(1f, hsv[1] * 1.18f);
        hsv[2] = Math.min(0.86f, hsv[2] * 1.12f);
        background = Color.HSVToColor(hsv);
        while (androidx.core.graphics.ColorUtils.calculateContrast(Color.WHITE, background) < 4.5) {
            hsv[2] *= 0.94f;
            background = Color.HSVToColor(hsv);
        }
        int middle = androidx.core.graphics.ColorUtils.blendARGB(background, 0xff121212, 0.48f);
        int lower = androidx.core.graphics.ColorUtils.blendARGB(background, 0xff121212, 0.86f);
        binding.getRoot().setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{background, middle, lower, 0xff121212}));
        super.onColorChanged(background);
    }

    @Override public int getPaletteColor() { return background; }

    @Override public void onToolbarToggled() { /* Keep playback actions visible. */ }

    @Override public void onServiceConnected() { refresh(); }
    @Override public void onPlayingMetaChanged() { refresh(); }

    @Override public void onMediaStoreChanged() {
        super.onMediaStoreChanged();
        if (currentTrack() != displayedSong) refresh();
    }

    static Song currentTrack() {
        Song current = MusicPlayerRemote.getCurrentSong();
        Song updated = com.poupa.vinylmusicplayer.discog.Discography.getInstance().getSong(current.id);
        return updated.id == Song.EMPTY_SONG.id ? current : updated;
    }

    private void refresh() {
        if (binding == null) return;
        if (showingQueue) queue.reload();
        Song song = currentTrack();
        displayedSong = song;
        applyGradient();
        binding.trackName.setText(song.getTitle());
        binding.trackArtist.setText(TextUtils.join(", ", song.getArtistNames()));
        binding.trackArtist.setOnClickListener(v ->
                NavigationUtil.goToArtist(requireActivity(), song.getArtistNames()));
        toolbar.getMenu().findItem(R.id.action_tag_editor).setVisible(song.id != Song.EMPTY_SONG.id);
        toolbar.getMenu().findItem(R.id.select_lyrics).setVisible(false);
        lyrics = null;
        loading = song.id != Song.EMPTY_SONG.id;
        if (reading) renderLyrics();
        if (loading) updateIsFavorite();
        updateLyrics();
    }

    @Override protected boolean onLyricsLoaded(Lyrics result) {
        loading = false;
        lyrics = result;
        toolbar.getMenu().findItem(R.id.select_lyrics).setVisible(result != null);
        if (reading) renderLyrics();
        return true;
    }

    @Override public void onQueueChanged() {
        if (showingQueue && binding != null) queue.reload();
    }

    private void showQueue(boolean show) {
        if (reading) showLyrics(false);
        showingQueue = show;
        upcoming.setVisibility(show ? View.VISIBLE : View.GONE);
        cover.setVisibility(show ? View.INVISIBLE : View.VISIBLE);
        ((android.widget.ImageButton) binding.controlArea.findViewById(R.id.open_queue))
                .setColorFilter(show ? 0xff1ed760 : Color.WHITE);
        if (expanded) host().setAntiDragView(show ? upcoming : binding.controlArea);
        if (show) queue.reload();
    }

    private void showLyrics(boolean show) {
        if (showingQueue) showQueue(false);
        reading = show;
        cover.setVisibility(show ? View.INVISIBLE : View.VISIBLE);
        binding.lyricsScroll.setVisibility(show ? View.VISIBLE : View.GONE);
        toggle.setTitle(show ? R.string.show_artwork : R.string.lyrics);
        if (expanded) host().setAntiDragView(show ? binding.lyricsScroll : binding.controlArea);
        if (show) renderLyrics();
        else binding.lyricsScroll.removeCallbacks(tick);
    }

    private TextView line(CharSequence text) {
        TextView row = new TextView(requireContext());
        int pad = Math.round(10 * getResources().getDisplayMetrics().density);
        row.setPadding(pad, pad, pad, pad);
        row.setTextSize(20);
        row.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        row.setTextColor(0xffdddddd);
        row.setTextIsSelectable(lyrics != null);
        row.setText(text);
        binding.lyricsLines.addView(row, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        return row;
    }

    private void renderLyrics() {
        binding.lyricsScroll.removeCallbacks(tick);
        binding.lyricsScroll.scrollTo(0, 0);
        binding.lyricsLines.removeAllViews();
        active = -1;
        manualScrollUntil = 0;
        if (lyrics instanceof AbsSynchronizedLyrics timed) {
            for (int i = 0; i < timed.lineCount(); i++) {
                int position = timed.startMillis(i);
                TextView row = line(timed.textAt(i));
                // Selectable TextViews otherwise consume the first tap just to gain focus.
                row.setOnTouchListener((v, event) -> {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) v.requestFocus();
                    return false;
                });
                row.setOnClickListener(v -> {
                    if (row.hasSelection() || MusicPlayerRemote.getCurrentSong().id != timed.song.id) return;
                    manualScrollUntil = 0;
                    MusicPlayerRemote.seekTo(position);
                });
            }
            binding.lyricsScroll.post(tick);
        } else {
            line(lyrics == null ? getString(loading ? R.string.lyrics_loading : R.string.lyrics_missing)
                    : lyrics.getText());
        }
    }

    private void highlight() {
        if (!expanded || !reading || binding == null || !isResumed()
                || !(lyrics instanceof AbsSynchronizedLyrics timed)) return;
        var scroll = binding.lyricsScroll;
        scroll.removeCallbacks(tick);
        int next = timed.activeLine(MusicPlayerRemote.getSongProgressMillis());
        if (next != active) {
            if (active >= 0) ((TextView) binding.lyricsLines.getChildAt(active)).setTextColor(0xffdddddd);
            active = next;
            if (next >= 0) {
                TextView row = (TextView) binding.lyricsLines.getChildAt(next);
                row.setTextColor(0xff1ed760);
                View focused = binding.lyricsLines.findFocus();
                boolean selecting = focused instanceof TextView text && text.hasSelection();
                if (!selecting && android.os.SystemClock.uptimeMillis() >= manualScrollUntil) {
                    scroll.smoothScrollTo(0, Math.max(0, row.getTop() - scroll.getHeight() / 3));
                }
            }
        }
        scroll.postDelayed(tick, 100);
    }

    @Override public void onResume() {
        super.onResume();
        if (binding != null && currentTrack() != displayedSong) refresh();
        highlight();
    }

    @Override public void onShow() {
        expanded = true;
        host().setAntiDragView(showingQueue ? upcoming : reading ? binding.lyricsScroll : binding.controlArea);
        highlight();
    }

    @Override public void onHide() {
        expanded = false;
        if (showingQueue) showQueue(false);
        if (reading) showLyrics(false);
        binding.lyricsScroll.removeCallbacks(tick);
    }

    @Override public boolean onBackPressed() {
        if (expanded && showingQueue) { showQueue(false); return true; }
        if (!expanded || !reading) return false;
        showLyrics(false);
        return true;
    }

    @Override public void onDestroyView() {
        binding.lyricsScroll.removeCallbacks(tick);
        super.onDestroyView();
        binding = null;
        showingQueue = false;
        queue = null;
        upcoming = null;
    }
}
