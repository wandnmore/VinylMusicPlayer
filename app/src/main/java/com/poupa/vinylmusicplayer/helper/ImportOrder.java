package com.poupa.vinylmusicplayer.helper;

import java.util.List;

public final class ImportOrder {
    private ImportOrder() {}

    // Null slots are source rows still waiting for a match. Anchor against
    // surviving tracks so edits outside this import are preserved.
    public static boolean assign(List<Long> playlist, List<Long> slots, int slot, long songId) {
        int rank = 0;
        for (int i = 0; i < slot; i++) if (slots.get(i) != null) rank++;
        Long previous = slots.get(slot);
        if (previous != null) {
            int target = locate(playlist, previous, rank);
            if (target < 0) return false;
            playlist.set(target, songId);
            return true;
        }
        int index = -1;
        for (int i = slot + 1; i < slots.size() && index < 0; i++) {
            Long next = slots.get(i);
            if (next != null) index = locate(playlist, next, rank);
        }
        if (index < 0) {
            for (int i = slot - 1; i >= 0; i--) {
                Long before = slots.get(i);
                if (before == null) continue;
                int at = locate(playlist, before, rank - 1);
                if (at >= 0) {
                    index = at + 1;
                    break;
                }
            }
        }
        playlist.add(index < 0 ? Math.min(rank, playlist.size()) : index, songId);
        return true;
    }

    private static int locate(List<Long> playlist, Long id, int expected) {
        if (expected >= 0 && expected < playlist.size() && id.equals(playlist.get(expected))) return expected;
        int first = playlist.indexOf(id);
        return first == playlist.lastIndexOf(id) ? first : -1;
    }
}
