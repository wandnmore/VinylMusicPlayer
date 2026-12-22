package com.poupa.vinylmusicplayer.service;

import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.util.Log;

import androidx.annotation.RequiresApi;

final class CrossfadeOutput {
    private CrossfadeOutput() {}

    @RequiresApi(Build.VERSION_CODES.M)
    static void configure(MediaPlayer player) {
        if (!"Google".equalsIgnoreCase(Build.MANUFACTURER) || !"caiman".equals(Build.DEVICE)) return;

        // Pixel 9 Pro compressed offload evicts the outgoing MP3 when the next one starts.
        // NuPlayer checks for exactly 1.0 at startup. The next float selects PCM mixing
        // and rounds to normal speed in the mixer (difference under 0.5 ms per hour).
        try {
            player.setPlaybackParams(new PlaybackParams().setSpeed(Math.nextUp(1f)));
        } catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException error) {
            Log.w(MultiPlayer.TAG, "Mixer selection unavailable, using default playback", error);
        }
    }
}
