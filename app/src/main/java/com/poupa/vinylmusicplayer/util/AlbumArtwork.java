package com.poupa.vinylmusicplayer.util;

import android.content.Context;
import android.widget.Toast;

import com.poupa.vinylmusicplayer.App;
import com.poupa.vinylmusicplayer.R;

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;

public final class AlbumArtwork {
    private static final AtomicInteger version = new AtomicInteger();

    private static final androidx.lifecycle.MutableLiveData<Long> updates = new androidx.lifecycle.MutableLiveData<>();

    public static androidx.lifecycle.LiveData<Long> updates() { return updates; }

    private AlbumArtwork() {}

    public static File file(long albumId) {
        return new File(App.getStaticContext().getFilesDir(), "album-cover-" + albumId + ".jpg");
    }

    public static int revision() { return version.get(); }

    public static void changed(Context context, long albumId, boolean success) {
        if (success) {
            version.incrementAndGet();
            updates.postValue(albumId);
            PlaylistsUtil.notifyChange(context);
        }
        Toast.makeText(context, success ? R.string.art_updated : R.string.art_failed, Toast.LENGTH_SHORT).show();
    }
}
