package com.poupa.vinylmusicplayer.helper;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.poupa.vinylmusicplayer.R;
import java.util.List;

final class LibrarySheet extends BottomSheetDialog {
    final LinearLayout body;
    final ListView list;
    final TextView subtitle;

    int dp(int value) {
        return Math.round(getContext().getResources().getDisplayMetrics().density * value);
    }

    LibrarySheet(Activity activity, String title) {
        super(activity, R.style.BottomSheetDialog_Rounded);
        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(12), 0, dp(12));
        GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff303030, 0xff161616});
        float r = dp(24);
        surface.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        body.setBackground(surface);
        View handle = new View(activity);
        handle.setBackgroundColor(0xff999999);
        LinearLayout.LayoutParams grip = new LinearLayout.LayoutParams(dp(36), dp(3));
        grip.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(handle, grip);
        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setTextSize(22);
        heading.setTextColor(Color.WHITE);
        heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        heading.setPadding(dp(20),dp(18),dp(20),dp(8));
        body.addView(heading);
        subtitle = new TextView(activity);
        subtitle.setTextColor(0xffbcbcbc);
        subtitle.setPadding(dp(20),0,dp(20),dp(12));
        body.addView(subtitle);
        list = new ListView(activity);
        list.setDivider(null);
        list.setNestedScrollingEnabled(true);
        body.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(body, new ViewGroup.LayoutParams(-1,
                (int)(activity.getResources().getDisplayMetrics().heightPixels * .82)));
        findViewById(com.google.android.material.R.id.design_bottom_sheet).setBackgroundColor(Color.TRANSPARENT);
        getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    abstract static class Rows<T> extends ArrayAdapter<T> {
        Rows(Activity activity, List<T> rows) { super(activity, 0, rows); }
        abstract String title(T item);
        abstract String detail(T item);
        int color(T item) { return Color.WHITE; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            LinearLayout box = (LinearLayout) recycled;
            if (box == null) {
                box = new LinearLayout(getContext());
                box.setOrientation(LinearLayout.VERTICAL);
                float d = getContext().getResources().getDisplayMetrics().density;
                int x = Math.round(20*d), y = Math.round(12*d);
                box.setPadding(x,y,x,y);
                TextView name = new TextView(getContext());
                name.setTextSize(16);
                name.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
                box.addView(name);
                TextView info = new TextView(getContext());
                info.setTextColor(0xffbcbcbc);
                info.setPadding(0, Math.round(4*d), 0, 0);
                box.addView(info);
            }
            T item = getItem(position);
            TextView name = (TextView) box.getChildAt(0);
            name.setText(title(item));
            name.setTextColor(color(item));
            ((TextView) box.getChildAt(1)).setText(detail(item));
            box.setBackgroundColor(isEnabled(position) ? Color.TRANSPARENT : 0x22ffffff);
            return box;
        }
    }
}
