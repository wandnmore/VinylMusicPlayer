package com.poupa.vinylmusicplayer.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.widget.ImageView;

import androidx.appcompat.content.res.AppCompatResources;
import androidx.palette.graphics.Palette;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.FutureTarget;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.glide.VinylGlideExtension;
import com.poupa.vinylmusicplayer.model.Playlist;
import com.poupa.vinylmusicplayer.model.Song;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;

public final class PlaylistCover {
    private static final ExecutorService READS = Executors.newFixedThreadPool(2);
    private static final ExecutorService WRITES = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private PlaylistCover() {}

    public interface ColorListener { void onColor(int color); }
    public interface SaveListener { void onSaved(boolean success); }

    private static File file(Context context, long id) {
        return new File(context.getFilesDir(), "playlist-cover-" + id + ".jpg");
    }

    public static void rename(Context context, long before, long after) {
        if (before != after) file(context, before).renameTo(file(context, after));
    }

    public static void remove(Context context, long id) {
        new AtomicFile(file(context, id)).delete();
    }

    // Only the cropped image is retained. The source URI can be temporary.
    public static void save(Context context, long id, Uri uri, SaveListener listener) {
        saveImage(context, file(context, id), uri, listener);
    }

    public static void saveImage(Context context, File destination, Uri uri, SaveListener listener) {
        Context app = context.getApplicationContext();
        WRITES.execute(() -> {
            AtomicFile output = new AtomicFile(destination);
            FileOutputStream stream = null;
            try {
                Bitmap cover = Bitmap.createBitmap(960, 960, Bitmap.Config.ARGB_8888);
                draw(app, new Canvas(cover), uri, 0, 0, 960);
                stream = output.startWrite();
                if (!cover.compress(Bitmap.CompressFormat.JPEG, 92, stream)) throw new IOException();
                output.finishWrite(stream);
                MAIN.post(() -> listener.onSaved(true));
            } catch (Exception failure) {
                if (stream != null) output.failWrite(stream);
                MAIN.post(() -> listener.onSaved(false));
            }
        });
    }

    private static void draw(Context app, Canvas canvas, Object model, int x, int y, int size)
            throws ExecutionException, InterruptedException {
        var request = Glide.with(app).asBitmap().centerCrop().disallowHardwareConfig();
        if (model instanceof Song song) {
            request = request.signature(VinylGlideExtension.createSignature(song))
                    .load(VinylGlideExtension.getSongModel(song));
        } else {
            request = request.skipMemoryCache(true).diskCacheStrategy(
                    com.bumptech.glide.load.engine.DiskCacheStrategy.NONE).load(model);
        }
        FutureTarget<Bitmap> target = request.submit(size, size);
        try {
            canvas.drawBitmap(target.get(), null, new Rect(x, y, x + size, y + size),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
        } finally {
            Glide.with(app).clear(target);
        }
    }

    public static void bind(ImageView image, Playlist playlist, List<? extends Song> songs,
                            int fallback, ColorListener listener) {
        Context app = image.getContext().getApplicationContext();
        Object old = image.getTag(R.id.cover_work);
        if (old instanceof Future<?> pending) pending.cancel(true);
        if (old == null || listener == null) image.setImageResource(fallback);
        List<? extends Song> first = songs == null ? null :
                new ArrayList<>(songs.subList(0, Math.min(4, songs.size())));
        int size = listener == null ? 192 : 768;
        Object token = new Object();
        var task = new FutureTask<Void>(() -> {
            Bitmap result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(result);
            canvas.drawColor(0xff303030);
            File custom = file(app, playlist.id);
            try {
                if (custom.exists()) draw(app, canvas, custom, 0, 0, size);
                else collage(app, canvas, first == null ? playlist.getSongs(app) : first, fallback, size);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | RuntimeException unavailable) {
                return;
            }
            Palette palette = listener == null ? null : Palette.from(result).generate();
            int color = palette == null ? 0 : palette.getVibrantColor(
                    palette.getDarkVibrantColor(palette.getDominantColor(result.getPixel(size / 2, size / 2))));
            MAIN.post(() -> {
                if (image.getTag(R.id.cover_request) != token) return;
                image.setImageBitmap(result);
                if (listener != null) listener.onColor(color);
            });
        }, null);
        image.setTag(R.id.cover_request, token);
        image.setTag(R.id.cover_work, task);
        READS.execute(task);
    }

    private static void collage(Context app, Canvas canvas, List<? extends Song> songs,
                                int fallback, int size) throws InterruptedException {
        int count = Math.min(4, songs.size());
        int tile = count < 2 ? size : size / 2;
        for (int i = 0; i < (count < 2 ? 1 : 4); i++) {
            int x = i % 2 * tile;
            int y = i / 2 * tile;
            if (count > 0) {
                try {
                    draw(app, canvas, songs.get(i % count), x, y, tile);
                    continue;
                } catch (ExecutionException noArtwork) {
                    // Preserve track order even when a file has no embedded artwork.
                }
            }
            Drawable icon = AppCompatResources.getDrawable(app, fallback);
            if (icon != null) {
                int pad = tile / 4;
                icon.setBounds(x + pad, y + pad, x + tile - pad, y + tile - pad);
                icon.draw(canvas);
            }
        }
    }
}
