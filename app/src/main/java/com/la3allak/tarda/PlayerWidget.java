package com.la3allak.tarda;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;

/**
 * Home-screen player: the last surah or Riyad chapter, with previous / play-pause / next.
 * While the app plays, the buttons drive the page like the notification does. When nothing
 * is running, ▶ opens the app and continues from where the listener stopped.
 */
public class PlayerWidget extends AppWidgetProvider {

    static final String A_RESUME = "lq.RESUME";
    static final String A_GO = "lq.GO";
    static final String A_TASBEEH = "lq.TASBEEH", A_TASBEEH_RESET = "lq.TASBEEH_RESET";
    private static final String[] DHIKR = {"سبحان الله", "الحمد لله", "الله أكبر", "لا إله إلا الله", "أستغفر الله"};
    private static final int[][] GO = {
            {R.id.w_eg, 31}, {R.id.w_sa, 32}, {R.id.w_listen, 33}, {R.id.w_mushaf, 34},
            {R.id.w_morning, 35}, {R.id.w_evening, 36}, {R.id.w_sleep, 37}, {R.id.w_salah, 38}};
    private static final String[] WHERE = {"eg", "sa", "listen", "mushaf", "morning", "evening", "sleep", "salah"};
    private static final String PREFS = "lq_widget";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        render(c, m, ids);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) {
        render(c, m, new int[]{id});
    }

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (A_TASBEEH.equals(a) || A_TASBEEH_RESET.equals(a)) {
            SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            p.edit().putInt("tasbeeh", A_TASBEEH.equals(a) ? p.getInt("tasbeeh", 0) + 1 : 0).apply();
            refresh(c);
            return;
        }
        super.onReceive(c, i);
    }

    /** Called by the playback service whenever what is playing changes. */
    static void push(Context c, String state, String title, String artist, boolean next, boolean prev) {
        SharedPreferences.Editor e = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        e.putString("state", state);
        if (title != null && !title.isEmpty()) {
            e.putString("title", title);
            e.putString("artist", artist == null ? "" : artist);
        }
        e.putBoolean("next", next).putBoolean("prev", prev).apply();
        refresh(c);
    }

    static void refresh(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, PlayerWidget.class));
            if (ids != null && ids.length > 0) render(c, m, ids);
        } catch (Exception ignored) {}
    }

    private static void render(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) {
            int height = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            // A short widget keeps the one-line player; anything taller gets the full panel.
            m.updateAppWidget(id, build(c, height == 0 || height >= 200));
        }
    }

    static RemoteViews build(Context c, boolean full) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean live = PlaybackService.inst != null && MainActivity.web != null;
        String state = live ? p.getString("state", "none") : "none";
        boolean playing = "playing".equals(state);
        String title = p.getString("title", "");
        String artist = p.getString("artist", "");

        RemoteViews v = new RemoteViews(c.getPackageName(), full ? R.layout.widget_full : R.layout.widget_player);
        v.setTextViewText(R.id.w_title, title.isEmpty() ? c.getString(R.string.app_name) : title);
        String sub;
        if (playing) sub = artist;
        else if (live) sub = c.getString(R.string.w_paused);
        else sub = title.isEmpty() ? c.getString(R.string.w_desc) : c.getString(R.string.w_idle);
        v.setTextViewText(R.id.w_sub, sub);
        v.setImageViewResource(R.id.w_play, playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);

        PendingIntent open = activity(c, null, 20);
        v.setOnClickPendingIntent(R.id.w_icon, open);
        v.setOnClickPendingIntent(R.id.w_text, open);

        if (live) {
            v.setOnClickPendingIntent(R.id.w_play, service(c, PlaybackService.A_TOGGLE, 22));
            boolean nx = p.getBoolean("next", false), pv = p.getBoolean("prev", false);
            v.setViewVisibility(R.id.w_next, nx ? View.VISIBLE : View.GONE);
            v.setViewVisibility(R.id.w_prev, pv ? View.VISIBLE : View.GONE);
            v.setOnClickPendingIntent(R.id.w_next, service(c, PlaybackService.A_NEXT, 23));
            v.setOnClickPendingIntent(R.id.w_prev, service(c, PlaybackService.A_PREV, 24));
        } else {
            v.setOnClickPendingIntent(R.id.w_play, activity(c, A_RESUME, 21));
            v.setViewVisibility(R.id.w_next, View.GONE);
            v.setViewVisibility(R.id.w_prev, View.GONE);
        }
        if (full) {
            for (int k = 0; k < GO.length; k++) {
                Intent go = new Intent(c, MainActivity.class).setAction(A_GO).putExtra("go", WHERE[k])
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                v.setOnClickPendingIntent(GO[k][0], PendingIntent.getActivity(c, GO[k][1], go,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            }
            int n = p.getInt("tasbeeh", 0);
            v.setTextViewText(R.id.w_dhikr, DHIKR[(Math.max(n - 1, 0) / 33) % DHIKR.length]);
            v.setTextViewText(R.id.w_count, String.valueOf(n));
            v.setOnClickPendingIntent(R.id.w_tasbeeh, tap(c, A_TASBEEH, 41));
            v.setOnClickPendingIntent(R.id.w_reset, tap(c, A_TASBEEH_RESET, 42));
        }
        return v;
    }

    private static PendingIntent tap(Context c, String action, int code) {
        return PendingIntent.getBroadcast(c, code, new Intent(c, PlayerWidget.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent activity(Context c, String action, int code) {
        Intent i = new Intent(c, MainActivity.class);
        if (action != null) i.setAction(action);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent service(Context c, String action, int code) {
        Intent i = new Intent(c, PlaybackService.class).setAction(action);
        int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 26) return PendingIntent.getForegroundService(c, code, i, fl);
        return PendingIntent.getService(c, code, i, fl);
    }
}
