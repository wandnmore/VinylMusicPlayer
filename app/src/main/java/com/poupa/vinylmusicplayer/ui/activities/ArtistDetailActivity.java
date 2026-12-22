package com.poupa.vinylmusicplayer.ui.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.Loader;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.afollestad.materialdialogs.util.DialogUtils;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.adapter.album.HorizontalAlbumAdapter;
import com.poupa.vinylmusicplayer.adapter.song.ArtistSongAdapter;
import com.poupa.vinylmusicplayer.databinding.ActivityArtistDetailBinding;
import com.poupa.vinylmusicplayer.databinding.SlidingMusicPanelLayoutBinding;
import com.poupa.vinylmusicplayer.dialogs.AddToPlaylistDialog;
import com.poupa.vinylmusicplayer.dialogs.MarkdownViewDialog;
import com.poupa.vinylmusicplayer.helper.menu.PlaybackOptions;
import com.poupa.vinylmusicplayer.glide.GlideApp;
import com.poupa.vinylmusicplayer.glide.VinylColoredTarget;
import com.poupa.vinylmusicplayer.glide.VinylGlideExtension;
import com.poupa.vinylmusicplayer.helper.MusicPlayerRemote;
import com.poupa.vinylmusicplayer.interfaces.LoaderIds;
import com.poupa.vinylmusicplayer.interfaces.PaletteColorHolder;
import com.poupa.vinylmusicplayer.lastfm.rest.LastFMRestClient;
import com.poupa.vinylmusicplayer.lastfm.rest.model.LastFmArtist;
import com.poupa.vinylmusicplayer.loader.ArtistLoader;
import com.poupa.vinylmusicplayer.misc.WrappedAsyncTaskLoader;
import com.poupa.vinylmusicplayer.model.Artist;
import com.poupa.vinylmusicplayer.model.Song;
import com.poupa.vinylmusicplayer.ui.activities.base.AbsSlidingMusicPanelActivity;
import com.poupa.vinylmusicplayer.util.CustomArtistImageUtil;
import com.poupa.vinylmusicplayer.util.MusicUtil;
import com.poupa.vinylmusicplayer.util.NavigationUtil;
import com.poupa.vinylmusicplayer.util.PreferenceUtil;
import com.poupa.vinylmusicplayer.util.SafeToast;

import java.util.ArrayList;
import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ArtistDetailActivity
        extends AbsSlidingMusicPanelActivity
        implements PaletteColorHolder, LoaderManager.LoaderCallbacks<Artist> {

    private static final int LOADER_ID = LoaderIds.ARTIST_DETAIL_ACTIVITY;
    private static final int REQUEST_CODE_SELECT_IMAGE = 1000;

    public static final String EXTRA_ARTIST_ID = "extra_artist_id";

    ActivityArtistDetailBinding layoutBinding;

    private View songListHeader;
    private RecyclerView albumRecyclerView;

    private MusicDetailHeader header;
    int toolbarColor;

    private Artist artist;
    @Nullable
    String biography;
    MarkdownViewDialog biographyDialog;
    HorizontalAlbumAdapter albumAdapter;
    private ArtistSongAdapter songAdapter;

    private LastFMRestClient lastFMRestClient;

    private boolean forceDownload;
    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setDrawUnderStatusbar();

        lastFMRestClient = new LastFMRestClient(this);
        usePalette = PreferenceUtil.getInstance().albumArtistColoredFooters();

        initViews();
        setUpToolbar();
        setUpViews();

        LoaderManager.getInstance(this).initLoader(LOADER_ID, getIntent().getExtras(), this);
    }

    @Override
    protected View createContentView() {
        final SlidingMusicPanelLayoutBinding slidingPanelBinding = createSlidingMusicPanel();
        layoutBinding = ActivityArtistDetailBinding.inflate(
                getLayoutInflater(),
                slidingPanelBinding.contentContainer,
                true);

        return slidingPanelBinding.getRoot();
    }

    private boolean usePalette;

    private void initViews() {
        songListHeader = LayoutInflater.from(this).inflate(R.layout.artist_detail_header, layoutBinding.list, false);
        albumRecyclerView = songListHeader.findViewById(R.id.recycler_view);
    }

    private void setUpViews() {
        setUpSongListView();
        setUpAlbumRecyclerView();
        setColors(DialogUtils.resolveColor(this, R.attr.defaultFooterColor));
    }

    private void setUpSongListView() {
        header = new MusicDetailHeader(layoutBinding.list, layoutBinding.title, true, () -> songAdapter.getDataSet());
        layoutBinding.list.addHeaderView(header.views.getRoot(), null, false);
        layoutBinding.list.addHeaderView(songListHeader, null, false);
        layoutBinding.list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView list, int state) {}

            @Override public void onScroll(android.widget.AbsListView list, int first, int count, int total) {
                header.updateScroll(first == 0);
            }
        });

        songAdapter = new ArtistSongAdapter(this, getArtist().getSongs(), this);
        layoutBinding.list.setAdapter(songAdapter);

    }

    private void setUpAlbumRecyclerView() {
        albumRecyclerView.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        albumAdapter = new HorizontalAlbumAdapter(this, getArtist().albums, usePalette, this);
        albumRecyclerView.setAdapter(albumAdapter);
        albumAdapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onChanged() {
                super.onChanged();
                if (albumAdapter.getItemCount() == 0) {finish();}
            }
        });
    }

    private void setUsePalette(boolean usePalette) {
        albumAdapter.usePalette(usePalette);
        PreferenceUtil.getInstance().setAlbumArtistColoredFooters(usePalette);
        this.usePalette = usePalette;
    }

    @Override
    protected void reload() {
        LoaderManager.getInstance(this).restartLoader(LOADER_ID, getIntent().getExtras(), this);
    }

    private void loadBiography() {
        loadBiography(Locale.getDefault().getLanguage());
    }

    void loadBiography(@Nullable final String lang) {
        biography = null;

        lastFMRestClient.getApiService()
                .getArtistInfo(getArtist().getName(), lang, null)
                .enqueue(new Callback<>() {
                    @Override
                    public void onResponse(@NonNull final Call<LastFmArtist> call, @NonNull final Response<LastFmArtist> response) {
                        final LastFmArtist lastFmArtist = response.body();
                        if (lastFmArtist != null && lastFmArtist.getArtist() != null && lastFmArtist.getArtist().getBio() != null) {
                            final String bioContent = lastFmArtist.getArtist().getBio().getContent();
                            if (bioContent != null && !bioContent.trim().isEmpty()) {
                                biography = bioContent;
                            }
                        }

                        // If the "lang" parameter is set and no biography is given, retry with default language
                        if (biography == null && lang != null) {
                            loadBiography(null);
                            return;
                        }

                        if (!PreferenceUtil.isAllowedToDownloadMetadata(ArtistDetailActivity.this)) {
                            if (biography != null) {
                                biographyDialog.setMarkdownContent(ArtistDetailActivity.this, biography);
                            } else {
                                biographyDialog.dismiss();
                                SafeToast.show(ArtistDetailActivity.this, getResources().getString(R.string.biography_unavailable));
                            }
                        }
                    }

                    @Override
                    public void onFailure(@NonNull final Call<LastFmArtist> call, @NonNull final Throwable t) {
                        t.printStackTrace();
                        biography = null;
                    }
                });
    }

    private void loadArtistImage() {
        GlideApp.with(this)
                .asBitmapPalette()
                .load(VinylGlideExtension.getArtistModel(artist, forceDownload))
                .transition(VinylGlideExtension.getDefaultTransition())
                .artistOptions(artist)
                .dontAnimate()
                .into(new VinylColoredTarget(header.views.image, true) {
                    @Override
                    public void onColorReady(int color) {
                        setColors(color);
                    }
                });
        forceDownload = false;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, final Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CODE_SELECT_IMAGE) {
            if (resultCode == RESULT_OK) {
                CustomArtistImageUtil.getInstance(this)
                        .setCustomArtistImage(artist, data.getData(), this::loadArtistImage);
            }
        } else {
            if (resultCode == RESULT_OK) {
                reload();
            }
        }
    }

    @Override
    public int getPaletteColor() {
        return toolbarColor;
    }

    void setColors(int color) {
        toolbarColor = header.applyColor(color);
        layoutBinding.toolbar.setBackgroundColor(toolbarColor);
        setNavigationbarColor(MusicDetailHeader.SURFACE);
        setTaskDescriptionColor(toolbarColor);
        statusBarCollapsedColor = toolbarColor;
        setStatusbarColor(toolbarColor);
    }

    private void setUpToolbar() {
        setSupportActionBar(layoutBinding.toolbar);
        getSupportActionBar().setTitle(null);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    }

    @Override
    public boolean onCreateOptionsMenu(final Menu menu) {
        getMenuInflater().inflate(R.menu.menu_artist_detail, menu);
        menu.findItem(R.id.action_colored_footers).setChecked(usePalette);
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull final MenuItem item) {
        final int id = item.getItemId();
        final ArrayList<Song> songs = songAdapter.getDataSet();
        if (id == R.id.action_sleep_timer) {
            PlaybackOptions.sleep(this);
            return true;
        } else if (id == R.id.action_equalizer) {
            NavigationUtil.openEqualizer(this);
            return true;
        } else if (id == R.id.action_shuffle_artist) {
            MusicPlayerRemote.openAndShuffleQueue(songs, true);
            return true;
        } else if (id == R.id.action_play_next) {
            MusicPlayerRemote.playNext(songs);
            return true;
        } else if (id == R.id.action_add_to_current_playing) {
            MusicPlayerRemote.enqueue(songs);
            return true;
        } else if (id == R.id.action_add_to_playlist) {
            AddToPlaylistDialog.create(songs).show(getSupportFragmentManager(), "ADD_PLAYLIST");
            return true;
        } else if (id == android.R.id.home) {
            super.onBackPressed();
            return true;
        } else if (id == R.id.action_biography) {
            if (biographyDialog == null) {
                biographyDialog = new MarkdownViewDialog.Builder(this)
                        .title(artist.getName())
                        .build();
            }
            if (PreferenceUtil.isAllowedToDownloadMetadata(this)) { // wiki should've been already downloaded
                if (biography != null) {
                    biographyDialog.setMarkdownContent(this, biography);
                    biographyDialog.show();
                } else {
                    SafeToast.show(this, getResources().getString(R.string.biography_unavailable));
                }
            } else { // force download
                biographyDialog.show();
                loadBiography();
            }
            return true;
        } else if (id == R.id.action_set_artist_image) {
            final Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            startActivityForResult(Intent.createChooser(intent, getString(R.string.pick_from_local_storage)), REQUEST_CODE_SELECT_IMAGE);
            return true;
        } else if (id == R.id.action_reset_artist_image) {
            SafeToast.show(ArtistDetailActivity.this, getResources().getString(R.string.updating));
            CustomArtistImageUtil.getInstance(ArtistDetailActivity.this)
                    .resetCustomArtistImage(artist, this::loadArtistImage);
            forceDownload = true;
            return true;
        } else if (id == R.id.action_colored_footers) {
            item.setChecked(!item.isChecked());
            setUsePalette(item.isChecked());
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onBackPressed() {
        albumRecyclerView.stopScroll();
        super.onBackPressed();
    }

    @Override
    public void setStatusbarColor(int color) {
        super.setStatusbarColor(color);
        setLightStatusbar(false);
    }

    private void setArtist(final Artist artist) {
        this.artist = artist;
        loadArtistImage();

        if (PreferenceUtil.isAllowedToDownloadMetadata(this)) {
            loadBiography();
        }

        layoutBinding.title.setText(artist.getName());
        header.views.heading.setText(artist.getName());
        header.views.playbackRow.summary.setText(MusicUtil.buildInfoString(
                MusicUtil.getAlbumCountString(this, artist.getAlbumCount()),
                MusicUtil.getSongCountString(this, artist.getSongCount()),
                MusicUtil.getReadableDurationString(MusicUtil.getTotalDuration(artist.getSongs()))));

        songAdapter.swapDataSet(artist.getSongs());
        albumAdapter.swapDataSet(artist.albums);
    }

    private Artist getArtist() {
        if (artist == null) {artist = Artist.EMPTY;}
        return artist;
    }

    @Override
    @NonNull
    public Loader<Artist> onCreateLoader(int id, @NonNull final Bundle args) {
        return new AsyncArtistDataLoader(this, args.getLong(EXTRA_ARTIST_ID));
    }

    @Override
    public void onPlayingMetaChanged() {
        super.onPlayingMetaChanged();

        // give the adapter a chance to update the decoration
        songAdapter.notifyDataSetChanged();
    }

    @Override
    public void onPlayStateChanged() {
        super.onPlayStateChanged();

        // give the adapter a chance to update the decoration
        songAdapter.notifyDataSetChanged();
    }

    @Override
    public void onLoadFinished(@NonNull final Loader<Artist> loader, final Artist data) {
        setArtist(data);
    }

    @Override
    public void onLoaderReset(@NonNull final Loader<Artist> loader) {
        this.artist = Artist.EMPTY;
        songAdapter.swapDataSet(artist.getSongs());
        albumAdapter.swapDataSet(artist.albums);
    }

    private static class AsyncArtistDataLoader extends WrappedAsyncTaskLoader<Artist> {
        private final long artistId;

        AsyncArtistDataLoader(final Context context, long artistId) {
            super(context);
            this.artistId = artistId;
        }

        @Override
        public Artist loadInBackground() {
            return ArtistLoader.getArtist(artistId);
        }
    }
}
