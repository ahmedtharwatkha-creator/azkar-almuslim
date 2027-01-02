package com.la3allak.tarda;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.Random;

/**
 * Adhkar in the notification bar: morning, evening and before sleep at chosen times, and a
 * short dhikr every N minutes inside a daily window. Works with the app closed.
 */
final class Dhikr {
    private Dhikr() {}

    static final String PREF = "lq_dhikr", A_FIRE = "lq.DHIKR_FIRE";
    // A new channel id: Android never raises the importance of a channel that already exists.
    private static final String CH = "adhkar_top";
    private static final String[] KEYS = {"morning", "evening", "sleep"};
    private static final String[] TITLES = {"☀️ أذكار الصباح", "🌙 أذكار المساء", "😴 أذكار قبل النوم"};
    private static final String[] BODIES = {"حان وقت أذكار الصباح. اضغط وابدأ", "حان وقت أذكار المساء. اضغط وابدأ",
            "حان وقت أذكار النوم. اختم يومك بالذكر"};
    private static final String[] LIST = {
            "سُبْحَانَ اللَّهِ", "الْحَمْدُ لِلَّهِ", "اللَّهُ أَكْبَرُ", "لَا إِلَهَ إِلَّا اللَّهُ", "أَسْتَغْفِرُ اللَّهَ",
            "سُبْحَانَ اللَّهِ وَبِحَمْدِهِ، سُبْحَانَ اللَّهِ الْعَظِيمِ",
            "اللَّهُمَّ صَلِّ وَسَلِّمْ عَلَى نَبِيِّنَا مُحَمَّدٍ", "لَا حَوْلَ وَلَا قُوَّةَ إِلَّا بِاللَّهِ"};

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static void configure(Context c, JSONObject o) {
        SharedPreferences.Editor e = prefs(c).edit().putBoolean("on", o.optBoolean("on"));
        for (String k : KEYS) {
            JSONObject x = o.optJSONObject(k);
            e.putInt(k, x != null && x.optBoolean("e") ? minutes(x.optString("t")) : -1);
        }
        JSONObject r = o.optJSONObject("rep");
        int every = r != null && r.optBoolean("e") ? Math.max(15, Math.min(720, r.optInt("int", 60))) : 0;
        int from = r != null ? Math.max(0, Math.min(23, r.optInt("from", 8))) : 8;
        int to = r != null ? Math.max(from + 1, Math.min(24, r.optInt("to", 22))) : 22;
        e.putInt("every", every).putInt("from", from).putInt("to", to).apply();
        schedule(c);
    }

    /** "HH:MM" to minutes after midnight, or -1. */
    private static int minutes(String t) {
        try {
            String[] p = t.split(":");
            int m = Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
            return m >= 0 && m < 1440 ? m : -1;
        } catch (Exception ex) {
            return -1;
        }
    }

    private static long at(long now, int day, int minute) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.add(Calendar.DAY_OF_MONTH, day);
        c.set(Calendar.HOUR_OF_DAY, minute / 60);
        c.set(Calendar.MINUTE, minute % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** {kind (0..2 fixed, 3 repeated), time} of the next notification after the given time, or null. */
    static long[] next(Context c, long after) {
        SharedPreferences sp = prefs(c);
        if (!sp.getBoolean("on", false)) return null;
        long[] best = null;
        for (int d = 0; d < 2; d++) {
            for (int i = 0; i < 3; i++) {
                int m = sp.getInt(KEYS[i], -1);
                if (m < 0) continue;
                long t = at(after, d, m);
                if (t > after && (best == null || t < best[1])) best = new long[]{i, t};
            }
            int every = sp.getInt("every", 0);
            if (every <= 0) continue;
            for (int m = sp.getInt("from", 8) * 60; m <= sp.getInt("to", 22) * 60 && m < 1440; m += every) {
                long t = at(after, d, m);
                if (t > after && (best == null || t < best[1])) best = new long[]{3, t};
            }
        }
        return best;
    }

    private static PendingIntent fireIntent(Context c, int kind, long at) {
        Intent i = new Intent(c, DhikrReceiver.class).setAction(A_FIRE).putExtra("k", kind).putExtra("at", at);
        return PendingIntent.getBroadcast(c, 51, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void schedule(Context c) {
        schedule(c, System.currentTimeMillis() + 1000);
    }

    static void schedule(Context c, long after) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(fireIntent(c, 0, 0));
        long[] n = next(c, after);
        if (n == null) {
            prefs(c).edit().remove("next").apply();
            return;
        }
        // Not an exact alarm on purpose: a few minutes do not matter here, and it saves battery.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n[1], fireIntent(c, (int) n[0], n[1]));
        prefs(c).edit().putLong("next", n[1]).apply();
    }

    static void show(Context c, int kind) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.deleteNotificationChannel("adhkar");
            // High importance: the notification drops down at the top of the screen.
            nm.createNotificationChannel(new NotificationChannel(CH, "الأذكار", NotificationManager.IMPORTANCE_HIGH));
        }
        boolean fixed = kind >= 0 && kind < 3;
        String title = fixed ? TITLES[kind] : "🤲 وقت الذكر";
        String body = fixed ? BODIES[kind] : LIST[new Random().nextInt(LIST.length)];
        Intent open = new Intent(c, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (fixed) open.setAction(PlayerWidget.A_GO).putExtra("go", KEYS[kind]);
        Notification n = new NotificationCompat.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setLargeIcon(android.graphics.BitmapFactory.decodeResource(c.getResources(), R.mipmap.ic_launcher))
                .setColor(0xFF22365F)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(PendingIntent.getActivity(c, 60 + (fixed ? kind : 3), open,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .build();
        try {
            // One notification that is replaced each time, so they do not pile up.
            nm.notify(fixed ? 20 + kind : 23, n);
        } catch (SecurityException ignored) {
        }
    }
}
