package com.la3allak.tarda;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

/** Edits the widget from the home screen: text size, colours and what is shown, with a live preview. */
public class WidgetEdit extends Activity {

    private static final String[] SIZE_NAME = {"صغير", "عادي", "كبير", "كبير جدًا"};
    private static final float[] SIZE = {0.9f, 1f, 1.2f, 1.4f};
    private static final String[][] THEME = {{"dark", "غامق"}, {"navy", "كحلي وذهبي"}, {"green", "أخضر"},
            {"light", "فاتح"}, {"black", "أسود"}, {"maroon", "عنابي"}, {"purple", "بنفسجي"}, {"clear", "شفاف"}};
    private static final String[] PART_NAME = {"الساعة", "التاريخ", "المدينة", "الطقس", "العدّاد", "مواقيت الصلاة"};

    private FrameLayout preview;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Opened while adding or reconfiguring a widget: the launcher needs an OK to keep it.
        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        }
        setTitle("تعديل الويدجت");

        SharedPreferences p = Style.prefs(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(16), dp(8), dp(16), dp(16));

        preview = new FrameLayout(this);
        root.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)));

        root.addView(heading("حجم الخط"));
        RadioGroup sizes = new RadioGroup(this);
        float now = p.getFloat("size", 1f);
        for (int i = 0; i < SIZE.length; i++) {
            final float s = SIZE[i];
            RadioButton r = radio(SIZE_NAME[i]);
            sizes.addView(r);
            if (Math.abs(s - now) < 0.05f) sizes.check(r.getId());
            r.setOnClickListener(v -> save(p.edit().putFloat("size", s)));
        }
        root.addView(sizes);

        root.addView(heading("اللون"));
        RadioGroup themes = new RadioGroup(this);
        String theme = p.getString("theme", "dark");
        for (String[] t : THEME) {
            RadioButton r = radio(t[1]);
            themes.addView(r);
            if (t[0].equals(theme)) themes.check(r.getId());
            r.setOnClickListener(v -> save(p.edit().putString("theme", t[0])));
        }
        root.addView(themes);

        root.addView(heading("المعروض"));
        for (int i = 0; i < Style.PARTS.length; i++) {
            final String key = Style.PARTS[i];
            CheckBox box = new CheckBox(this);
            box.setText(PART_NAME[i]);
            box.setChecked(Style.show(this, key));
            box.setOnCheckedChangeListener((v, on) -> save(p.edit().putBoolean(key, on)));
            root.addView(box);
        }

        Button done = new Button(this);
        done.setText("تمام");
        done.setOnClickListener(v -> finish());
        root.addView(done);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        draw();
    }

    private void save(SharedPreferences.Editor e) {
        e.apply();
        PrayerWidget.refresh(this);
        Widgets.refreshAll(this);
        draw();
    }

    private void draw() {
        try {
            preview.removeAllViews();
            View v = PrayerWidget.build(this).apply(getApplicationContext(), preview);
            preview.addView(v);
        } catch (Exception ignored) {
        }
    }

    private TextView heading(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.START);
        t.setPadding(0, dp(14), 0, dp(4));
        return t;
    }

    private RadioButton radio(String text) {
        RadioButton r = new RadioButton(this);
        r.setId(View.generateViewId());
        r.setText(text);
        return r;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
