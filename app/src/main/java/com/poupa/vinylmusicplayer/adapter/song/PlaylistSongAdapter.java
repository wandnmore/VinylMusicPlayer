package com.poupa.vinylmusicplayer.adapter.song;

import android.view.MenuItem;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Pair;

import com.poupa.vinylmusicplayer.databinding.DetailPlaybackRowBinding;
import com.poupa.vinylmusicplayer.helper.MusicPlayerRemote;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.databinding.ItemGridBinding;
import com.poupa.vinylmusicplayer.databinding.ItemListBinding;
import com.poupa.vinylmusicplayer.interfaces.PaletteColorHolder;
import com.poupa.vinylmusicplayer.model.Song;
import com.poupa.vinylmusicplayer.ui.activities.base.AbsThemeActivity;
import com.poupa.vinylmusicplayer.util.MusicUtil;
import com.poupa.vinylmusicplayer.util.NavigationUtil;

import java.util.ArrayList;

/**
 * @author Karim Abou Zeid (kabouzeid)
 */
public class PlaylistSongAdapter extends AbsOffsetSongAdapter {

    private boolean shuffleOnPlay;

    private void updateShuffle(android.widget.ImageButton button) {
        button.setSelected(shuffleOnPlay);
        button.setImageTintList(android.content.res.ColorStateList.valueOf(shuffleOnPlay ? 0xff1ed760 : 0xffdadada));
    }

    public PlaylistSongAdapter(@NonNull final AbsThemeActivity activity, @NonNull ArrayList<Song> dataSet, boolean usePalette,
                               @Nullable PaletteColorHolder palette) {
        super(activity, dataSet, usePalette, palette, false);
        setMultiSelectMenuRes(R.menu.menu_cannot_delete_single_songs_playlist_songs_selection);
    }

    @NonNull
    @Override
    protected SongAdapter.ViewHolder createViewHolder(@NonNull ItemListBinding binding) {
        return new PlaylistSongAdapter.ViewHolder(binding);
    }

    @NonNull
    @Override
    protected SongAdapter.ViewHolder createViewHolder(@NonNull ItemGridBinding binding) {
        return new PlaylistSongAdapter.ViewHolder(binding);
    }

    @NonNull
    @Override
    public SongAdapter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType != OFFSET_ITEM) return super.onCreateViewHolder(parent, viewType);
        DetailPlaybackRowBinding row = DetailPlaybackRowBinding.inflate(LayoutInflater.from(activity), parent, false);
        updateShuffle(row.shuffle);
        row.play.setOnClickListener(v -> MusicPlayerRemote.playPlaylist(dataSet, shuffleOnPlay));
        row.shuffle.setOnClickListener(v -> {
            shuffleOnPlay = !shuffleOnPlay;
            updateShuffle(row.shuffle);
        });
        return new AbsOffsetSongAdapter.ViewHolder(row);
    }

    @Override
    public void onBindViewHolder(@NonNull final SongAdapter.ViewHolder holder, int position) {
        if (holder.getItemViewType() == OFFSET_ITEM) {
            if (holder.title != null) holder.title.setText(MusicUtil.getPlaylistInfoString(activity, dataSet));
        } else {
            super.onBindViewHolder(holder, position - 1);
        }
    }

    public class ViewHolder extends AbsOffsetSongAdapter.ViewHolder {
        public ViewHolder(@NonNull ItemListBinding binding) {
            super(binding);
        }

        public ViewHolder(@NonNull ItemGridBinding binding) {
            super(binding);
        }

        @Override
        protected int getSongMenuRes() {
            return R.menu.menu_item_cannot_delete_single_songs_playlist_song;
        }

        @Override
        protected boolean onSongMenuItemClick(MenuItem item) {
            if (item.getItemId() == R.id.action_go_to_album) {
                Pair<View, String>[] albumPairs = new Pair[]{
                        Pair.create(image, activity.getString(R.string.transition_album_art))
                };
                NavigationUtil.goToAlbum(activity, dataSet.get(getAdapterPosition() - 1).albumId, albumPairs);
                return true;
            }
            return super.onSongMenuItemClick(item);
        }
    }
}
