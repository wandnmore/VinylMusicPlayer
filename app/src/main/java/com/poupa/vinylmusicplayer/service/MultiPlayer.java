package com.poupa.vinylmusicplayer.service;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.poupa.vinylmusicplayer.App;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.service.playback.Playback;
import com.poupa.vinylmusicplayer.util.OopsHandler;
import com.poupa.vinylmusicplayer.util.PreferenceUtil;
import com.poupa.vinylmusicplayer.util.SafeToast;

/**
 * @author Andrew Neal, Karim Abou Zeid (kabouzeid)
 */
public class MultiPlayer implements Playback, MediaPlayer.OnErrorListener, MediaPlayer.OnCompletionListener {
    public static final String TAG = MultiPlayer.class.getSimpleName();

    private MediaPlayer mCurrentMediaPlayer = new MediaPlayer();
    private MediaPlayer mNextMediaPlayer;
    private boolean linkedNext;
    private NativeCrossfade nativeFade;
    private MediaPlayer outgoing;
    private int overlapMs;
    private PlaybackRange currentRange = PlaybackRange.FULL;
    private PlaybackRange nextRange = PlaybackRange.FULL;
    private int tailEnd;

    int playbackEnd() { return currentRange.until(duration()); }

    void updateRange(String path) {
        currentRange = PlaybackRange.read(context, path, duration());
        int now = position();
        if (now < currentRange.start || now >= playbackEnd()) seek(currentRange.start);
    }

    private static void seekPlayer(MediaPlayer player, int time) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) player.seekTo(time, MediaPlayer.SEEK_CLOSEST);
        else player.seekTo(time);
    }

    boolean finishAtCutoff(int position) {
        if (currentRange.end == 0 || position < currentRange.end) return false;
        endFade();
        mCurrentMediaPlayer.pause();
        if (mNextMediaPlayer == null) seekPlayer(mCurrentMediaPlayer, currentRange.start);
        completeCurrent();
        return true;
    }

    private void promoteNext() {
        mCurrentMediaPlayer = mNextMediaPlayer;
        mNextMediaPlayer = null;
        currentRange = nextRange;
    }

    private float baseVolume = 1f;
    private float tailVolume;
    private float fadeProgress = 1f;

    boolean fading() { return outgoing != null; }

    private void closeShapers() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nativeFade != null) {
            nativeFade.close();
            nativeFade = null;
        }
    }

    private void endFade() {
        if (outgoing == null) return;
        // Closing a shaper restores full gain, so silence the tail first.
        outgoing.setVolume(0f, 0f);
        closeShapers();
        outgoing.release();
        outgoing = null;
        fadeProgress = 1f;
        setVolume(baseVolume);
    }

    // Only the playback handler promotes a crossfade player. Gapless chaining
    // is mutually exclusive with manual overlap.
    boolean advanceFade(int requestedMs) {
        if (outgoing != null) {
            fadeProgress = Math.max(0f, Math.min(1f, (position() - currentRange.start) / (float) overlapMs));
            if (fadeProgress >= 1 || requestedMs == 0 || !outgoing.isPlaying()
                    || (tailEnd > 0 && outgoing.getCurrentPosition() >= tailEnd)) endFade();
            else if (nativeFade == null) setVolume(baseVolume);
            return false;
        }
        if (requestedMs == 0 || linkedNext || mNextMediaPlayer == null || !isPlaying()) return false;
        int remaining = playbackEnd() - position();
        int limit = FadeEnvelope.overlap(requestedMs, currentRange.length(duration()),
                nextRange.length(mNextMediaPlayer.getDuration()));
        if (remaining > limit || remaining < 50) return false;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                nativeFade = new NativeCrossfade(mCurrentMediaPlayer, mNextMediaPlayer, remaining);
            } catch (RuntimeException failure) {
                Log.w(TAG, "Using software crossfade", failure);
            }
        }
        try {
            float startVolume = nativeFade == null ? 0f : baseVolume;
            mNextMediaPlayer.setVolume(startVolume, startVolume);
            mNextMediaPlayer.start();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nativeFade != null) {
                try {
                    nativeFade.play();
                } catch (RuntimeException failure) {
                    mNextMediaPlayer.setVolume(0f, 0f);
                    closeShapers();
                    Log.w(TAG, "Using software crossfade", failure);
                }
            }
        } catch (IllegalStateException failure) {
            closeShapers();
            Log.w(TAG, "Could not start incoming track", failure);
            setNextDataSource(null);
            return false;
        }
        outgoing = mCurrentMediaPlayer;
        outgoing.setOnCompletionListener(null);
        tailVolume = baseVolume;
        tailEnd = currentRange.end;
        promoteNext();
        overlapMs = remaining;
        fadeProgress = 0f;
        return true;
    }

    @Nullable
    private DynamicsProcessing mDynamicsProcessing;

    private final Context context;
    @Nullable
    private Playback.PlaybackCallbacks callbacks;

    private boolean mIsInitialized = false;

    private float duckingFactor = 1;
    private float replaygain = Float.NaN;

    /**
     * Constructor of <code>MultiPlayer</code>
     */
    public MultiPlayer(final Context context) {
        this.context = context;
        mCurrentMediaPlayer.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK);
    }

    /**
     * @param path The path of the file, or the http/rtsp URL of the stream
     *             you want to play
     * @return True if the <code>player</code> has been prepared and is
     * ready to play, false otherwise
     */
    @Override
    public boolean setDataSource(@NonNull final String path) {
        endFade();
        mIsInitialized = false;
        mIsInitialized = setDataSourceImpl(mCurrentMediaPlayer, path);
        if (mIsInitialized) {
            setNextDataSource(null);
        }
        return mIsInitialized;
    }

    /**
     * @param player The {@link MediaPlayer} to use
     * @param path   The path of the file, or the http/rtsp URL of the stream
     *               you want to play
     * @return True if the <code>player</code> has been prepared and is
     * ready to play, false otherwise
     */
    private boolean setDataSourceImpl(@NonNull final MediaPlayer player, @NonNull final String path) {
        if (context == null) {
            return false;
        }
        try {
            player.reset();
            player.setOnPreparedListener(null);
            if (path.startsWith("content://")) {
                player.setDataSource(context, Uri.parse(path));
            } else {
                player.setDataSource(path);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                player.setAudioAttributes(MusicService.PLAYBACK_ATTRIBUTE);
            } else {
                player.setAudioStreamType(AudioManager.STREAM_MUSIC);
            }
            // Apply this before prepare() to both tracks, including preloaded tracks.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    && PreferenceUtil.getInstance().crossfadeMs() > 0) {
                CrossfadeOutput.configure(player);
            }
            player.prepare();
            PlaybackRange range = PlaybackRange.read(context, path, player.getDuration());
            if (player == mCurrentMediaPlayer) currentRange = range;
            else nextRange = range;
            if (range.start > 0) seekPlayer(player, range.start);
        } catch (Exception e) {
            return false;
        }
        player.setOnCompletionListener(this);
        player.setOnErrorListener(this);
        final Intent intent = new Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
        intent.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, getAudioSessionId());
        intent.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.getPackageName());
        intent.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC);
        context.sendBroadcast(intent);
        return true;
    }

    /**
     * Set the MediaPlayer to start when this MediaPlayer finishes playback.
     *
     * @param path The path of the file, or the http/rtsp URL of the stream
     *             you want to play
     */
    @Override
    public void setNextDataSource(@Nullable final String path) {
        if (context == null) {
            return;
        }
        if (linkedNext) {
            try {
                mCurrentMediaPlayer.setNextMediaPlayer(null);
            } catch (IllegalArgumentException | IllegalStateException ignored) {
                // A reset already disconnected the gapless player.
            }
            linkedNext = false;
        }
        if (mNextMediaPlayer != null) {
            mNextMediaPlayer.release();
            mNextMediaPlayer = null;
        }
        if (path == null) {
            return;
        }
        if (PreferenceUtil.getInstance().gaplessPlayback() || PreferenceUtil.getInstance().crossfadeMs() > 0) {
            mNextMediaPlayer = new MediaPlayer();
            mNextMediaPlayer.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK);
            mNextMediaPlayer.setAudioSessionId(getAudioSessionId());
            if (setDataSourceImpl(mNextMediaPlayer, path)) {
                try {
                    if (PreferenceUtil.getInstance().crossfadeMs() == 0 && currentRange.end == 0 && nextRange.start == 0) {
                        mCurrentMediaPlayer.setNextMediaPlayer(mNextMediaPlayer);
                        linkedNext = true;
                    }
                } catch (@NonNull IllegalArgumentException | IllegalStateException e) {
                    Log.e(TAG, "setNextDataSource: setNextMediaPlayer()", e);
                    if (mNextMediaPlayer != null) {
                        mNextMediaPlayer.release();
                        mNextMediaPlayer = null;
                    }
                }
            } else {
                if (mNextMediaPlayer != null) {
                    mNextMediaPlayer.release();
                    mNextMediaPlayer = null;
                }
            }
        }
    }

    /**
     * Sets the callbacks
     *
     * @param callbacks The callbacks to use
     */
    @Override
    public void setCallbacks(@Nullable Playback.PlaybackCallbacks callbacks) {
        this.callbacks = callbacks;
    }

    /**
     * @return True if the player is ready to go, false otherwise
     */
    @Override
    public boolean isInitialized() {
        return mIsInitialized;
    }

    /**
     * Starts or resumes playback.
     */
    @Override
    public void start() {
        try {
            mCurrentMediaPlayer.start();
            if (outgoing != null) outgoing.start();
        } catch (IllegalStateException e) {
            e.printStackTrace();
        }
    }

    /**
     * Resets the MediaPlayer to its uninitialized state.
     */
    @Override
    public void stop() {
        endFade();
        mCurrentMediaPlayer.reset();
        mIsInitialized = false;
    }

    /**
     * Releases resources associated with this MediaPlayer object.
     */
    @Override
    public void release() {
        stop();
        mCurrentMediaPlayer.release();
        if (mNextMediaPlayer != null) {
            mNextMediaPlayer.release();
        }
        if (mDynamicsProcessing != null) {
            mDynamicsProcessing.release();
            mDynamicsProcessing = null;
        }
    }

    /**
     * Pauses playback. Call start() to resume.
     */
    @Override
    public void pause() {
        try {
            mCurrentMediaPlayer.pause();
            if (outgoing != null && outgoing.isPlaying()) outgoing.pause();
        } catch (IllegalStateException e) {
            e.printStackTrace();
        }
    }

    /**
     * Checks whether the MultiPlayer is playing.
     */
    @Override
    public boolean isPlaying() {
        return mIsInitialized && mCurrentMediaPlayer.isPlaying();
    }

    /**
     * Gets the duration of the file.
     *
     * @return The duration in milliseconds
     */
    @Override
    public int duration() {
        if (!mIsInitialized) {
            return -1;
        }
        try {
            return mCurrentMediaPlayer.getDuration();
        } catch (IllegalStateException e) {
            e.printStackTrace();
            return -1;
        }
    }

    /**
     * Gets the current playback position.
     *
     * @return The current position in milliseconds
     */
    @Override
    public int position() {
        if (!mIsInitialized) {
            return -1;
        }
        try {
            return mCurrentMediaPlayer.getCurrentPosition();
        } catch (IllegalStateException e) {
            e.printStackTrace();
            return -1;
        }
    }

    /**
     * Gets the current playback position.
     *
     * @param whereto The offset in milliseconds from the start to seek to
     */
    @Override
    public void seek(final int whereto) {
        try {
            endFade();
            seekPlayer(mCurrentMediaPlayer, currentRange.clamp(whereto, duration()));
        } catch (IllegalStateException e) {
            e.printStackTrace();
        }
    }

    private void setVolume(final float vol) {
        try {
            baseVolume = vol;
            float gain = nativeFade == null ? vol * FadeEnvelope.gain(fadeProgress) : vol;
            mCurrentMediaPlayer.setVolume(gain, gain);
            if (outgoing != null) {
                float tail = nativeFade == null ? tailVolume * FadeEnvelope.gain(1f - fadeProgress) : tailVolume;
                outgoing.setVolume(tail, tail);
            }
        } catch (final IllegalStateException e) {
            OopsHandler.collectStackTrace(e);
        }
    }

    /**
     * Sets the audio session ID.
     *
     * @param sessionId The audio session ID
     */
    @Override
    public boolean setAudioSessionId(final int sessionId) {
        try {
            mCurrentMediaPlayer.setAudioSessionId(sessionId);
            return true;
        } catch (@NonNull IllegalArgumentException | IllegalStateException e) {
            e.printStackTrace();
            return false;
        }
    }

    /**
     * Returns the audio session ID.
     *
     * @return The current audio session ID.
     */
    @Override
    public int getAudioSessionId() {
        return mCurrentMediaPlayer.getAudioSessionId();
    }

    /**
     * Set the replay gain to be applied immediately. It should match the tags of the current song.
     *
     * @param replaygain gain in dB, or NaN for no replay gain (equivalent to 0dB)
     */
    @Override
    public void setReplayGain(float replaygain) {
        this.replaygain = replaygain;
        updateVolume();
    }

    /**
     * Set the ducking factor to be applied immediately.
     *
     * @param duckingFactor gain as a linear factor, between 0.0 and 1.0.
     */
    @Override
    public void setDuckingFactor(float duckingFactor) {
        this.duckingFactor = duckingFactor;
        updateVolume();
    }

    @RequiresApi(api = Build.VERSION_CODES.P)
    private void applyReplayGainOnDynamicsProcessing() {
        if (Float.isNaN(replaygain)) {
            if (mDynamicsProcessing != null) {
                mDynamicsProcessing.release();
                mDynamicsProcessing = null;
            }
        } else {
            if (mDynamicsProcessing == null) {
                mDynamicsProcessing = new DynamicsProcessing(mCurrentMediaPlayer.getAudioSessionId());
                mDynamicsProcessing.setEnabled(true);
            }

            // setInputGainAllChannelsTo uses a dB scale
            mDynamicsProcessing.setInputGainAllChannelsTo(replaygain);
        }
    }

    private void updateVolume() {
        float volume = 1.0f;

        if (!Float.isNaN(replaygain)) {
            // setVolume uses a linear scale
            float rgResult = ((float) Math.pow(10.0, (replaygain / 20.0)));
            volume = Math.max(0.0F, Math.min(1.0F, rgResult));
        }

        if (App.DYNAMICS_PROCESSING_AVAILABLE) {
            try {
                applyReplayGainOnDynamicsProcessing();

                // DynamicsProcessing is in charge of replay gain, revert volume to 100%
                volume = 1.0f;
            } catch (final RuntimeException error) {
                // This can happen with:
                // - UnsupportedOperationException: an external equalizer is in use
                // - RuntimeException: AudioEffect: set/get parameter error
                // Fallback to volume modification in this case
                OopsHandler.collectStackTrace(error);
                //SafeToast.show(App.getStaticContext(), "Could not apply replay gain using DynamicsProcessing");
            }
        }

        volume *= duckingFactor;

        setVolume(volume);
    }

    @Override
    public boolean onError(final MediaPlayer mp, final int what, final int extra) {
        synchronized (context) {
            if (mp == outgoing) { endFade(); return true; }
            if (mp == mNextMediaPlayer) { setNextDataSource(null); return true; }
            if (mp != mCurrentMediaPlayer) return true;
            endFade();
            return handleCurrentError();
        }
    }

    private boolean handleCurrentError() {
        if (context != null) {
            SafeToast.show(context, context.getResources().getString(R.string.unplayable_file));
        }
        mIsInitialized = false;
        mCurrentMediaPlayer.release();
        if (mNextMediaPlayer != null) {
            promoteNext();
            mIsInitialized = true;
            if (callbacks != null) {
                callbacks.onTrackWentToNext();
            }
        } else {
            mCurrentMediaPlayer = new MediaPlayer();
            mCurrentMediaPlayer.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK);
        }
        return true;
    }

    @Override
    public void onCompletion(final MediaPlayer mp) {
        synchronized (context) {
            if (mp != mCurrentMediaPlayer) return;
            endFade();
            completeCurrent();
        }
    }

    private void completeCurrent() {
        // A very late seek or delayed timer may miss the overlap window.
        if (mNextMediaPlayer != null && !linkedNext) {
            try {
                mNextMediaPlayer.setVolume(baseVolume, baseVolume);
                mNextMediaPlayer.start();
            } catch (IllegalStateException error) {
                setNextDataSource(null);
            }
        }
        linkedNext = false;
        if (mNextMediaPlayer != null) {
            mIsInitialized = false;
            mCurrentMediaPlayer.release();
            promoteNext();
            mIsInitialized = true;
            if (callbacks != null)
                callbacks.onTrackWentToNext();
        } else {
            if (callbacks != null)
                callbacks.onTrackEnded();
        }
    }
}
