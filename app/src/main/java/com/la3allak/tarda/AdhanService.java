package com.la3allak.tarda;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.media.AudioAttributesCompat;
import androidx.media.AudioFocusRequestCompat;
import androidx.media.AudioManagerCompat;

/** Plays the adhan once, with a notification that has a stop button. */
public class AdhanService extends Service {

    static AdhanService inst;

    private static final String CH = "adhan";
    private static final int NOTIF_ID = 9;
    private static final long MAX_MS = 7 * 60_000L;

    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaPlayer mp;
    private PowerManager.WakeLock wl;
    private AudioManager am;
    private AudioFocusRequestCompat focus;
    private String title = "";
    private StopGestures gestures;
    private boolean evenSilent = true;
    private int oldVolume = -1;
    private int volumeStream;

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lq:adhan");
        wl.setReferenceCounted(false);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, getString(R.string.adhan_channel), NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(null, null);
            ch.setShowBadge(false);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent != null ? intent.getAction() : null;
        if (Adhan.A_STOP.equals(a)) {
            startFg(); // required right after a start, even when stopping
            finish();
            return START_NOT_STICKY;
        }
        String src;
        boolean alarm;
        if (Adhan.A_TEST.equals(a)) {
            src = intent.getStringExtra("url");
            alarm = intent.getBooleanExtra("alarm", true);
            evenSilent = intent.getBooleanExtra("silent", true);
            title = getString(R.string.adhan_test);
        } else {
            int idx = intent != null ? intent.getIntExtra("i", 1) : 1;
            if (idx < 0 || idx > 4) idx = 1;
            src = Adhan.source(this, idx);
            alarm = Adhan.prefs(this).getBoolean("alarm", true);
            evenSilent = Adhan.prefs(this).getBoolean("silent", true);
            title = getString(R.string.adhan_now, Adhan.NAMES[idx]);
        }
        startFg();
        if (src == null || src.isEmpty()) {
            finish();
            return START_NOT_STICKY;
        }
        // The user asked to respect silent mode: keep the notification, without sound.
        if (!evenSilent && am != null && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) {
            h.postDelayed(this::finish, 60_000L);
            return START_NOT_STICKY;
        }
        // A silent phone often has the alarm volume at zero; raise it for the adhan only.
        restoreVolume();
        if (evenSilent && am != null) {
            int stream = alarm ? AudioManager.STREAM_ALARM : AudioManager.STREAM_MUSIC;
            try {
                int now = am.getStreamVolume(stream);
                if (now == 0) {
                    am.setStreamVolume(stream, Math.max(1, am.getStreamMaxVolume(stream) * 6 / 10), 0);
                    oldVolume = now;
                    volumeStream = stream;
                }
            } catch (Exception ignored) {
            }
        }
        play(src, alarm);
        Adhan.report(this);
        return START_NOT_STICKY;
    }

    private void startFg() {
        Notification n = buildNotification();
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, n,
                    Build.VERSION.SDK_INT >= 29 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK : 0);
        } catch (Exception e) {
            try {
                ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIF_ID, n);
            } catch (Exception ignored) {
            }
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        PendingIntent openPi = PendingIntent.getActivity(this, 40, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stopPi = PendingIntent.getService(this, 41,
                new Intent(this, AdhanService.class).setAction(Adhan.A_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title.isEmpty() ? getString(R.string.app_name) : title)
                .setContentText(getString(R.string.adhan_text))
                .setContentIntent(openPi)
                .setDeleteIntent(stopPi)
                .addAction(0, getString(R.string.adhan_stop), stopPi)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build();
    }

    private void play(String src, boolean alarm) {
        releasePlayer();
        try {
            wl.acquire(MAX_MS + 30_000L);
        } catch (Exception ignored) {
        }
        int usage = alarm ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_MEDIA;
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
        // Pause the Quran (if it is playing) for the adhan; it continues by itself afterwards.
        if (am != null) {
            focus = new AudioFocusRequestCompat.Builder(AudioManagerCompat.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(new AudioAttributesCompat.Builder()
                            .setUsage(alarm ? AudioAttributesCompat.USAGE_ALARM : AudioAttributesCompat.USAGE_MEDIA)
                            .setContentType(AudioAttributesCompat.CONTENT_TYPE_SPEECH).build())
                    .setOnAudioFocusChangeListener(change -> {
                        if (change < 0 && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) finish();
                    }, h)
                    .build();
            AudioManagerCompat.requestAudioFocus(am, focus);
        }
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(attrs);
            mp.setDataSource(src);
            mp.setOnPreparedListener(MediaPlayer::start);
            mp.setOnCompletionListener(m -> finish());
            mp.setOnErrorListener((m, w, e) -> {
                finish();
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            finish();
            return;
        }
        h.postDelayed(this::finish, MAX_MS);
        gestures = new StopGestures(this, () -> h.post(this::finish));
        gestures.start();
    }

    private void releasePlayer() {
        if (gestures != null) {
            gestures.release();
            gestures = null;
        }
        if (mp != null) {
            try {
                mp.stop();
            } catch (Exception ignored) {
            }
            try {
                mp.release();
            } catch (Exception ignored) {
            }
            mp = null;
        }
    }

    private void restoreVolume() {
        if (oldVolume < 0 || am == null) return;
        try {
            am.setStreamVolume(volumeStream, oldVolume, 0);
        } catch (Exception ignored) {
        }
        oldVolume = -1;
    }

    /** Stops the adhan and removes the notification. */
    void finish() {
        h.removeCallbacksAndMessages(null);
        releasePlayer();
        restoreVolume();
        if (am != null && focus != null) {
            AudioManagerCompat.abandonAudioFocusRequest(am, focus);
            focus = null;
        }
        try {
            if (wl.isHeld()) wl.release();
        } catch (Exception ignored) {
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        releasePlayer();
        restoreVolume();
        if (am != null && focus != null) AudioManagerCompat.abandonAudioFocusRequest(am, focus);
        try {
            if (wl != null && wl.isHeld()) wl.release();
        } catch (Exception ignored) {
        }
        if (inst == this) inst = null;
        Adhan.report(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
