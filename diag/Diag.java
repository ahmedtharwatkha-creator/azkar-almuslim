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
            float d = c.getResources().getDisplayMetrics().density;
            FrameLayout f = new FrameLayout(c);
            View v = PlayerWidget.build(c, true).apply(c, f);
            int w = (int) (340 * d), h = (int) (400 * d);
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, w, h);
            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(bm));
            bm.compress(Bitmap.CompressFormat.PNG, 100, new FileOutputStream(new java.io.File(c.getFilesDir(), "widget.png")));
        } catch (Exception e) { android.util.Log.e("LQDIAG", "x", e); }
    }
}
