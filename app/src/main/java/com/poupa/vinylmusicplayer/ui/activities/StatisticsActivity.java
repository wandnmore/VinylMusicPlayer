package com.poupa.vinylmusicplayer.ui.activities;

import android.os.Bundle;
import android.widget.CheckBox;
import android.widget.EditText;
import com.poupa.vinylmusicplayer.helper.menu.ActionSheet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;

import com.google.android.material.tabs.TabLayout;
import com.poupa.vinylmusicplayer.R;
import com.poupa.vinylmusicplayer.databinding.ActivityStatisticsBinding;
import com.poupa.vinylmusicplayer.databinding.StatisticsHeaderBinding;
import com.poupa.vinylmusicplayer.databinding.StatisticsRowBinding;
import com.poupa.vinylmusicplayer.discog.Discography;
import com.poupa.vinylmusicplayer.glide.GlideApp;
import com.poupa.vinylmusicplayer.glide.VinylGlideExtension;
import com.poupa.vinylmusicplayer.model.Song;
import com.poupa.vinylmusicplayer.service.ListeningStats;
import com.poupa.vinylmusicplayer.ui.activities.base.AbsSlidingMusicPanelActivity;

import java.util.Calendar;
import java.util.Locale;

public class StatisticsActivity extends AbsSlidingMusicPanelActivity {
    private ActivityStatisticsBinding page;
    private StatisticsHeaderBinding header;
    private final Ranking adapter = new Ranking();
    private ListeningStats.Report report = new ListeningStats.Report();
    private long since;
    private int request;
    private final Runnable refresh = this::reload;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        page = ActivityStatisticsBinding.inflate(getLayoutInflater());
        attachPage(page.getRoot());
        setDrawUnderStatusbar();
        setStatusbarColorAuto();
        setNavigationbarColorAuto();
        setSupportActionBar(page.toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        page.toolbar.setNavigationOnClickListener(v -> onBackPressed());
        header = StatisticsHeaderBinding.inflate(getLayoutInflater(), page.ranking, false);
        page.ranking.addHeaderView(header.getRoot(), null, false);
        page.ranking.setAdapter(adapter);
        setup(header.period, state == null ? 3 : state.getInt("period"),
                R.string.week, R.string.month, R.string.year, R.string.stats_all);
        setup(header.category, state == null ? 0 : state.getInt("category"),
                R.string.songs, R.string.artists, R.string.albums);
        page.ranking.setOnItemClickListener((parent, view, position, id) -> {
            int index = position - page.ranking.getHeaderViewsCount();
            if (index >= 0 && index < adapter.getCount() && header.category.getSelectedTabPosition() == 0) {
                ListeningStats.history(this, adapter.getItem(index), since);
            }
        });
    }

    @Override public boolean onCreateOptionsMenu(android.view.Menu menu) {
        menu.add(R.string.stats_settings).setIcon(R.drawable.ic_settings_white_24dp)
                .setOnMenuItemClickListener(item -> {
                    showFilters();
                    return true;
                }).setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);
        return true;
    }

    private void showFilters() {
        var prefs = ListeningStats.filters(this);
        ActionSheet sheet = new ActionSheet(this, getString(R.string.stats_settings), null);
        int pad = sheet.dp(20);
        var label = sheet.text(getString(R.string.stats_minimum), 15, 0xffcccccc);
        label.setPadding(pad, pad, pad, 0);
        sheet.body.addView(label);
        EditText seconds = new EditText(this);
        seconds.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        seconds.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        seconds.setText(String.valueOf(prefs.getInt("seconds", 0)));
        seconds.setTextColor(0xffffffff);
        seconds.setSelectAllOnFocus(true);
        seconds.setContentDescription(label.getText());
        var margins = new android.widget.LinearLayout.LayoutParams(-1, -2);
        margins.setMargins(pad, 0, pad, 0);
        sheet.body.addView(seconds, margins);
        CheckBox include = new CheckBox(this);
        include.setText(R.string.stats_missing);
        include.setTextColor(0xffffffff);
        include.setChecked(prefs.getBoolean("include_missing", true));
        sheet.body.addView(include, margins);
        var hint = sheet.text(getString(R.string.stats_filter_hint), 14, 0xffb3b3b3);
        hint.setPadding(pad, pad, pad, 0);
        sheet.body.addView(hint);
        sheet.row(getString(R.string.stats_apply), 0, () -> {
            int value = seconds.length() == 0 ? 0 : Integer.parseInt(seconds.getText().toString());
            prefs.edit().putInt("seconds", value).putBoolean("include_missing", include.isChecked()).apply();
            reload();
        }).setTextColor(0xff1ed760);
        sheet.show();
    }

    private void setup(TabLayout tabs, int selected, int... labels) {
        for (int label : labels) tabs.addTab(tabs.newTab().setText(label));
        tabs.selectTab(tabs.getTabAt(selected));
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                report = new ListeningStats.Report();
                adapter.notifyDataSetChanged();
                reload();
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("period", header.period.getSelectedTabPosition());
        state.putInt("category", header.category.getSelectedTabPosition());
        super.onSaveInstanceState(state);
    }

    private long start() {
        Calendar clock = Calendar.getInstance();
        switch (header.period.getSelectedTabPosition()) {
            case 0: clock.add(Calendar.DAY_OF_YEAR, -7); break;
            case 1: clock.add(Calendar.MONTH, -1); break;
            case 2: clock.add(Calendar.YEAR, -1); break;
            default: return 0;
        }
        return clock.getTimeInMillis();
    }

    @Override protected void reload() {
        if (header == null) return;
        int ticket = ++request;
        since = start();
        ListeningStats.load(this, since, header.category.getSelectedTabPosition(), data -> {
            if (ticket != request) return;
            report = data;
            header.totalDuration.setText(duration(data.listened));
            header.totalPlays.setText(Integer.toString(data.plays));
            header.totalSkips.setText(Integer.toString(data.skips));
            header.noPlays.setVisibility(data.plays == 0 ? View.VISIBLE : View.GONE);
            adapter.notifyDataSetChanged();
            page.ranking.removeCallbacks(refresh);
            if (getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                page.ranking.postDelayed(refresh, 15000);
            }
        });
    }

    @Override protected void onPause() {
        request++;
        page.ranking.removeCallbacks(refresh);
        super.onPause();
    }

    @Override public void onPlayingMetaChanged() {
        super.onPlayingMetaChanged();
        reload();
    }

    private String duration(long millis) {
        long seconds = millis / 1000;
        if (seconds < 60) return seconds + "s";
        if (seconds < 3600) return String.format(Locale.getDefault(), "%dm %02ds", seconds / 60, seconds % 60);
        return String.format(Locale.getDefault(), "%dh %02dm", seconds / 3600, seconds / 60 % 60);
    }

    private class Ranking extends BaseAdapter {
        @Override public int getCount() { return report.ranking.size(); }
        @Override public ListeningStats.Entry getItem(int i) { return report.ranking.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View convert, ViewGroup parent) {
            StatisticsRowBinding row = convert == null
                    ? StatisticsRowBinding.inflate(getLayoutInflater(), parent, false)
                    : StatisticsRowBinding.bind(convert);
            ListeningStats.Entry entry = getItem(i);
            row.rank.setText(Integer.toString(i + 1));
            row.title.setText(entry.title);
            row.subtitle.setText(entry.subtitle.isEmpty()
                    ? getString(R.string.stats_skips) + " " + entry.skips : entry.subtitle);
            row.count.setText(getResources().getQuantityString(R.plurals.stats_count, entry.plays, entry.plays));
            row.duration.setText(duration(entry.listened));
            Song song = Discography.getInstance().getSong(entry.track);
            if (song.id != Song.EMPTY_SONG.id) {
                GlideApp.with(row.art).load(VinylGlideExtension.getSongModel(song)).songOptions(song).into(row.art);
            } else {
                GlideApp.with(row.art).clear(row.art);
                row.art.setImageResource(R.drawable.default_album_art);
            }
            return row.getRoot();
        }
    }
}
