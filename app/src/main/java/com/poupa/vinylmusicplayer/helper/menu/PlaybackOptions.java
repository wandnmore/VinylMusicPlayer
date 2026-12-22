package com.poupa.vinylmusicplayer.helper.menu;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.fragment.app.FragmentActivity;

import com.poupa.vinylmusicplayer.R;
import android.widget.CheckBox;
import com.poupa.vinylmusicplayer.helper.MusicPlayerRemote;
import com.poupa.vinylmusicplayer.helper.PendingIntentCompat;
import com.poupa.vinylmusicplayer.model.Song;
import com.poupa.vinylmusicplayer.service.MusicService;
import com.poupa.vinylmusicplayer.service.PlaybackRange;
import com.poupa.vinylmusicplayer.util.MusicUtil;
import com.poupa.vinylmusicplayer.util.PreferenceUtil;

public final class PlaybackOptions {
    private PlaybackOptions() {}

    public static void artwork(FragmentActivity activity, Song song) {
        if (!(activity instanceof com.poupa.vinylmusicplayer.ui.activities.base.AbsThemeActivity host)) return;
        long albumId = song.albumId;
        ActionSheet sheet = new ActionSheet(activity, song.albumName, song);
        sheet.row(activity.getString(R.string.art_pick), R.drawable.ic_album_white_24dp,
                () -> host.chooseArtwork(albumId));
        java.io.File file = com.poupa.vinylmusicplayer.util.AlbumArtwork.file(albumId);
        if (file.exists()) {
            sheet.row(activity.getString(R.string.art_reset), R.drawable.ic_redo_white_24dp,
                    () -> com.poupa.vinylmusicplayer.util.AlbumArtwork.changed(activity, albumId, file.delete()));
        }
        sheet.show();
    }

    private static PendingIntent timer(Context c, String action, int flags) {
        return PendingIntentCompat.getService(c, 0, new Intent(c, MusicService.class).setAction(action), flags);
    }

    private static void cancel(Context c) {
        for (String action : new String[]{MusicService.ACTION_PENDING_QUIT, MusicService.ACTION_QUIT}) {
            PendingIntent previous = timer(c, action, PendingIntent.FLAG_NO_CREATE);
            if (previous != null) {
                ((AlarmManager)c.getSystemService(Context.ALARM_SERVICE)).cancel(previous);
                previous.cancel();
            }
        }
        PreferenceUtil.getInstance().setNextSleepTimerElapsedRealtime(0);
        if (MusicPlayerRemote.musicService != null) MusicPlayerRemote.musicService.finishAfterSong(false);
    }

    public static void sleep(FragmentActivity activity) {
        ActionSheet sheet = new ActionSheet(activity, activity.getString(R.string.action_sleep_timer), null);
        long left = PreferenceUtil.getInstance().getNextSleepTimerElapsedRealTime() - SystemClock.elapsedRealtime();
        boolean pending = MusicPlayerRemote.musicService != null && MusicPlayerRemote.musicService.pendingQuit;
        if (pending || (left > 0 && (timer(activity, MusicService.ACTION_QUIT, PendingIntent.FLAG_NO_CREATE) != null
                || timer(activity, MusicService.ACTION_PENDING_QUIT, PendingIntent.FLAG_NO_CREATE) != null))) {
            String remaining = pending ? activity.getString(R.string.sleep_after_track) : MusicUtil.getReadableDurationString(left);
            sheet.row(activity.getString(R.string.cancel_current_timer) + " · " + remaining,
                    R.drawable.ic_close_white_24dp, () -> cancel(activity)).setTextColor(ActionSheet.GREEN);
        }
        for (int minutes : new int[]{5, 10, 15, 30, 45, 60}) {
            sheet.row(activity.getString(R.string.timer_minutes_label, minutes), R.drawable.ic_timer_white_24dp, () ->
                    schedule(activity, minutes, false));
        }
        sheet.row(activity.getString(R.string.sleep_after_track), R.drawable.ic_skip_next_white_24dp, () -> {
            cancel(activity);
            if (MusicPlayerRemote.musicService != null) MusicPlayerRemote.musicService.finishAfterSong(true);
        });
        sheet.row(activity.getString(R.string.custom_sleep_duration), R.drawable.ic_access_time_white_24dp,
                () -> customTimer(activity));
        sheet.show();
    }

    private static void schedule(FragmentActivity activity, int minutes, boolean finish) {
        cancel(activity);
        long deadline = SystemClock.elapsedRealtime() + minutes * 60000L;
        PreferenceUtil.getInstance().setNextSleepTimerElapsedRealtime(deadline);
        String action = finish ? MusicService.ACTION_PENDING_QUIT : MusicService.ACTION_QUIT;
        ((AlarmManager) activity.getSystemService(Context.ALARM_SERVICE)).set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline,
                timer(activity, action, PendingIntent.FLAG_CANCEL_CURRENT));
        Toast.makeText(activity, activity.getString(R.string.sleep_timer_set, minutes), Toast.LENGTH_SHORT).show();
    }

    private static void customTimer(FragmentActivity activity) {
        ActionSheet sheet = new ActionSheet(activity, activity.getString(R.string.custom_sleep_duration), null);
        LinearLayout fields = new LinearLayout(activity);
        fields.setPadding(sheet.dp(14), sheet.dp(16), sheet.dp(14), sheet.dp(10));
        sheet.body.addView(fields);
        EditText minutes = field(sheet, fields, R.string.timer_duration, 0, "1-1440");
        CheckBox finish = new CheckBox(activity);
        finish.setText(R.string.finish_current_music_sleep_timer);
        finish.setTextColor(Color.WHITE);
        finish.setChecked(PreferenceUtil.getInstance().getSleepTimerFinishMusic());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.leftMargin = sheet.dp(16);
        sheet.body.addView(finish, params);
        TextView set = sheet.row(activity.getString(R.string.action_set), 0, () -> {});
        set.setGravity(Gravity.CENTER);
        set.setTextColor(ActionSheet.GREEN);
        set.setOnClickListener(v -> {
            int value = number(minutes);
            if (value < 1 || value > 1440) {
                minutes.setError(activity.getString(R.string.timer_invalid));
                return;
            }
            PreferenceUtil.getInstance().setSleepTimerFinishMusic(finish.isChecked());
            schedule(activity, value, finish.isChecked());
            sheet.close();
        });
        sheet.show();
    }

    private static EditText field(ActionSheet sheet, LinearLayout fields, int label, int value, String hint) {
        LinearLayout box = new LinearLayout(fields.getContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(sheet.dp(6),0,sheet.dp(6),0);
        box.addView(sheet.text(fields.getContext().getString(label), 14, 0xffcccccc));
        EditText input = new EditText(fields.getContext());
        input.setContentDescription(fields.getContext().getString(label));
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0xffaaaaaa);
        input.setHint(hint);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        input.setSingleLine();
        if (value > 0) input.setText(String.valueOf(value / 1000));
        box.addView(input);
        fields.addView(box, new LinearLayout.LayoutParams(0, -2, 1));
        return input;
    }

    private static int number(EditText input) {
        String value = input.getText().toString();
        return value.isEmpty() ? 0 : Integer.parseInt(value);
    }

    public static void range(FragmentActivity activity, Song song) {
        String uri = MusicUtil.getSongFileUri(song.id).toString();
        PlaybackRange saved = PlaybackRange.read(activity, uri, song.duration);
        ActionSheet sheet = new ActionSheet(activity, song.getTitle(), song);
        TextView help = sheet.text(activity.getString(R.string.range_help,
                MusicUtil.getReadableDurationString(song.duration)), 15, 0xffdddddd);
        help.setPadding(sheet.dp(20),sheet.dp(16),sheet.dp(20),sheet.dp(16));
        sheet.body.addView(help);
        LinearLayout fields = new LinearLayout(activity);
        fields.setPadding(sheet.dp(14),0,sheet.dp(14),sheet.dp(10));
        sheet.body.addView(fields);
        EditText start = field(sheet, fields, R.string.range_start, saved.start, "0");
        EditText end = field(sheet, fields, R.string.range_end, saved.end, activity.getString(R.string.full_length));
        TextView save = sheet.row(activity.getString(R.string.range_save), 0, () -> {});
        save.setGravity(Gravity.CENTER);
        save.setTextColor(ActionSheet.GREEN);
        save.setOnClickListener(v -> {
            PlaybackRange next = new PlaybackRange(number(start) * 1000, number(end) * 1000);
            if (!next.valid(song.duration) || (next.end == 0 && end.length() != 0)) {
                end.setError(activity.getString(R.string.invalid_range));
                return;
            }
            next.save(activity, uri);
            if (MusicPlayerRemote.musicService != null) MusicPlayerRemote.musicService.refreshPlaybackRange(song.id);
            sheet.close();
        });
        sheet.row(activity.getString(R.string.range_reset), 0, () -> {
            new PlaybackRange(0, 0).save(activity, uri);
            if (MusicPlayerRemote.musicService != null) MusicPlayerRemote.musicService.refreshPlaybackRange(song.id);
        }).setGravity(Gravity.CENTER);
        sheet.show();
    }
}
