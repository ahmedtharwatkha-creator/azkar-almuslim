package com.la3allak.tarda;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/** The look the user chose for the widgets, and which parts the prayer widget shows. */
final class Style {
    private Style() {}

    static final String[] PARTS = {"clock", "date", "city", "weather", "count", "strip"};

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("lq_wstyle", Context.MODE_PRIVATE);
    }

    static void configure(Context c, JSONObject o) {
        SharedPreferences.Editor e = prefs(c).edit().putString("theme", o.optString("theme", "dark"));
        for (String k : PARTS) e.putBoolean(k, o.optBoolean(k, true));
        e.apply();
        PrayerWidget.refresh(c);
        Widgets.refreshAll(c);
    }

    static boolean show(Context c, String part) {
        return prefs(c).getBoolean(part, true);
    }

    static final class Look {
        final int bg, strip, text, dim, accent;

        Look(int bg, int strip, int text, int dim, int accent) {
            this.bg = bg;
            this.strip = strip;
            this.text = text;
            this.dim = dim;
            this.accent = accent;
        }
    }

    static Look look(Context c) {
        switch (prefs(c).getString("theme", "dark")) {
            case "navy":
                return new Look(R.drawable.wbg_navy, R.drawable.wst_navy, 0xFFFFFFFF, 0xFFB9C0D4, 0xFFE3C46E);
            case "green":
                return new Look(R.drawable.wbg_green, R.drawable.wst_green, 0xFFFFFFFF, 0xFFC5D8CC, 0xFFE8C56A);
            case "light":
                return new Look(R.drawable.wbg_light, R.drawable.wst_light, 0xFF173528, 0xFF6B6650, 0xFF9A7416);
            default:
                return new Look(R.drawable.widget_dark, R.drawable.widget_strip, 0xFFFFFFFF, 0xFFB8BDB4, 0xFF9FD8A4);
        }
    }
}
