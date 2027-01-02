package com.la3allak.tarda;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.core.content.ContextCompat;
import androidx.media.VolumeProviderCompat;

import org.json.JSONObject;

/** The ways the user chose to silence the adhan: volume keys, turning the phone over, lifting it and so on. */
final class StopGestures implements SensorEventListener {

    static void configure(Context c, JSONObject o) {
        Adhan.prefs(c).edit()
                .putBoolean("s_vol", o.optBoolean("vol", true))
                .putBoolean("s_flip", o.optBoolean("flip"))
                .putBoolean("s_lift", o.optBoolean("lift"))
                .putBoolean("s_shake", o.optBoolean("shake"))
                .putBoolean("s_wave", o.optBoolean("wave"))
                .putBoolean("s_screen", o.optBoolean("screen"))
                .apply();
    }

    private final Context c;
    private final Runnable stop;
    private final boolean flip, lift, shake, wave;
    private SensorManager sm;
    private MediaSessionCompat session;
    private BroadcastReceiver screen;
    private long start, downSince, lastShake;
    private Boolean flatAtStart, downAtStart;
    private boolean far, done;

    StopGestures(Context c, Runnable stop) {
        this.c = c;
        this.stop = stop;
        SharedPreferences p = Adhan.prefs(c);
        flip = p.getBoolean("s_flip", false);
        lift = p.getBoolean("s_lift", false);
        shake = p.getBoolean("s_shake", false);
        wave = p.getBoolean("s_wave", false);
    }

    void start() {
        start = SystemClock.elapsedRealtime();
        SharedPreferences p = Adhan.prefs(c);
        try {
            if (p.getBoolean("s_vol", true)) volumeKeys();
            if (p.getBoolean("s_screen", false)) screenOn();
            if (flip || lift || shake || wave) {
                sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
                if (sm == null) return;
                if (flip || lift || shake) register(Sensor.TYPE_ACCELEROMETER);
                if (wave) register(Sensor.TYPE_PROXIMITY);
            }
        } catch (Exception ignored) {
        }
    }

    private void register(int type) {
        Sensor s = sm.getDefaultSensor(type);
        if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
    }

    /** A media session with its own volume gets the volume keys, also while the screen is off. */
    private void volumeKeys() {
        session = new MediaSessionCompat(c, "lq-adhan");
        session.setPlaybackState(new PlaybackStateCompat.Builder()
                .setState(PlaybackStateCompat.STATE_PLAYING, 0, 1f).build());
        session.setPlaybackToRemote(new VolumeProviderCompat(VolumeProviderCompat.VOLUME_CONTROL_RELATIVE, 2, 1) {
            @Override
            public void onAdjustVolume(int direction) {
                if (direction != 0) fire();
            }
        });
        session.setActive(true);
    }

    private void screenOn() {
        screen = new BroadcastReceiver() {
            @Override
            public void onReceive(Context x, Intent i) {
                // The adhan's own notification may light the screen in the first seconds.
                if (SystemClock.elapsedRealtime() - start > 5000) fire();
            }
        };
        ContextCompat.registerReceiver(c, screen, new IntentFilter(Intent.ACTION_SCREEN_ON),
                ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        long now = SystemClock.elapsedRealtime();
        if (e.sensor.getType() == Sensor.TYPE_PROXIMITY) {
            boolean near = e.values[0] < Math.min(5f, e.sensor.getMaximumRange());
            if (!near) far = true;
            else if (far && now - start > 1500) fire();
            return;
        }
        float x = e.values[0], y = e.values[1], z = e.values[2];
        if (flatAtStart == null) {
            flatAtStart = z > 8.5f;
            downAtStart = z < -5f;
            return;
        }
        if (now - start < 1500) return;
        if (flip && !downAtStart) {
            if (z < -8f) {
                if (downSince == 0) downSince = now;
                else if (now - downSince > 500) fire();
            } else downSince = 0;
        }
        // Lifted from the table: it was lying flat and now it is tilted up.
        if (lift && flatAtStart && z > -3f && z < 7f) fire();
        if (shake && Math.sqrt(x * x + y * y + z * z) > 22) {
            if (lastShake > 0 && now - lastShake > 100 && now - lastShake < 1000) fire();
            lastShake = now;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor s, int a) {
    }

    private void fire() {
        if (done) return;
        done = true;
        stop.run();
    }

    void release() {
        done = true;
        try {
            if (sm != null) sm.unregisterListener(this);
            if (screen != null) c.unregisterReceiver(screen);
            if (session != null) {
                session.setActive(false);
                session.release();
            }
        } catch (Exception ignored) {
        }
        sm = null;
        screen = null;
        session = null;
    }
}
