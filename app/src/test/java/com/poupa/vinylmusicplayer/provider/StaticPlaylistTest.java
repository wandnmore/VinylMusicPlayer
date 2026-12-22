package com.poupa.vinylmusicplayer.provider;

import com.poupa.vinylmusicplayer.model.Playlist;
import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

public class StaticPlaylistTest {
    private final Set<String> seen = new HashSet<>();
    private final Set<String> local = new HashSet<>();
    private final Playlist device = new Playlist(42, "Greg's Mix");

    private List<Playlist> refresh(Playlist... files) {
        return StaticPlaylist.pendingImports(List.of(files), local, seen, new HashSet<>());
    }

    @Test public void deletedImportStaysGoneAfterRefreshAndRestart() {
        assertEquals(1, refresh(device).size());
        assertTrue(refresh(device).isEmpty());
        local.clear();
        assertTrue(refresh().isEmpty());
        assertTrue(StaticPlaylist.pendingImports(List.of(device), new HashSet<>(),
                new HashSet<>(seen), new HashSet<>()).isEmpty());
        assertEquals(1, refresh(new Playlist(99, device.name)).size());
    }

    @Test public void existingPlaylistOnUpgradeIsNotRecreatedAfterDeletion() {
        local.add(device.name);
        assertTrue(refresh(device).isEmpty());
        local.clear();
        assertTrue(refresh(device).isEmpty());
    }

    @Test public void duplicateDeviceNamesCannotBringBackDeletedCopy() {
        Playlist duplicate = new Playlist(43, device.name);
        assertEquals(1, refresh(device, duplicate).size());
        local.clear();
        assertTrue(refresh(duplicate, device).isEmpty());
        assertEquals(1, refresh(new Playlist(44, "Another Mix")).size());
    }
}
