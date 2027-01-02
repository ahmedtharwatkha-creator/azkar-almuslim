package com.la3allak.tarda;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;
import java.util.TimeZone;

/**
 * The optional adhan (call to prayer). The page saves the settings here; the app then
 * works out the prayer times itself and sets an alarm for the next one, so the adhan
 * plays even when the app is closed. After each adhan (and after a restart) it sets the next.
 */
final class Adhan {
    private Adhan() {}

    static final String PREF = "lq_adhan";
    static final String A_FIRE = "lq.ADHAN_FIRE", A_STOP = "lq.ADHAN_STOP", A_TEST = "lq.ADHAN_TEST";
    static final String[] NAMES = {"الفجر", "الظهر", "العصر", "المغرب", "العشاء"};
    /** Only these recordings are played: the page's free (public domain) adhan files. */
    private static final String ALLOWED = "https://archive.org/download/adhan.notifications/";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** The page's own copy of the same recordings (preferred: archive.org can be unreachable). */
    static final String ALLOWED2 = "https://ahmedtharwatkha-creator.github.io/azkar-almuslim/adhan/";

    /** Prefers the page's own copy, keeps archive.org as the fallback. */
    static String pick(JSONObject o, String k2, String k) {
        String u = o.optString(k2);
        return okUrl(u) ? u : o.optString(k);
    }

    /** More muezzins the user can choose and download. */
    private static final String ALLOWED3 = "https://archive.org/download/Nida2at_Al_Ma2adhin_up-by-muslem/";

    static boolean okUrl(String u) {
        return u != null && (u.startsWith(ALLOWED) || u.startsWith(ALLOWED2) || u.startsWith(ALLOWED3)) && u.endsWith(".mp3") && !u.contains("..")
                && u.indexOf('?') < 0 && u.length() < 200;
    }

    // ------------------------------------------------------------ settings from the page

    static void configure(Context c, JSONObject o) {
        String url = pick(o, "url2", "url"), fajr = pick(o, "fajr2", "fajr");
        if (!okUrl(url)) url = "";
        if (!okUrl(fajr)) fajr = url;
        double lat = o.optDouble("lat", 24.7136), lng = o.optDouble("lng", 46.6753);
        if (Double.isNaN(lat) || Math.abs(lat) > 66) lat = 24.7136;
        if (Double.isNaN(lng) || Math.abs(lng) > 180) lng = 46.6753;
        int mask = 0;
        JSONArray p = o.optJSONArray("p");
        if (p != null) for (int i = 0; i < 5 && i < p.length(); i++) if (p.optInt(i) == 1) mask |= 1 << i;
        boolean on = o.optBoolean("on") && !url.isEmpty();
        prefs(c).edit()
                .putBoolean("on", on)
                .putFloat("lat", (float) lat)
                .putFloat("lng", (float) lng)
                .putInt("mask", mask)
                .putString("url", url)
                .putString("fajr", fajr)
                .putString("name", o.optString("name", ""))
                .putBoolean("alarm", !"media".equals(o.optString("st")))
                .putBoolean("silent", o.optBoolean("silent", true))
                .putBoolean("custom", o.optBoolean("custom") && customFile(c).exists())
                .apply();
        if (on) {
            fetch(c, url);
            if (!fajr.equals(url)) fetch(c, fajr);
        }
        schedule(c);
        report(c);
        PrayerWidget.refresh(c);
        Remind.schedule(c);
        if (on) MainActivity.askBatteryOnce();
    }

    // ------------------------------------------------------------ the recordings

    /** A muezzin recording the user picked from the phone. */
    static File customFile(Context c) {
        return new File(new File(c.getFilesDir(), "adhan"), "custom_voice");
    }

    static File fileFor(Context c, String url) {
        String name = url.substring(url.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_");
        return new File(new File(c.getFilesDir(), "adhan"), name);
    }

    /** Keeps a copy on the phone, so the adhan plays even without internet. */
    private static void fetch(Context c, String url) {
        final Context app = c.getApplicationContext();
        final File f = fileFor(app, url);
        if (f.exists() && f.length() > 50_000) return;
        new Thread(() -> {
            File dir = f.getParentFile();
            if (dir == null || (!dir.exists() && !dir.mkdirs())) return;
            File tmp = new File(dir, f.getName() + ".part");
            HttpURLConnection con = null;
            try {
                URL u = new URL(url);
                for (int hop = 0; hop < 5; hop++) {
                    con = (HttpURLConnection) u.openConnection();
                    con.setInstanceFollowRedirects(false);
                    con.setConnectTimeout(20_000);
                    con.setReadTimeout(30_000);
                    int code = con.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String loc = con.getHeaderField("Location");
                        con.disconnect();
                        if (loc == null) return;
                        u = new URL(u, loc);
                        if (!"https".equals(u.getProtocol())) return;
                        continue;
                    }
                    if (code != 200) return;
                    try (InputStream in = con.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                        byte[] buf = new byte[16384];
                        int n;
                        long total = 0;
                        while ((n = in.read(buf)) > 0) {
                            total += n;
                            if (total > 15L * 1024 * 1024) return;
                            out.write(buf, 0, n);
                        }
                    }
                    if (tmp.length() > 50_000 && tmp.renameTo(f)) report(app);
                    return;
                }
            } catch (Exception ignored) {
            } finally {
                if (con != null) con.disconnect();
                if (tmp.exists()) //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
            }
        }, "adhan-fetch").start();
    }

    static void download(Context c, String url) {
        if (!okUrl(url)) return;
        File f = fileFor(c, url);
        if (f.exists() && f.length() > 50_000) report(c);
        else fetch(c, url);
    }

    /** The file on the phone if it is there, otherwise the address to stream from. */
    static String source(Context c, int idx) {
        SharedPreferences sp = prefs(c);
        if (sp.getBoolean("custom", false) && customFile(c).exists()) return customFile(c).getAbsolutePath();
        String url = idx == 0 ? sp.getString("fajr", "") : sp.getString("url", "");
        if (url == null || url.isEmpty()) url = sp.getString("url", "");
        if (url == null || url.isEmpty()) return "";
        File f = fileFor(c, url);
        if (f.exists() && f.length() > 50_000) return f.getAbsolutePath();
        fetch(c, url);
        return url;
    }

    // ------------------------------------------------------------ prayer times

    /**
     * Same calculation as the page (approximate, Umm al-Qura style): Fajr at 18.5°,
     * Isha 90 minutes after Maghrib, Shafi'i Asr. Hours in local time.
     */
    static double[] times(Calendar day, double lat, double lng) {
        double tz = TimeZone.getDefault().getOffset(day.getTimeInMillis() + 12 * 3600_000L) / 3600_000.0;
        double R = Math.PI / 180;
        int y = day.get(Calendar.YEAR), m = day.get(Calendar.MONTH) + 1, dd = day.get(Calendar.DAY_OF_MONTH);
        if (m <= 2) { y--; m += 12; }
        double A = Math.floor(y / 100.0), B = 2 - A + Math.floor(A / 4);
        double jd = Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + dd + B - 1524.5;
        double D = jd + 0.5 - lng / 360 - 2451545.0;
        double g = fx(357.529 + 0.98560028 * D), q = fx(280.459 + 0.98564736 * D);
        double L = fx(q + 1.915 * Math.sin(g * R) + 0.020 * Math.sin(2 * g * R));
        double e = 23.439 - 0.00000036 * D;
        double RA = Math.atan2(Math.cos(e * R) * Math.sin(L * R), Math.cos(L * R)) / R / 15;
        RA = (RA + 24) % 24;
        double dec = Math.asin(Math.sin(e * R) * Math.sin(L * R)) / R;
        double eq = q / 15 - RA;
        if (eq > 12) eq -= 24;
        if (eq < -12) eq += 24;
        double noon = 12 + tz - lng / 15 - eq;
        double ss = noon + ha(0.833, lat, dec), fj = noon - ha(18.5, lat, dec);
        double aa = Math.atan(1 / (1 + Math.tan(Math.abs(lat - dec) * R))) / R;
        double c2 = (Math.sin(aa * R) - Math.sin(lat * R) * Math.sin(dec * R)) / (Math.cos(lat * R) * Math.cos(dec * R));
        c2 = Math.max(-1, Math.min(1, c2));
        double as = noon + Math.acos(c2) / R / 15;
        return new double[]{fj, noon + 0.02, as, ss + 0.02, ss + 1.5};
    }

    private static double fx(double x) { return x - 360 * Math.floor(x / 360); }

    private static double ha(double a, double lat, double dec) {
        double R = Math.PI / 180;
        double c = (-Math.sin(a * R) - Math.sin(lat * R) * Math.sin(dec * R)) / (Math.cos(lat * R) * Math.cos(dec * R));
        c = Math.max(-1, Math.min(1, c));
        return Math.acos(c) / R / 15;
    }

    /** {prayer index, time in ms} of the next enabled prayer after the given time, or null. */
    static long[] next(Context c, long after) {
        SharedPreferences sp = prefs(c);
        int mask = sp.getInt("mask", 0);
        if (mask == 0) return null;
        double lat = sp.getFloat("lat", 24.7136f), lng = sp.getFloat("lng", 46.6753f);
        for (int d = 0; d < 3; d++) {
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(after);
            cal.add(Calendar.DAY_OF_MONTH, d);
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            double[] t = times(cal, lat, lng);
            for (int i = 0; i < 5; i++) {
                if ((mask & (1 << i)) == 0) continue;
                long ms = cal.getTimeInMillis() + Math.round(t[i] * 3600_000.0);
                if (ms > after) return new long[]{i, ms};
            }
        }
        return null;
    }

    // ------------------------------------------------------------ the alarm

    private static PendingIntent fireIntent(Context c, int idx, long at) {
        Intent i = new Intent(c, AdhanReceiver.class).setAction(A_FIRE)
                .putExtra("i", idx).putExtra("at", at);
        return PendingIntent.getBroadcast(c, 31, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    static void schedule(Context c) {
        schedule(c, System.currentTimeMillis() + 1000);
    }

    static void schedule(Context c, long after) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(fireIntent(c, 0, 0));
        SharedPreferences sp = prefs(c);
        long[] n = sp.getBoolean("on", false) ? next(c, after) : null;
        if (n == null) {
            sp.edit().remove("next").remove("nextI").apply();
            return;
        }
        PendingIntent pi = fireIntent(c, (int) n[0], n[1]);
        try {
            // An "alarm clock" alarm is the one kind the system never holds back while the phone sleeps.
            if (canExact(c)) am.setAlarmClock(new AlarmManager.AlarmClockInfo(n[1], PendingIntent.getActivity(c, 32,
                    new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)), pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n[1], pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n[1], pi);
        }
        sp.edit().putLong("next", n[1]).putInt("nextI", (int) n[0]).apply();
    }

    // ------------------------------------------------------------ talking back to the page

    static void report(Context c) {
        if (MainActivity.web == null) return;
        try {
            SharedPreferences sp = prefs(c);
            JSONObject o = new JSONObject();
            o.put("on", sp.getBoolean("on", false));
            o.put("next", sp.getLong("next", 0));
            o.put("i", sp.getInt("nextI", -1));
            o.put("exact", canExact(c));
            o.put("notif", Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c,
                    Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED);
            o.put("playing", AdhanService.inst != null);
            o.put("pick", true);
            JSONArray have = new JSONArray();
            String[] files = new File(c.getFilesDir(), "adhan").list();
            if (files != null) for (String n : files) if (n.endsWith(".mp3")) have.put(n);
            o.put("have", have);
            o.put("custom", customFile(c).exists() ? sp.getString("customName", "صوت من موبايلك") : "");
            MainActivity.runJs("window.lqAdhanSt&&window.lqAdhanSt(" + o + ")");
        } catch (Exception ignored) {
        }
    }

    /** Opens the screen where the user lets the app ring on time ("Alarms & reminders"). */
    static void openExactSettings(Context c) {
        Intent i;
        if (Build.VERSION.SDK_INT >= 31 && !canExact(c)) {
            i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + c.getPackageName()));
        } else if (Build.VERSION.SDK_INT >= 26) {
            i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName());
        } else {
            i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.getPackageName()));
        }
        try {
            MainActivity.startSafe(c, i);
        } catch (Exception e) {
            try {
                MainActivity.startSafe(c, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + c.getPackageName())));
            } catch (Exception ignored) {
            }
        }
    }

    static void test(Context c, JSONObject o) {
        String url = pick(o, "url2", "url");
        if (o.optBoolean("custom") && customFile(c).exists()) url = customFile(c).getAbsolutePath();
        else if (!okUrl(url)) return;
        Intent i = new Intent(c, AdhanService.class).setAction(A_TEST).putExtra("url", url)
                .putExtra("alarm", !"media".equals(o.optString("st")))
                .putExtra("silent", o.optBoolean("silent", true));
        try {
            ContextCompat.startForegroundService(c, i);
        } catch (Exception ignored) {
        }
    }

    static void stop(Context c) {
        if (AdhanService.inst != null) AdhanService.inst.finish();
    }
}
