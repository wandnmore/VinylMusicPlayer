package com.poupa.vinylmusicplayer.helper.menu;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.palette.graphics.Palette;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.poupa.vinylmusicplayer.App;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.glide.VinylGlideExtension;
import com.poupa.vinylmusicplayer.model.Song;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;

public final class AlbumAccent {
    private static final MutableLiveData<Long> updates = new MutableLiveData<>();
    private final FragmentActivity host;
    private final ActionSheet sheet;
    private final long album;
    private final View preview;
    private final EditText hex;
    private final SeekBar[] bars = new SeekBar[3];
    private final float[] hsv = new float[3];
    private boolean syncing;
    private boolean chosen;
    private int colour;

    private static SharedPreferences prefs() {
        return App.getStaticContext().getSharedPreferences("album_accents", 0);
    }

    public static int resolve(long album, int automatic) {
        return prefs().getInt(Long.toString(album), automatic);
    }

    public static LiveData<Long> changes() { return updates; }

    private void save(boolean automatic) {
        var edit = prefs().edit();
        if (automatic) edit.remove(Long.toString(album));
        else edit.putInt(Long.toString(album), colour);
        edit.apply();
        updates.setValue(album);
    }

    public static void show(FragmentActivity host, Song song) {
        if (song.id == Song.EMPTY_SONG.id) {
            Toast.makeText(host, R.string.accent_no_track, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlbumAccent(host, song);
    }

    private AlbumAccent(FragmentActivity activity, Song song) {
        host = activity;
        album = song.albumId;
        sheet = new ActionSheet(host, song.albumName, song);
        TextView heading = label(R.string.art_swatches);
        LinearLayout samples = new LinearLayout(host);
        samples.setPadding(sheet.dp(14), 0, sheet.dp(14), 0);
        sheet.body.addView(samples);
        heading.setVisibility(View.GONE);
        label(R.string.custom_accent);
        LinearLayout line = new LinearLayout(host);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(sheet.dp(20), 0, sheet.dp(20), 0);
        sheet.body.addView(line);
        preview = new View(host);
        line.addView(preview, new LinearLayout.LayoutParams(0, sheet.dp(44), 1));
        hex = new EditText(host);
        hex.setSingleLine();
        hex.setTextColor(Color.WHITE);
        hex.setTextSize(17);
        hex.setSelectAllOnFocus(true);
        hex.setContentDescription(host.getString(R.string.accent_hex));
        hex.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setGravity(Gravity.CENTER);
        line.addView(hex, sheet.dp(120), -2);
        hex.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable value) {
                if (syncing) return;
                chosen = true;
                if (valid()) setColour(Color.parseColor("#" + digits()), false);
            }
        });
        int[] names = {R.string.accent_hue, R.string.accent_saturation, R.string.accent_brightness};
        for (int i = 0; i < bars.length; i++) {
            label(names[i]);
            SeekBar bar = bars[i] = new SeekBar(host);
            bar.setContentDescription(host.getString(names[i]));
            bar.setMax(i == 0 ? 359 : 100);
            bar.setPadding(sheet.dp(24), 0, sheet.dp(24), 0);
            sheet.body.addView(bar, -1, sheet.dp(40));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onStartTrackingTouch(SeekBar s) {}
                public void onStopTrackingTouch(SeekBar s) {}
                public void onProgressChanged(SeekBar s, int value, boolean fromUser) {
                    if (!fromUser || syncing) return;
                    chosen = true;
                    hsv[0] = bars[0].getProgress();
                    hsv[1] = bars[1].getProgress() / 100f;
                    hsv[2] = bars[2].getProgress() / 100f;
                    render(Color.HSVToColor(hsv), true);
                }
            });
        }
        chosen = prefs().contains(Long.toString(album));
        setColour(resolve(album, 0xff1ed760), true);
        TextView apply = sheet.row(host.getString(R.string.apply_accent), 0, () -> {});
        apply.setGravity(Gravity.CENTER);
        apply.setTextColor(ActionSheet.GREEN);
        apply.setOnClickListener(v -> {
            if (!valid()) {
                hex.setError(host.getString(R.string.accent_invalid));
                return;
            }
            save(false);
            sheet.close();
        });
        sheet.row(host.getString(R.string.automatic_accent), 0, () -> save(true)).setGravity(Gravity.CENTER);
        sheet.show();
        Glide.with(host).asBitmap().disallowHardwareConfig()
                .signature(VinylGlideExtension.createSignature(song))
                .load(VinylGlideExtension.getSongModel(song)).into(new CustomTarget<Bitmap>(160, 160) {
                    @Override public void onLoadCleared(Drawable placeholder) {}
                    @Override public void onResourceReady(Bitmap image, Transition<? super Bitmap> transition) {
                        Palette palette = Palette.from(image).clearFilters().maximumColorCount(12).generate();
                        var colours = new ArrayList<>(palette.getSwatches());
                        colours.sort(Comparator.comparingInt(Palette.Swatch::getPopulation).reversed());
                        if (!chosen && !colours.isEmpty()) setColour(colours.get(0).getRgb(), true);
                        for (var swatch : colours) {
                            if (samples.getChildCount() == 6) break;
                            int rgb = swatch.getRgb();
                            boolean similar = false;
                            for (int i = 0; i < samples.getChildCount(); i++) {
                                int other = (int) samples.getChildAt(i).getTag();
                                if (Math.abs(Color.red(rgb) - Color.red(other)) + Math.abs(Color.green(rgb) - Color.green(other))
                                        + Math.abs(Color.blue(rgb) - Color.blue(other)) < 45) similar = true;
                            }
                            if (similar) continue;
                            heading.setVisibility(View.VISIBLE);
                            View sample = new View(host);
                            sample.setTag(rgb);
                            sample.setContentDescription(format(rgb));
                            sample.setBackground(tile(rgb));
                            sample.setOnClickListener(v -> {
                                chosen = true;
                                setColour(rgb, true);
                            });
                            var params = new LinearLayout.LayoutParams(0, sheet.dp(46), 1);
                            params.setMargins(sheet.dp(4), 0, sheet.dp(4), 0);
                            samples.addView(sample, params);
                        }
                    }
                });
    }

    private TextView label(int name) {
        TextView text = sheet.text(host.getString(name), 14, 0xffdddddd);
        text.setPadding(sheet.dp(20), sheet.dp(10), 0, sheet.dp(6));
        sheet.body.addView(text);
        return text;
    }

    private GradientDrawable tile(int colour) {
        GradientDrawable tile = new GradientDrawable();
        tile.setColor(colour);
        tile.setCornerRadius(sheet.dp(10));
        tile.setStroke(sheet.dp(1), 0x55ffffff);
        return tile;
    }

    private String digits() { return hex.getText().toString().trim().replaceFirst("^#", ""); }
    private boolean valid() { return digits().matches("[0-9A-Fa-f]{6}"); }
    private String format(int rgb) { return String.format(Locale.ROOT, "#%06X", rgb & 0xffffff); }

    private void setColour(int rgb, boolean updateText) {
        Color.colorToHSV(rgb, hsv);
        bars[0].setProgress(Math.round(hsv[0]));
        bars[1].setProgress(Math.round(hsv[1] * 100));
        bars[2].setProgress(Math.round(hsv[2] * 100));
        render(rgb, updateText);
    }

    private void render(int rgb, boolean updateText) {
        colour = rgb;
        preview.setBackground(tile(rgb));
        if (updateText) {
            syncing = true;
            hex.setText(format(rgb));
            syncing = false;
        }
    }
}
