package com.la3allak.tarda;

import android.content.*;
import android.graphics.*;
import android.media.*;
import android.view.*;
import android.widget.FrameLayout;
import java.io.FileOutputStream;

public class Diag extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try {
            if ("rec".equals(i.getStringExtra("do"))) {
                new Thread(() -> {
                    int n = AudioRecord.getMinBufferSize(8000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                    AudioRecord r = new AudioRecord(MediaRecorder.AudioSource.MIC, 8000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, n * 4);
                    r.startRecording();
                    byte[] b = new byte[n];
                    long end = System.currentTimeMillis() + 8000;
                    while (System.currentTimeMillis() < end) r.read(b, 0, n);
                    r.stop(); r.release();
                }).start();
                return;
            }
            if ("prayer".equals(i.getStringExtra("do"))) {
                float k = c.getResources().getDisplayMetrics().density;
                new PrayerWidget().onReceive(c, new Intent("lq.PRAYER_TICK"));
                Thread.sleep(100);
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    View v2 = PrayerWidget.build(c).apply(c, new FrameLayout(c));
                    save(c, v2, (int) (340 * k), (int) (180 * k), "prayer.png");
                }, 6000);
                return;
            }
            float d = c.getResources().getDisplayMetrics().density;
            FrameLayout f = new FrameLayout(c);
            View v = PlayerWidget.build(c, true).apply(c, f);
            int w = (int) (340 * d), h = (int) (400 * d);
            save(c, v, w, h, "widget.png");
        } catch (Exception e) { android.util.Log.e("LQDIAG", "x", e); }
    }

    static void save(Context c, View v, int w, int h, String name) {
        try {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, w, h);
            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(bm));
            bm.compress(Bitmap.CompressFormat.PNG, 100, new FileOutputStream(new java.io.File(c.getFilesDir(), name)));
        } catch (Exception e) { android.util.Log.e("LQDIAG", "x", e); }
    }
}
