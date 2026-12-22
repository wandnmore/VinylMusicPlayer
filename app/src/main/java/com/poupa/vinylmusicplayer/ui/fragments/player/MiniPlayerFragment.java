package com.poupa.vinylmusicplayer.ui.fragments.player;

import com.poupa.vinylmusicplayer.model.Song;
import com.poupa.vinylmusicplayer.helper.menu.AlbumAccent;
import com.poupa.vinylmusicplayer.glide.GlideApp;
import com.poupa.vinylmusicplayer.glide.VinylColoredTarget;
import com.poupa.vinylmusicplayer.glide.VinylGlideExtension;
import com.poupa.vinylmusicplayer.discog.Discography;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.kabouzeid.appthemehelper.ThemeStore;
import com.kabouzeid.appthemehelper.util.ATHUtil;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.databinding.FragmentMiniPlayerBinding;
import com.poupa.vinylmusicplayer.helper.MusicPlayerRemote;
import com.poupa.vinylmusicplayer.helper.MusicProgressViewUpdateHelper;
import com.poupa.vinylmusicplayer.helper.PlayPauseButtonOnClickHandler;
import com.poupa.vinylmusicplayer.ui.fragments.AbsMusicServiceFragment;
import com.poupa.vinylmusicplayer.views.PlayPauseDrawable;

import me.zhanghai.android.materialprogressbar.MaterialProgressBar;

/**
 * @author Karim Abou Zeid (kabouzeid)
 */
public class MiniPlayerFragment extends AbsMusicServiceFragment implements MusicProgressViewUpdateHelper.Callback {
    private FragmentMiniPlayerBinding binding;
    TextView miniPlayerTitle;
    ImageView miniPlayerPlayPauseButton;
    MaterialProgressBar progressBar;

    private PlayPauseDrawable miniPlayerPlayPauseDrawable;

    private MusicProgressViewUpdateHelper progressViewUpdateHelper;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        progressViewUpdateHelper = new MusicProgressViewUpdateHelper(this);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentMiniPlayerBinding.inflate(inflater, container, false);
        miniPlayerTitle = binding.miniPlayerTitle;
        miniPlayerPlayPauseButton = binding.miniPlayerPlayPauseButton;
        progressBar = binding.progressBar;

        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        view.setOnTouchListener(new FlingPlayBackController(getActivity()));
        setUpMiniPlayer();
        AlbumAccent.changes().observe(getViewLifecycleOwner(), id -> updateSongTitle());
    }

    private void setUpMiniPlayer() {
        setUpPlayPauseButton();
        progressBar.setSupportProgressTintList(ColorStateList.valueOf(ThemeStore.accentColor(getActivity())));
    }

    private void setUpPlayPauseButton() {
        miniPlayerPlayPauseDrawable = new PlayPauseDrawable(getActivity());
        miniPlayerPlayPauseButton.setImageDrawable(miniPlayerPlayPauseDrawable);
        miniPlayerPlayPauseButton.setColorFilter(android.graphics.Color.WHITE, PorterDuff.Mode.SRC_IN);
        var handler = new PlayPauseButtonOnClickHandler();
        miniPlayerPlayPauseButton.setOnClickListener(v -> {
            if (!restoreLastSong(true)) handler.onClick(v);
        });
    }

    @Override public void onMediaStoreChanged() {
        super.onMediaStoreChanged();
        updateSongTitle();
    }

    public Song displaySong() {
        Song current = NowPlayingFragment.currentTrack();
        if (current.id != Song.EMPTY_SONG.id || !MusicPlayerRemote.getPlayingQueue().isEmpty()) return current;
        long id = requireContext().getSharedPreferences("playback", 0).getLong("lastSong", Song.EMPTY_SONG.id);
        return Discography.getInstance().getSong(id);
    }

    public boolean restoreLastSong(boolean play) {
        if (!MusicPlayerRemote.getPlayingQueue().isEmpty()) return false;
        Song last = displaySong();
        if (last.id == Song.EMPTY_SONG.id) return false;
        MusicPlayerRemote.openQueue(java.util.Collections.singletonList(last), 0, play);
        return true;
    }

    @Override
    public void onQueueChanged() {
        updateSongTitle();
    }

    public void updateSongTitle() {
        if (getView() == null) return;
        Song song = displaySong();
        if (song.id == Song.EMPTY_SONG.id) return;
        miniPlayerTitle.setText(song.getTitle());
        binding.miniArtist.setText(android.text.TextUtils.join(", ", song.getArtistNames()));
        GlideApp.with(this).asBitmapPalette().load(VinylGlideExtension.getSongModel(song))
                .songOptions(song).override(256, 256)
                .into(new VinylColoredTarget(binding.miniPlayerImage, true) {
                    @Override public void onColorReady(int color) {
                        if (MiniPlayerFragment.this.getView() == null) return;
                        var card = new android.graphics.drawable.GradientDrawable();
                        card.setCornerRadius(9 * getResources().getDisplayMetrics().density);
                        card.setColor(NowPlayingFragment.muted(AlbumAccent.resolve(song.albumId, color)));
                        binding.miniCard.setBackground(card);
                    }
                });
    }

    @Override
    public void onServiceConnected() {
        updateSongTitle();
        updatePlayPauseDrawableState(false);
    }

    @Override
    public void onPlayingMetaChanged() {
        updateSongTitle();
    }

    @Override
    public void onPlayStateChanged() {
        updatePlayPauseDrawableState(true);
    }

    @Override
    public void onUpdateProgressViews(int progress, int total) {
        progressBar.setMax(total);
        progressBar.setProgress(progress);
    }

    @Override
    public void onResume() {
        super.onResume();
        updateSongTitle();
        progressViewUpdateHelper.start();
    }

    @Override
    public void onPause() {
        super.onPause();
        progressViewUpdateHelper.stop();
    }

    private static class FlingPlayBackController implements View.OnTouchListener {

        GestureDetector flingPlayBackController;

        public FlingPlayBackController(Context context) {
            flingPlayBackController = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                    if (Math.abs(velocityX) > Math.abs(velocityY)) {
                        if (velocityX < 0) {
                            MusicPlayerRemote.playNextSong(true);
                            return true;
                        } else if (velocityX > 0) {
                            MusicPlayerRemote.playPreviousSong(true);
                            return true;
                        }
                    }
                    return false;
                }
            });
        }

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            return flingPlayBackController.onTouchEvent(event);
        }
    }

    protected void updatePlayPauseDrawableState(boolean animate) {
        if (MusicPlayerRemote.isPlaying()) {
            miniPlayerPlayPauseDrawable.setPause(animate);
        } else {
            miniPlayerPlayPauseDrawable.setPlay(animate);
        }
    }
}
