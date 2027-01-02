package com.la3allak.tarda;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

/** Optional: a quiet ongoing notification that keeps the app alive in the background. */
public class KeepService extends Service {
    private static final String CH = "keep", PREF = "lq_keep";

    static void set(Context c, boolean on) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply();
        if (on) start(c);
        else c.stopService(new Intent(c, KeepService.class));
    }

    static void start(Context c) {
        if (!c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("on", false)) return;
        try {
            ContextCompat.startForegroundService(c, new Intent(c, KeepService.class));
        } catch (Exception ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "التشغيل في الخلفية", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
        Notification n = new NotificationCompat.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("لعلّك ترضى شغّال في الخلفية")
                .setContentIntent(PendingIntent.getActivity(this, 70,
                        new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setColor(0xFF22365F)
                .setOngoing(true)
                .setShowWhen(false)
                .setSilent(true)
                .build();
        try {
            ServiceCompat.startForeground(this, 40, n,
                    Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0);
        } catch (Exception e) {
            stopSelf();
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /** Starts it again after a restart of the phone or an update of the app. */
    public static class Boot extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent intent) {
            start(c);
        }
    }
}
