package com.poupa.vinylmusicplayer.helper.menu;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.view.menu.MenuBuilder;
import androidx.appcompat.widget.ActionMenuView;
import androidx.appcompat.widget.Toolbar;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.glide.GlideApp;
import com.poupa.vinylmusicplayer.glide.VinylGlideExtension;
import com.poupa.vinylmusicplayer.model.Song;

import java.util.function.Supplier;

public final class ActionSheet {
    private final Context context;
    private final BottomSheetDialog dialog;
    public final LinearLayout body;
    static final int GREEN = 0xff1ed760;

    public int dp(int value) { return Math.round(context.getResources().getDisplayMetrics().density * value); }

    public ActionSheet(Context context, CharSequence title, Song song) {
        this.context = context;
        dialog = new BottomSheetDialog(context, R.style.BottomSheetDialog_Rounded);
        NestedScrollView scroll = new NestedScrollView(context);
        body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(10), 0, dp(24));
        scroll.addView(body);
        dialog.setContentView(scroll);
        dialog.getBehavior().setMaxHeight((int)(context.getResources().getDisplayMetrics().heightPixels * .86));
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        View panel = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff303030, 0xff191919});
        float r = dp(24);
        bg.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        panel.setBackground(bg);
        View handle = new View(context);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(0xff999999);
        pill.setCornerRadius(dp(3));
        handle.setBackground(pill);
        LinearLayout.LayoutParams grip = new LinearLayout.LayoutParams(dp(38), dp(4));
        grip.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(handle, grip);

        LinearLayout heading = new LinearLayout(context);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(20),dp(18),dp(20),dp(18));
        if (song != null) {
            ImageView image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            heading.addView(image, dp(54), dp(54));
            GlideApp.with(context).load(VinylGlideExtension.getSongModel(song)).songOptions(song).into(image);
        }
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        if (song != null) labels.setPadding(dp(16),0,0,0);
        TextView label = text(title, song == null ? 21 : 18, Color.WHITE);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(label);
        if (song != null) {
            TextView subtitle = text(TextUtils.join(", ", song.getArtistNames()), 14, 0xffc4c4c4);
            subtitle.setSingleLine();
            subtitle.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(subtitle);
        }
        heading.addView(labels);
        body.addView(heading);
        View divider = new View(context);
        divider.setBackgroundColor(0x24ffffff);
        body.addView(divider, -1, 1);
    }

    public TextView text(CharSequence label, int size, int color) {
        TextView v = new TextView(context);
        v.setText(label);
        v.setTextColor(color);
        v.setTextSize(size);
        return v;
    }

    public TextView row(CharSequence label, int icon, Runnable action) {
        TextView v = text(label, 16, 0xfffafafa);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setMinHeight(dp(54));
        v.setPadding(dp(22), dp(9), dp(22), dp(9));
        if (icon != 0) {
            var drawable = androidx.appcompat.content.res.AppCompatResources.getDrawable(context, icon).mutate();
            drawable.setBounds(0, 0, dp(24), dp(24));
            androidx.core.graphics.drawable.DrawableCompat.setTint(drawable, 0xffcdcdcd);
            v.setCompoundDrawablesRelative(drawable, null, null, null);
            v.setCompoundDrawablePadding(dp(20));
        }
        v.setBackgroundResource(android.R.drawable.list_selector_background);
        v.setOnClickListener(clicked -> { dialog.dismiss(); action.run(); });
        body.addView(v);
        return v;
    }

    public void show() { dialog.show(); }
    public void close() { dialog.dismiss(); }

    // Keep the existing menu callbacks, including dynamic entries without a resource ID.
    @SuppressLint("RestrictedApi")
    public static void menu(Context c, Menu menu, CharSequence title, Song song, boolean overflow) {
        ActionSheet sheet = new ActionSheet(c, title, song);
        for (int i = 0; i < menu.size(); i++) {
            MenuItem item = menu.getItem(i);
            if (!item.isVisible()) continue;
            if (overflow && menu instanceof MenuBuilder builder && !builder.getNonActionItems().contains(item)) continue;
            TextView row = sheet.row(item.getTitle(), icon(item.getItemId()), () -> {
                if (item.hasSubMenu()) menu(c, item.getSubMenu(), item.getTitle(), null, false);
                else if (menu instanceof MenuBuilder builder) builder.performItemAction(item, 0);
                else menu.performIdentifierAction(item.getItemId(), 0);
            });
            row.setEnabled(item.isEnabled());
            if (!item.isEnabled()) row.setAlpha(.45f);
            if (item.isChecked()) row.setTextColor(GREEN);
            if (item.hasSubMenu()) row.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.ic_settings_white_24dp, 0, R.drawable.ic_keyboard_arrow_right_white_24dp, 0);
        }
        sheet.show();
    }

    public static void attach(Toolbar toolbar, Supplier<Song> current) {
        if (toolbar.getTag(R.id.sheet_installed) != null) return;
        toolbar.setTag(R.id.sheet_installed, true);
        toolbar.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            for (int i = 0; i < toolbar.getChildCount(); i++) {
                if (!(toolbar.getChildAt(i) instanceof ActionMenuView actions)) continue;
                for (int j = 0; j < actions.getChildCount(); j++) {
                    View button = actions.getChildAt(j);
                    if (!(button.getLayoutParams() instanceof ActionMenuView.LayoutParams params)
                            || !params.isOverflowButton) continue;
                    button.setOnClickListener(clicked -> {
                        Song song = current == null ? null : current.get();
                        CharSequence title = song != null ? song.getTitle() : toolbar.getTitle();
                        if (TextUtils.isEmpty(title)) title = v.getContext().getString(R.string.more_options_sheet);
                        menu(v.getContext(), toolbar.getMenu(), title, song, true);
                    });
                }
            }
        });
        toolbar.requestLayout();
    }

    private static int icon(int id) {
        if (id == R.id.action_sleep_timer) return R.drawable.ic_timer_white_24dp;
        if (id == R.id.action_playback_range) return R.drawable.ic_access_time_white_24dp;
        if (id == R.id.action_album_accent) return R.drawable.ic_album_palette;
        if (id == R.id.action_album_art) return R.drawable.ic_album_white_24dp;
        if (id == R.id.action_play_next) return R.drawable.ic_redo_white_24dp;
        if (id == R.id.action_add_to_current_playing) return R.drawable.ic_queue_music_white_24dp;
        if (id == R.id.action_add_to_playlist || id == R.id.action_new_playlist) return R.drawable.ic_playlist_add_white_24dp;
        if (id == R.id.action_go_to_album) return R.drawable.ic_library_music_white_24dp;
        if (id == R.id.action_go_to_artist) return R.drawable.ic_person_white_24dp;
        if (id == R.id.action_tag_editor) return R.drawable.ic_file_music_white_24dp;
        if (id == R.id.select_lyrics) return R.drawable.ic_comment_text_outline_white_24dp;
        if (id == R.id.action_share) return R.drawable.ic_send_white_24dp;
        if (id == R.id.action_details) return R.drawable.ic_info_outline_white_24dp;
        if (id == R.id.action_save_playing_queue) return R.drawable.ic_save_white_24dp;
        if (id == R.id.action_clear_playing_queue || id == R.id.action_remove_from_playlist) return R.drawable.ic_close_white_24dp;
        if (id == R.id.action_delete_from_device || id == R.id.action_delete_playlist) return R.drawable.ic_delete_white_24dp;
        if (id == R.id.action_play) return R.drawable.ic_play_arrow_white_24dp;
        if (id == R.id.action_shuffle_playlist || id == R.id.action_shuffle_all) return R.drawable.ic_shuffle_white_24dp;
        if (id == R.id.action_set_as_ringtone) return R.drawable.ic_music_note_white_24dp;
        if (id == R.id.action_import_playlist) return R.drawable.ic_folder_white_24dp;
        return R.drawable.ic_settings_white_24dp;
    }
}
