package com.la3allak.tarda;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.media.AudioAttributesCompat;
import androidx.media.AudioFocusRequestCompat;
import androidx.media.AudioManagerCompat;

import org.json.JSONObject;

/**
 * Keeps the app alive while the page plays Quran audio: a media notification with
 * lock-screen controls, a CPU and Wi-Fi lock so the next surah loads with the screen off,
 * and pause on calls or when headphones are unplugged.
 */
public class PlaybackService extends Service {

    static PlaybackService inst;
    private static JSONObject pending;

    private static final String CH = "playback";
    private static final int NOTIF_ID = 7;
    static final String A_TOGGLE = "lq.TOGGLE", A_NEXT = "lq.NEXT", A_PREV = "lq.PREV", A_STOP = "lq.STOP";
    private static final long KEEP_LOCKS_AFTER_PAUSE = 90_000L;
    private static final long STOP_AFTER_PAUSE = 20 * 60_000L;

    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaSessionCompat session;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;
    private AudioManager am;
    private AudioFocusRequestCompat focusReq;
    private boolean haveFocus, resumeOnGain, noisyRegistered;
    private boolean waitingForOther;
    private long otherSince, quietSince;
    private Bitmap art;

    private String state = "none", title = "", artist = "", album = "";
    private boolean resumeAfterRec;
    private boolean hasNext, hasPrev;
    private long durMs = -1, posMs = 0;
    private float rate = 1f;
    private long lastPlayEvent = 0;

    // ------------------------------------------------------------ called by the page

    static void update(Context c, JSONObject o) {
        if (inst != null) {
            inst.apply(o);
            return;
        }
        if (!"playing".equals(o.optString("state"))) return;
        pending = o;
        try {
            ContextCompat.startForegroundService(c, new Intent(c, PlaybackService.class));
        } catch (Exception ignored) {
            // Android may refuse when the app is not on screen; playback still goes on.
        }
    }

    static void stopNow() {
        if (inst != null) inst.stopAll();
    }

    // ------------------------------------------------------------ lifecycle

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        art = Art.icon(this);

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lq:playback");
        wakeLock.setReferenceCounted(false);
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (wm != null) {
            @SuppressWarnings("deprecation")
            int mode = Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
            wifiLock = wm.createWifiLock(mode, "lq:playback");
            wifiLock.setReferenceCounted(false);
        }

        session = new MediaSessionCompat(this, "lq");
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { stopWaiting(); requestFocus(); cmd("play"); }
            @Override public void onPause() { stopWaiting(); resumeAfterRec = false; cmd("pause"); }
            @Override public void onSkipToNext() { cmd("next"); }
            @Override public void onSkipToPrevious() { cmd("prev"); }
            @Override public void onFastForward() { cmd("ff"); }
            @Override public void onRewind() { cmd("rew"); }
            @Override public void onSeekTo(long pos) { MainActivity.runJs("window.__lqCmd&&window.__lqCmd('seekto'," + (pos / 1000.0) + ")"); }
            @Override public void onStop() { cmd("pause"); stopAll(); }
        });
        session.setSessionActivity(openAppIntent());
        session.setActive(true);

        createChannel();
        startFg();
        watchRecording();

        if (pending != null) {
            JSONObject p = pending;
            pending = null;
            apply(p);
        } else {
            h.postDelayed(stopIfIdle, 30_000L);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startFg();
        String a = intent != null ? intent.getAction() : null;
        if (MainActivity.web == null && a != null && !A_STOP.equals(a)) {
            // The page is gone (the system closed the app): open it and continue from the saved spot.
            try {
                Intent o = new Intent(this, MainActivity.class).setAction(PlayerWidget.A_RESUME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(o);
            } catch (Exception ignored) {}
            stopAll();
            return START_NOT_STICKY;
        }
        if (A_TOGGLE.equals(a)) {
            stopWaiting();
                if ("playing".equals(state)) cmd("pause"); else { requestFocus(); cmd("play"); }
        } else if (A_NEXT.equals(a)) {
            cmd("next");
        } else if (A_PREV.equals(a)) {
            cmd("prev");
        } else if (A_STOP.equals(a)) {
            cmd("pause");
            stopAll();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // The app was swiped away: keep playing if the Quran is playing, otherwise close.
        if (!"playing".equals(state)) stopAll();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        releaseLocks.run();
        unregisterNoisy();
        abandonFocus();
        if (recCallback != null) am.unregisterAudioRecordingCallback(recCallback);
        if (session != null) {
            session.setActive(false);
            session.release();
        }
        if (inst == this) inst = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ------------------------------------------------------------ state from the page

    void apply(JSONObject o) {
        String st = o.optString("state", "none");
        String ti = o.optString("title", ""), ar = o.optString("artist", ""), al = o.optString("album", "");
        boolean nx = o.optBoolean("next"), pv = o.optBoolean("prev");
        double d = o.optDouble("dur", -1), p = o.optDouble("pos", 0), r = o.optDouble("rate", 1);
        String ev = o.optString("ev", "");
        // "Surah - reciter" is cut off on the lock screen: the reciter gets the second line.
        int cut = ti.indexOf(" - ");
        if (cut > 0) {
            ar = ti.substring(cut + 3);
            ti = ti.substring(0, cut);
        }
        if ("play".equals(ev) || "playing".equals(ev)) lastPlayEvent = SystemClock.elapsedRealtime();

        long newDur = (d > 0 && !Double.isNaN(d) && !Double.isInfinite(d)) ? (long) (d * 1000) : -1;
        boolean changed = !st.equals(state) || !ti.equals(title) || !ar.equals(artist) || !al.equals(album)
                || nx != hasNext || pv != hasPrev || Math.abs(newDur - durMs) > 1500;
        boolean becamePlaying = "playing".equals(st) && !"playing".equals(state);

        boolean becamePaused = "paused".equals(st) && "playing".equals(state);

        state = st; title = ti; artist = ar; album = al; hasNext = nx; hasPrev = pv;
        durMs = newDur;
        posMs = Double.isNaN(p) ? 0 : (long) (p * 1000);
        rate = (float) (Double.isNaN(r) || r <= 0 ? 1 : r);

        if ("none".equals(st)) {
            PlayerWidget.push(this, st, ti, ar, false, false);
            stopAll();
            return;
        }
        h.removeCallbacks(stopIfIdle);

        if (changed) {
            MediaMetadataCompat.Builder mb = new MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
                    .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, album)
                    .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art);
            if (durMs > 0) mb.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durMs);
            session.setMetadata(mb.build());
        }
        updatePlaybackState();

        if ("playing".equals(st)) {
            // Playing again by any route: nothing left to wait for. Right after a loss the page may still report "playing".
            if (becamePlaying) stopWaiting();
            h.removeCallbacks(releaseLocks);
            h.removeCallbacks(stopAfterPause);
            acquireLocks();
            if (becamePlaying && !haveFocus) requestFocus();
            registerNoisy();
        } else {
            h.removeCallbacks(releaseLocks);
            h.postDelayed(releaseLocks, KEEP_LOCKS_AFTER_PAUSE);
            h.removeCallbacks(stopAfterPause);
            h.postDelayed(stopAfterPause, STOP_AFTER_PAUSE);
            // The web view may pause itself before the app hears about the other sound.
            if (becamePaused) h.postDelayed(checkInterrupted, 2000L);
            // Unplugging headphones while waiting must still cancel the automatic continue.
            if (!waitingForOther) unregisterNoisy();
        }
        if (changed) {
            startFg();
            PlayerWidget.push(this, state, title, artist, hasNext, hasPrev);
        }
    }

    private void updatePlaybackState() {
        long actions = PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE
                | PlaybackStateCompat.ACTION_PLAY_PAUSE | PlaybackStateCompat.ACTION_STOP
                | PlaybackStateCompat.ACTION_FAST_FORWARD | PlaybackStateCompat.ACTION_REWIND;
        if (durMs > 0) actions |= PlaybackStateCompat.ACTION_SEEK_TO;
        if (hasNext) actions |= PlaybackStateCompat.ACTION_SKIP_TO_NEXT;
        if (hasPrev) actions |= PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS;
        boolean playing = "playing".equals(state);
        session.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED,
                        posMs, playing ? rate : 0f, SystemClock.elapsedRealtime())
                .build());
    }

    private void cmd(String c) {
        MainActivity.runJs("window.__lqCmd&&window.__lqCmd('" + c + "')");
    }

    void stopAll() {
        state = "none";
        h.removeCallbacksAndMessages(null);
        releaseLocks.run();
        unregisterNoisy();
        abandonFocus();
        waitingForOther = false;
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
        if (inst == this) inst = null;
        PlayerWidget.refresh(this);
    }

    private final Runnable stopIfIdle = () -> {
        if (!"playing".equals(state)) stopAll();
    };
    private final Runnable stopAfterPause = () -> {
        // While another app is playing, stay alive to continue afterwards (watchOther has its own limit).
        if (!"playing".equals(state) && !resumeAfterRec && !waitingForOther) stopAll();
    };
    private final Runnable releaseLocks = () -> {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
    };

    private void acquireLocks() {
        // Renewed with every update from the page while it plays.
        if (wakeLock != null) wakeLock.acquire(3 * 60 * 60_000L);
        if (wifiLock != null && !wifiLock.isHeld()) wifiLock.acquire();
    }

    // ------------------------------------------------------------ audio focus & headphones

    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            haveFocus = true;
            if (resumeOnGain) {
                resumeOnGain = false;
                cmd("play");
            }
            return;
        }
        if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) return; // the system lowers the volume
        final boolean permanent = change == AudioManager.AUDIOFOCUS_LOSS;
        final long at = SystemClock.elapsedRealtime();
        // Wait a moment: if the page itself just started a new surah, the loss came from
        // our own player, not from a call or another app, so we must not pause.
        h.postDelayed(() -> {
            if (Math.abs(lastPlayEvent - at) < 2500) return;
            if (permanent) {
                haveFocus = false;
                resumeOnGain = false;
                // A video or another player: the system never says when it ends, so watch for silence.
                if ("playing".equals(state)) startWaiting();
            } else {
                resumeOnGain = "playing".equals(state);
            }
            if ("playing".equals(state)) cmd("pause");
        }, 1500);
    };

    private static final long OTHER_CHECK = 1500L, OTHER_QUIET = 4000L, OTHER_LIMIT = 3 * 60 * 60_000L;

    private final Runnable checkInterrupted = () -> {
        if (!waitingForOther && "paused".equals(state) && am != null && am.isMusicActive()) startWaiting();
    };

    private void startWaiting() {
        waitingForOther = true;
        registerNoisy();
        otherSince = SystemClock.elapsedRealtime();
        quietSince = 0;
        h.removeCallbacks(watchOther);
        h.postDelayed(watchOther, OTHER_CHECK);
    }

    private void stopWaiting() {
        waitingForOther = false;
        h.removeCallbacks(checkInterrupted);
        h.removeCallbacks(watchOther);
    }

    private final Runnable watchOther = new Runnable() {
        @Override public void run() {
            if (!waitingForOther || am == null) return;
            long now = SystemClock.elapsedRealtime();
            if (now - otherSince > OTHER_LIMIT) {
                stopWaiting();
                if (!"playing".equals(state)) stopAll();
                return;
            }
            // A call counts as busy too.
            if (am.isMusicActive() || am.getMode() != AudioManager.MODE_NORMAL) quietSince = 0;
            else if (quietSince == 0) quietSince = now;
            else if (now - quietSince >= OTHER_QUIET) {
                stopWaiting();
                requestFocus();
                if (haveFocus) cmd("play");
                return;
            }
            h.postDelayed(this, OTHER_CHECK);
        }
    };

    private void requestFocus() {
        if (am == null) return;
        if (focusReq == null) {
            focusReq = new AudioFocusRequestCompat.Builder(AudioManagerCompat.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributesCompat.Builder()
                            .setUsage(AudioAttributesCompat.USAGE_MEDIA)
                            .setContentType(AudioAttributesCompat.CONTENT_TYPE_SPEECH)
                            .build())
                    .setOnAudioFocusChangeListener(focusListener, h)
                    .setWillPauseWhenDucked(false)
                    .build();
        }
        haveFocus = AudioManagerCompat.requestAudioFocus(am, focusReq) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonFocus() {
        if (am != null && focusReq != null) AudioManagerCompat.abandonAudioFocusRequest(am, focusReq);
        haveFocus = false;
        resumeOnGain = false;
    }

    // Anyone recording (a voice note, the recorder, a call): pause, then continue afterwards.
    private AudioManager.AudioRecordingCallback recCallback;

    private void watchRecording() {
        if (am == null || Build.VERSION.SDK_INT < 24) return;
        recCallback = new AudioManager.AudioRecordingCallback() {
            @Override
            public void onRecordingConfigChanged(java.util.List<android.media.AudioRecordingConfiguration> configs) {
                h.removeCallbacks(resumeRec);
                if (!configs.isEmpty()) {
                    if ("playing".equals(state)) {
                        resumeAfterRec = true;
                        cmd("pause");
                    }
                } else if (resumeAfterRec) {
                    h.postDelayed(resumeRec, 1200);
                }
            }
        };
        am.registerAudioRecordingCallback(recCallback, h);
    }

    private final Runnable resumeRec = () -> {
        if (!resumeAfterRec) return;
        resumeAfterRec = false;
        requestFocus();
        cmd("play");
    };

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) {
                stopWaiting();
                cmd("pause");
            }
        }
    };

    private void registerNoisy() {
        if (noisyRegistered) return;
        ContextCompat.registerReceiver(this, noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        noisyRegistered = true;
    }

    private void unregisterNoisy() {
        if (!noisyRegistered) return;
        try { unregisterReceiver(noisy); } catch (Exception ignored) {}
        noisyRegistered = false;
    }

    // ------------------------------------------------------------ notification

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel ch = new NotificationChannel(CH, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
    }

    private void startFg() {
        Notification n = buildNotification();
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, n,
                    Build.VERSION.SDK_INT >= 29 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK : 0);
        } catch (Exception e) {
            // Not allowed right now: just update the notification.
            try {
                ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIF_ID, n);
            } catch (Exception ignored) {}
        }
    }

    private Notification buildNotification() {
        boolean playing = "playing".equals(state);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setLargeIcon(art)
                .setContentTitle(title.isEmpty() ? getString(R.string.app_name) : title)
                .setContentText(artist)
                .setContentIntent(openAppIntent())
                .setDeleteIntent(serviceIntent(A_STOP, 4))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setSilent(true)
                .setColor(0xFF22365F)
                .setOngoing(playing);

        int idx = 0;
        int[] compact = new int[3];
        int nCompact = 0;
        if (hasPrev) {
            b.addAction(android.R.drawable.ic_media_previous, getString(R.string.prev), serviceIntent(A_PREV, 1));
            compact[nCompact++] = idx++;
        }
        b.addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                getString(playing ? R.string.pause : R.string.play), serviceIntent(A_TOGGLE, 2));
        compact[nCompact++] = idx++;
        if (hasNext) {
            b.addAction(android.R.drawable.ic_media_next, getString(R.string.next), serviceIntent(A_NEXT, 3));
            compact[nCompact++] = idx++;
        }
        b.addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.close), serviceIntent(A_STOP, 4));

        int[] shown = new int[nCompact];
        System.arraycopy(compact, 0, shown, 0, nCompact);
        b.setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(shown));
        return b.build();
    }

    private PendingIntent openAppIntent() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private PendingIntent serviceIntent(String action, int code) {
        Intent i = new Intent(this, PlaybackService.class).setAction(action);
        int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 26) return PendingIntent.getForegroundService(this, code, i, fl);
        return PendingIntent.getService(this, code, i, fl);
    }
}
