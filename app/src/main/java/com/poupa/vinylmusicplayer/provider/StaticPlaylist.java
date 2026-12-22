package com.poupa.vinylmusicplayer.provider;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.poupa.vinylmusicplayer.App;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.loader.PlaylistLoader;
import com.poupa.vinylmusicplayer.loader.PlaylistSongLoader;
import com.poupa.vinylmusicplayer.model.Playlist;
import com.poupa.vinylmusicplayer.util.PrefKey;
import com.poupa.vinylmusicplayer.util.SafeToast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * @author SC (soncaokim)
 */
public class StaticPlaylist extends PreferenceBackedReorderableSongList {
    private static final String PREF_MIGRATED_STATIC_PLAYLISTS = PrefKey.nonExportableKey("migrated_static_playlists");

    private static final String PREF_DEVICE_IMPORTS = PrefKey.nonExportableKey("imported_device_playlists_v2");

    @NonNull
    private static List<StaticPlaylist> importDevicePlaylists(@NonNull final Context context, @NonNull final Set<String> internalNames) {
        List<StaticPlaylist> importedPlaylists = new ArrayList<>();

        final SharedPreferences preferences = getPreferences();
        final boolean noMigrationMarker = !preferences.contains(PREF_MIGRATED_STATIC_PLAYLISTS)
                && !preferences.contains(PREF_DEVICE_IMPORTS);
        Set<String> seen = new HashSet<>(preferences.getStringSet(PREF_DEVICE_IMPORTS, new HashSet<>()));
        Set<String> skippedNames = new HashSet<>();
        int previousSize = seen.size();

        List<Playlist> pending = pendingImports(PlaylistLoader.getAllPlaylists(context),
                internalNames, seen, skippedNames);
        for (Playlist playlist : pending) {
            String name = playlist.name;
            StaticPlaylist importedPlaylist = new StaticPlaylist(name);
            importedPlaylist.addSongs(PlaylistSongLoader.getPlaylistSongList(context, playlist.id));
            importedPlaylists.add(importedPlaylist);
        }

        // Never forget sources just because MediaStore temporarily returns no rows.
        if (noMigrationMarker || seen.size() != previousSize) {
            preferences.edit().putStringSet(PREF_DEVICE_IMPORTS, seen).apply();
        }

        if (noMigrationMarker) {
            new Handler(context.getMainLooper()).post(() -> {
                final String message = !skippedNames.isEmpty()
                    ? context.getResources().getString(R.string.imported_x_skipped_x_playlists, importedPlaylists.size(), skippedNames.size())
                    : context.getResources().getString(R.string.imported_x_playlists, importedPlaylists.size());
                SafeToast.show(context, message);
            });
        }

        return importedPlaylists;
    }

    static List<Playlist> pendingImports(List<Playlist> device, Set<String> internalNames,
                                         Set<String> seen, Set<String> skippedNames) {
        List<Playlist> pending = new ArrayList<>();
        for (Playlist playlist : device) {
            // Remember sources even if a local copy already exists at upgrade time.
            // A new device file with the same name can still be imported.
            if (!seen.add(playlist.id + ":" + playlist.name)) continue;
            if (internalNames.add(playlist.name)) pending.add(playlist);
            else skippedNames.add(playlist.name);
        }
        return pending;
    }

    @NonNull
    public static synchronized List<StaticPlaylist> getAllPlaylists() {
        List<StaticPlaylist> internalPlaylists = new ArrayList<>();
        Set<String> internalNames = new HashSet<>();
        for (PreferencesBackedSongList playlist : PreferencesBackedSongList.loadAll()) {
            internalNames.add(playlist.name);
            internalPlaylists.add(new StaticPlaylist(playlist.name));
        }

        List<StaticPlaylist> importedPlaylists = importDevicePlaylists(App.getStaticContext(), internalNames);
        internalPlaylists.addAll(importedPlaylists);

        return internalPlaylists;
    }

    @Nullable
    public static StaticPlaylist getPlaylist(final long id) {
        List<StaticPlaylist> all = getAllPlaylists();
        for (StaticPlaylist item : all) {
            Playlist playlist = item.asPlaylist();
            if (playlist.id == id) {return item;}
        }
        return null;
    }

    @Nullable
    public static StaticPlaylist getPlaylist(@NonNull final String playlistName) {
        List<StaticPlaylist> all = getAllPlaylists();
        for (StaticPlaylist item : all) {
            Playlist playlist = item.asPlaylist();
            if (TextUtils.equals(playlist.name, playlistName)) {return item;}
        }
        return null;
    }

    @NonNull
    public static StaticPlaylist getOrCreatePlaylist(@NonNull final String name) {
        StaticPlaylist result = getPlaylist(name);
        if (result == null) {
            result = new StaticPlaylist(name);
            result.save(null);
        }
        return result;
    }

    public static synchronized void removePlaylist(@NonNull final String name) {
        remove(name);
    }

    public StaticPlaylist(@NonNull final String name) {
        super(name);
    }

    public boolean assignImport(List<Long> slots, int slot, long id, int legacyIndex, long legacyId) {
        if (slots != null) {
            if (!com.poupa.vinylmusicplayer.helper.ImportOrder.assign(songIds, slots, slot, id)) return false;
        } else if (legacyIndex >= 0) {
            if (legacyIndex >= songIds.size() || songIds.get(legacyIndex) != legacyId) return false;
            songIds.set(legacyIndex, id);
        } else {
            songIds.add(id);
        }
        save(null);
        return true;
    }

    public Playlist asPlaylist() {
        return new Playlist(
                // MD5-based algo, supposed to yield more unique ID than String.hash
                UUID.nameUUIDFromBytes(name.getBytes()).getMostSignificantBits(),
                name
        );
    }
}
