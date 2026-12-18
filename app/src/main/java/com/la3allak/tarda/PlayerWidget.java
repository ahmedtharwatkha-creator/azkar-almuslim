package com.la3allak.tarda;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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
    private static final String PREFS = "lq_widget";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        render(c, m, ids);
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
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean live = PlaybackService.inst != null && MainActivity.web != null;
        String state = live ? p.getString("state", "none") : "none";
        boolean playing = "playing".equals(state);
        String title = p.getString("title", "");
        String artist = p.getString("artist", "");

        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_player);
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
        m.updateAppWidget(ids, v);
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
