package com.la3allak.tarda;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.icu.util.IslamicCalendar;
import android.icu.util.ULocale;
import android.os.Build;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Clock, both dates, the next prayer with a countdown, today's five prayers and the weather. */
public class PrayerWidget extends AppWidgetProvider {

    private static final String A_TICK = "lq.PRAYER_TICK";
    private static final String PREFS = "lq_prayer_widget";
    private static final String[] HIJRI = {"محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى",
            "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"};
    private static final int[] NAME = {R.id.p_n0, R.id.p_n1, R.id.p_n2, R.id.p_n3, R.id.p_n4, R.id.p_n5};
    private static final int[] TIME = {R.id.p_t0, R.id.p_t1, R.id.p_t2, R.id.p_t3, R.id.p_t4, R.id.p_t5};
    private static final String[] LABEL = {"الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"};

    @Override
    public void onReceive(Context c, Intent i) {
        if (A_TICK.equals(i.getAction())) {
            update(c);
        } else {
            super.onReceive(c, i);
        }
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        update(c);
    }

    /** Draws at once from what is saved, then refreshes the weather in the background. */
    private void update(Context c) {
        refresh(c);
        final Context app = c.getApplicationContext();
        SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (System.currentTimeMillis() - p.getLong("at", 0) < 25 * 60_000L) return;
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                city(app);
                weather(app);
                refresh(app);
            } finally {
                if (pr != null) pr.finish();
            }
        }).start();
    }

    private static void city(Context c) {
        SharedPreferences a = Adhan.prefs(c);
        try {
            java.util.List<android.location.Address> l = new android.location.Geocoder(c, new Locale("ar"))
                    .getFromLocation(a.getFloat("lat", 24.7136f), a.getFloat("lng", 46.6753f), 1);
            if (l == null || l.isEmpty()) return;
            android.location.Address x = l.get(0);
            String town = x.getLocality() != null ? x.getLocality() : x.getAdminArea();
            if (town == null) return;
            String country = x.getCountryName();
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("city", country == null ? town : town + " - " + country).apply();
        } catch (Exception ignored) {
        }
    }

    private static String arabicDigits(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) b.append(ch >= '0' && ch <= '9' ? (char) ('\u0660' + ch - '0') : ch);
        return b.toString();
    }

    private static void weather(Context c) {
        SharedPreferences a = Adhan.prefs(c);
        // One decimal (about 10 km) is enough for the weather.
        String url = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f&current=temperature_2m,weather_code",
                a.getFloat("lat", 24.7136f), a.getFloat("lng", 46.6753f));
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(4000);
            con.setReadTimeout(4000);
            if (con.getResponseCode() != 200) return;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = in.readLine()) != null && sb.length() < 20000) sb.append(line);
            }
            JSONObject cur = new JSONObject(sb.toString()).getJSONObject("current");
            int code = cur.getInt("weather_code");
            String icon = code == 0 ? "☀️" : code <= 3 ? "⛅" : code <= 48 ? "🌫️" : code <= 67 ? "🌧️"
                    : code <= 77 ? "❄️" : code <= 82 ? "🌦️" : "⛈️";
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("w", icon + " " + Math.round(cur.getDouble("temperature_2m")) + "°")
                    .putLong("at", System.currentTimeMillis()).apply();
        } catch (Exception ignored) {
        } finally {
            if (con != null) con.disconnect();
        }
    }

    static void refresh(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, PrayerWidget.class));
            if (ids != null && ids.length > 0) m.updateAppWidget(ids, build(c));
        } catch (Exception ignored) {}
    }

    static RemoteViews build(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_prayer);
        SharedPreferences a = Adhan.prefs(c);
        double lat = a.getFloat("lat", 24.7136f), lng = a.getFloat("lng", 46.6753f);
        long now = System.currentTimeMillis();
        Style.Look look = Style.look(c);
        v.setInt(R.id.p_root, "setBackgroundResource", look.bg);
        v.setInt(R.id.p_strip, "setBackgroundResource", look.strip);
        v.setTextColor(R.id.p_clock, look.text);
        v.setTextColor(R.id.p_hijri, look.text);
        v.setTextColor(R.id.p_greg, look.dim);
        v.setTextColor(R.id.p_city, look.dim);
        v.setTextColor(R.id.p_weather, look.text);
        v.setTextColor(R.id.p_next, look.dim);
        v.setTextColor(R.id.p_count, look.accent);
        int[][] parts = {{R.id.p_clock}, {R.id.p_hijri, R.id.p_greg}, {R.id.p_city}, {R.id.p_weather},
                {R.id.p_count, R.id.p_next}, {R.id.p_strip}};
        for (int i = 0; i < parts.length; i++) {
            for (int id : parts[i]) v.setViewVisibility(id, Style.show(c, Style.PARTS[i]) ? View.VISIBLE : View.GONE);
        }
        float size = Style.prefs(c).getFloat("size", 1f);
        int[] sized = {R.id.p_clock, R.id.p_hijri, R.id.p_greg, R.id.p_city, R.id.p_weather, R.id.p_next};
        int[] base = {19, 11, 10, 10, 12, 10};
        for (int i = 0; i < sized.length; i++) {
            v.setTextViewTextSize(sized[i], TypedValue.COMPLEX_UNIT_SP, base[i] * size);
        }
        // Six columns share the width, so the strip grows a little less.
        float narrow = Math.min(size, 1.25f);
        for (int i = 0; i < 6; i++) {
            v.setTextViewTextSize(NAME[i], TypedValue.COMPLEX_UNIT_SP, 11 * narrow);
            v.setTextViewTextSize(TIME[i], TypedValue.COMPLEX_UNIT_SP, 10 * narrow);
        }
        v.setTextColor(R.id.p_edit, look.dim);
        v.setOnClickPendingIntent(R.id.p_edit, PendingIntent.getActivity(c, 53, new Intent(c, WidgetEdit.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK), PendingIntent.FLAG_IMMUTABLE));
        Locale ar = new Locale("ar");

        String greg = new SimpleDateFormat("EEEE d MMMM yyyy", ar).format(new Date(now));
        String hijri = "";
        if (Build.VERSION.SDK_INT >= 24) {
            IslamicCalendar h = new IslamicCalendar(new ULocale("ar"));
            h.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
            h.setTimeInMillis(now);
            hijri = h.get(IslamicCalendar.DAY_OF_MONTH) + " " + HIJRI[h.get(IslamicCalendar.MONTH)] + " "
                    + h.get(IslamicCalendar.YEAR) + " هـ";
        }
        v.setTextViewText(R.id.p_hijri, "🌙 " + hijri);
        v.setTextViewText(R.id.p_greg, "📅 " + greg);
        v.setTextViewText(R.id.p_city, "📍 " + c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("city", a.contains("lat") ? "موقعك الحالي" : "الرياض"));
        v.setTextViewText(R.id.p_weather, c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("w", ""));

        int nextI = -1;
        long nextMs = 0;
        long[] today = new long[5];
        for (int d = 0; d < 2 && nextI < 0; d++) {
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_MONTH, d);
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            double[] t = Adhan.times(cal, lat, lng);
            for (int i = 0; i < 5; i++) {
                long ms = cal.getTimeInMillis() + Math.round(t[i] * 3600_000.0);
                if (d == 0) today[i] = ms;
                if (nextI < 0 && ms > now) {
                    nextI = i;
                    nextMs = ms;
                }
            }
        }
        SimpleDateFormat f = new SimpleDateFormat("h:mm", Locale.US);
        SimpleDateFormat half = new SimpleDateFormat("a", ar);
        // Sunrise mirrors sunset around noon (the calculation's +0.02 h adjustments cancel).
        long sunrise = 2 * today[1] - today[3] - 72_000L;
        long[] six = {today[0], sunrise, today[1], today[2], today[3], today[4]};
        int hi = nextI < 0 ? -1 : nextI == 0 ? 0 : nextI + 1;
        for (int i = 0; i < 6; i++) {
            Date d = new Date(six[i]);
            v.setTextViewText(NAME[i], LABEL[i]);
            v.setTextViewText(TIME[i], arabicDigits(f.format(d)) + " " + half.format(d));
            v.setTextColor(NAME[i], i == hi ? look.accent : look.dim);
            v.setTextColor(TIME[i], i == hi ? look.text : look.dim);
        }
        if (nextI >= 0) {
            v.setTextViewText(R.id.p_next, "باقي على " + Adhan.NAMES[nextI]);
            if (Build.VERSION.SDK_INT >= 24) v.setChronometerCountDown(R.id.p_count, true);
            // Stopping first makes the launcher start the ticking again on every redraw.
            v.setChronometer(R.id.p_count, SystemClock.elapsedRealtime() + (nextMs - now), null, false);
            v.setChronometer(R.id.p_count, SystemClock.elapsedRealtime() + (nextMs - now), null, true);
            // Move on to the following prayer once this one arrives.
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.set(AlarmManager.RTC, nextMs + 30_000L, PendingIntent.getBroadcast(c, 51,
                    new Intent(c, PrayerWidget.class).setAction(A_TICK),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        }
        v.setOnClickPendingIntent(R.id.p_root, PendingIntent.getActivity(c, 52, new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE));
        return v;
    }
}
