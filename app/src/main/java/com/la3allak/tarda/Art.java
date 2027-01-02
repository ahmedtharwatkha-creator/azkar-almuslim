package com.la3allak.tarda;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;

import androidx.core.content.ContextCompat;

/** The app icon as a picture. BitmapFactory returns null for an adaptive (XML) icon, so it is drawn. */
final class Art {
    private Art() {}

    static Bitmap icon(Context c) {
        Drawable d = ContextCompat.getDrawable(c, R.mipmap.ic_launcher);
        if (d == null) return null;
        Bitmap b = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, 512, 512);
        d.draw(new Canvas(b));
        return b;
    }
}
