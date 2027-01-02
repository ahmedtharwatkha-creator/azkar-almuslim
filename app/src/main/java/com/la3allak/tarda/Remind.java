package com.la3allak.tarda;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** A notification a few minutes before each prayer, switched on from inside the app. */
public class Remind extends BroadcastReceiver {

    private static final String A_FIRE = "lq.PRE_FIRE";
    private static final String CH = "pre_prayer";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("lq_pre", Context.MODE_PRIVATE);
    }

    static void configure(Context c, JSONObject o) {
        int min = Math.max(1, Math.min(60, o.optInt("min", 10)));
        prefs(c).edit().putBoolean("on", o.optBoolean("on")).putInt("min", min).apply();
        // The page's own location, for someone who never set up the muezzin.
        double lat = o.optDouble("lat"), lng = o.optDouble("lng");
        if (!Double.isNaN(lat) && !Double.isNaN(lng) && Math.abs(lat) <= 66 && Math.abs(lng) <= 180) {
            Adhan.prefs(c).edit().putFloat("lat", (float) lat).putFloat("lng", (float) lng).apply();
            PrayerWidget.refresh(c);
        }
        schedule(c);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (A_FIRE.equals(i.getAction())) {
            show(c, i.getIntExtra("i", 0), i.getLongExtra("at", 0));
            schedule(c, i.getLongExtra("at", System.currentTimeMillis()) + 60_000L);
        } else {
            schedule(c);
        }
    }

    static void schedule(Context c) {
        schedule(c, System.currentTimeMillis());
    }

    /** Sets the alarm for the first prayer after "after" whose reminder time is still ahead. */
    private static void schedule(Context c, long after) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(fire(c, 0, 0));
        SharedPreferences sp = prefs(c);
        if (!sp.getBoolean("on", false)) return;
        long lead = sp.getInt("min", 10) * 60_000L, now = System.currentTimeMillis();
        SharedPreferences a = Adhan.prefs(c);
        double lat = a.getFloat("lat", 24.7136f), lng = a.getFloat("lng", 46.6753f);
        for (int d = 0; d < 3; d++) {
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_MONTH, d);
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            double[] t = Adhan.times(cal, lat, lng);
            for (int i = 0; i < 5; i++) {
                long at = cal.getTimeInMillis() + Math.round(t[i] * 3600_000.0);
                if (at <= after || at - lead <= now) continue;
                PendingIntent pi = fire(c, i, at);
                try {
                    if (Adhan.canExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at - lead, pi);
                    else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at - lead, pi);
                } catch (SecurityException e) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at - lead, pi);
                }
                return;
            }
        }
    }

    private static PendingIntent fire(Context c, int idx, long at) {
        Intent i = new Intent(c, Remind.class).setAction(A_FIRE).putExtra("i", idx).putExtra("at", at);
        return PendingIntent.getBroadcast(c, 81, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void show(Context c, int idx, long at) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        long left = at - System.currentTimeMillis();
        // A reminder that arrives after the prayer started is of no use.
        if (nm == null || left <= 0 || idx < 0 || idx >= 5) return;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CH, "تذكير قبل الصلاة", NotificationManager.IMPORTANCE_HIGH));
        }
        String body = "يبدأ وقت " + Adhan.NAMES[idx] + " في "
                + new SimpleDateFormat("h:mm a", new Locale("ar")).format(new Date(at));
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setLargeIcon(Art.icon(c))
                .setColor(0xFF22365F)
                .setContentTitle("🤲 تذكير")
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(PendingIntent.getActivity(c, 82, new Intent(c, MainActivity.class)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))
                .setTimeoutAfter(left)
                .setAutoCancel(true);
        if (Build.VERSION.SDK_INT >= 24) {
            b.setWhen(at).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true);
        }
        Notification n = b.build();
        try {
            nm.notify(40, n);
        } catch (SecurityException ignored) {
        }
    }
}
