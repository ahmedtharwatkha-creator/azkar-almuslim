package com.la3allak.tarda;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.icu.util.IslamicCalendar;
import android.icu.util.ULocale;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** The small home-screen widgets, and adding any widget from inside the app. */
final class Widgets {
    private Widgets() {}

    private static final String A_NEXT = "lq.W_NEXT", A_COUNT = "lq.W_COUNT", A_RESET = "lq.W_RESET", A_TICK = "lq.W_TICK";

    private static final String[] AZKAR = {"سُبْحَانَ اللَّهِ وَبِحَمْدِهِ، سُبْحَانَ اللَّهِ الْعَظِيمِ",
            "لَا حَوْلَ وَلَا قُوَّةَ إِلَّا بِاللَّهِ", "أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ",
            "اللَّهُمَّ صَلِّ وَسَلِّمْ عَلَى نَبِيِّنَا مُحَمَّدٍ", "الْحَمْدُ لِلَّهِ",
            "اللَّهُمَّ إِنَّكَ عَفُوٌّ تُحِبُّ الْعَفْوَ فَاعْفُ عَنِّي",
            "يَا مُقَلِّبَ الْقُلُوبِ ثَبِّتْ قَلْبِي عَلَى دِينِكَ",
            "رَبَّنَا آتِنَا فِي الدُّنْيَا حَسَنَةً وَفِي الْآخِرَةِ حَسَنَةً وَقِنَا عَذَابَ النَّارِ"};
    private static final String[] HIJRI = {"محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى",
            "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"};

    static void refreshAll(Context c) {
        for (Base b : new Base[]{new Count(), new Dua(), new Zikr(), new Tasbeeh(), new Hijri(), new Short()}) b.draw(c);
    }

    /** Asks the launcher to add the widget the user picked in the page. */
    static void pin(Context c, String which) {
        Class<?> k = null;
        switch (which) {
            case "count": k = Count.class; break;
            case "dua": k = Dua.class; break;
            case "zikr": k = Zikr.class; break;
            case "tasbeeh": k = Tasbeeh.class; break;
            case "hijri": k = Hijri.class; break;
            case "azkar": k = Short.class; break;
            case "prayer": k = PrayerWidget.class; break;
            case "player": k = PlayerWidget.class; break;
            default: break;
        }
        if (k == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            if (m.isRequestPinAppWidgetSupported() && m.requestPinAppWidget(new ComponentName(c, k), null, null)) return;
        }
        Toast.makeText(c, "دوس مطوّل على الشاشة الرئيسية ← الأدوات (Widgets) ← لعلّك ترضى", Toast.LENGTH_LONG).show();
    }

    private static PendingIntent self(Context c, Class<?> k, String action, int code) {
        return PendingIntent.getBroadcast(c, code, new Intent(c, k).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent open(Context c, String where, int code) {
        Intent i = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (where != null) i.setAction(PlayerWidget.A_GO).putExtra("go", where);
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static RemoteViews card(Context c, String title, String big, String sub) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_card);
        v.setTextViewText(R.id.c_title, title);
        v.setTextViewText(R.id.c_big, big);
        v.setTextViewText(R.id.c_sub, sub);
        v.setViewVisibility(R.id.c_big, big.isEmpty() ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.c_sub, sub.isEmpty() ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.c_count, View.GONE);
        Style.Look look = Style.look(c);
        v.setInt(R.id.c_root, "setBackgroundResource", look.bg);
        v.setTextColor(R.id.c_title, look.accent);
        v.setTextColor(R.id.c_big, look.text);
        v.setTextColor(R.id.c_count, look.accent);
        v.setTextColor(R.id.c_sub, look.dim);
        return v;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("lq_widget", Context.MODE_PRIVATE);
    }

    abstract static class Base extends AppWidgetProvider {
        abstract RemoteViews build(Context c);

        final void draw(Context c) {
            try {
                AppWidgetManager m = AppWidgetManager.getInstance(c);
                int[] ids = m.getAppWidgetIds(new ComponentName(c, getClass()));
                if (ids != null && ids.length > 0) m.updateAppWidget(ids, build(c));
            } catch (Exception ignored) {}
        }

        @Override
        public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
            draw(c);
        }

        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (A_NEXT.equals(a)) {
                prefs(c).edit().putInt("zikr", prefs(c).getInt("zikr", 0) + 1).apply();
            } else if (A_COUNT.equals(a) || A_RESET.equals(a)) {
                prefs(c).edit().putInt("tasbeeh", A_COUNT.equals(a) ? prefs(c).getInt("tasbeeh", 0) + 1 : 0).apply();
                PlayerWidget.refresh(c);
            } else if (!A_TICK.equals(a)) {
                super.onReceive(c, i);
                return;
            }
            draw(c);
        }
    }

    /** Seconds left until the next prayer. */
    public static final class Count extends Base {
        @Override
        RemoteViews build(Context c) {
            SharedPreferences a = Adhan.prefs(c);
            double lat = a.getFloat("lat", 24.7136f), lng = a.getFloat("lng", 46.6753f);
            long now = System.currentTimeMillis(), next = 0;
            String name = "";
            for (int d = 0; d < 2 && next == 0; d++) {
                Calendar cal = Calendar.getInstance();
                cal.add(Calendar.DAY_OF_MONTH, d);
                cal.set(Calendar.HOUR_OF_DAY, 0);
                cal.set(Calendar.MINUTE, 0);
                cal.set(Calendar.SECOND, 0);
                cal.set(Calendar.MILLISECOND, 0);
                double[] t = Adhan.times(cal, lat, lng);
                for (int i = 0; i < 5; i++) {
                    long ms = cal.getTimeInMillis() + Math.round(t[i] * 3600_000.0);
                    if (ms > now) {
                        next = ms;
                        name = Adhan.NAMES[i];
                        break;
                    }
                }
            }
            RemoteViews v = card(c, "باقي على " + name, "",
                    new SimpleDateFormat("h:mm a", new Locale("ar")).format(new Date(next)));
            v.setViewVisibility(R.id.c_count, View.VISIBLE);
            if (Build.VERSION.SDK_INT >= 24) v.setChronometerCountDown(R.id.c_count, true);
            v.setChronometer(R.id.c_count, SystemClock.elapsedRealtime() + (next - now), null, true);
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.set(AlarmManager.RTC, next + 30_000L, self(c, Count.class, A_TICK, 61));
            v.setOnClickPendingIntent(R.id.c_root, open(c, null, 62));
            return v;
        }
    }

    public static final class Dua extends Base {
        @Override
        RemoteViews build(Context c) {
            RemoteViews v = card(c, "🤲 ادعُ لوالديك", "﴿رَبِّ ارْحَمْهُمَا كَمَا رَبَّيَانِي صَغِيرًا﴾", "");
            v.setOnClickPendingIntent(R.id.c_root, open(c, null, 63));
            return v;
        }
    }

    public static final class Zikr extends Base {
        @Override
        RemoteViews build(Context c) {
            int n = (Calendar.getInstance().get(Calendar.DAY_OF_YEAR) + prefs(c).getInt("zikr", 0)) % AZKAR.length;
            RemoteViews v = card(c, "✨ ذكر", AZKAR[n], "دوس لذكر تاني ↻");
            v.setOnClickPendingIntent(R.id.c_root, self(c, Zikr.class, A_NEXT, 64));
            return v;
        }
    }

    public static final class Tasbeeh extends Base {
        @Override
        RemoteViews build(Context c) {
            RemoteViews v = card(c, "📿 المسبحة", String.valueOf(prefs(c).getInt("tasbeeh", 0)), "↺ صفّر");
            v.setOnClickPendingIntent(R.id.c_root, self(c, Tasbeeh.class, A_COUNT, 65));
            v.setOnClickPendingIntent(R.id.c_sub, self(c, Tasbeeh.class, A_RESET, 66));
            return v;
        }
    }

    public static final class Hijri extends Base {
        @Override
        RemoteViews build(Context c) {
            String day = "", month = "";
            if (Build.VERSION.SDK_INT >= 24) {
                IslamicCalendar h = new IslamicCalendar(new ULocale("ar"));
                h.setCalculationType(IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
                h.setTimeInMillis(System.currentTimeMillis());
                day = String.valueOf(h.get(IslamicCalendar.DAY_OF_MONTH));
                month = HIJRI[h.get(IslamicCalendar.MONTH)] + " " + h.get(IslamicCalendar.YEAR) + " هـ";
            }
            Locale ar = new Locale("ar");
            RemoteViews v = card(c, new SimpleDateFormat("EEEE", ar).format(new Date()), day, month);
            v.setOnClickPendingIntent(R.id.c_root, open(c, null, 67));
            return v;
        }
    }

    public static final class Short extends Base {
        @Override
        RemoteViews build(Context c) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_short);
            Style.Look look = Style.look(c);
            v.setInt(R.id.s_root, "setBackgroundResource", look.bg);
            for (int id : new int[]{R.id.s_morning, R.id.s_evening, R.id.s_sleep, R.id.s_mushaf}) v.setTextColor(id, look.text);
            v.setOnClickPendingIntent(R.id.s_morning, open(c, "morning", 71));
            v.setOnClickPendingIntent(R.id.s_evening, open(c, "evening", 72));
            v.setOnClickPendingIntent(R.id.s_sleep, open(c, "sleep", 73));
            v.setOnClickPendingIntent(R.id.s_mushaf, open(c, "mushaf", 74));
            return v;
        }
    }
}
