package com.la3allak.tarda;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Base64;

import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;

/** Messages from the page (see assets/inject.js). Always called on the main thread. */
final class Bridge {
    private Bridge() {}

    static void handle(String json) {
        JSONObject o;
        try {
            o = new JSONObject(json);
        } catch (Exception e) {
            return;
        }
        Context c = MainActivity.current != null ? MainActivity.current : MainActivity.appContext();
        if (c == null) return;
        switch (o.optString("t")) {
            case "media":
                PlaybackService.update(c.getApplicationContext(), o);
                if ("playing".equals(o.optString("state"))) MainActivity.askNotificationsOnce();
                break;
            case "adhan":
                Adhan.configure(c.getApplicationContext(), o);
                break;
            case "adhanPick":
                if (MainActivity.current != null) MainActivity.current.pickAdhan();
                break;
            case "adhanAsk":
                MainActivity.askNotificationsNow();
                Adhan.report(c.getApplicationContext());
                break;
            case "adhanPerm":
                Adhan.openExactSettings(c);
                break;
            case "adhanTest":
                Adhan.test(c.getApplicationContext(), o);
                break;
            case "remind":
                Dhikr.configure(c.getApplicationContext(), o);
                if (o.optBoolean("ask")) MainActivity.askNotificationsNow();
                break;
            case "remindTest":
                MainActivity.askNotificationsNow();
                Dhikr.show(c.getApplicationContext(), 3);
                break;
            case "pre":
                Remind.configure(c.getApplicationContext(), o);
                if (o.optBoolean("on")) MainActivity.askNotificationsNow();
                break;
            case "tts":
                Tts.speak(c, o.optString("text"));
                break;
            case "ttsStop":
                Tts.stop();
                break;
            case "adhanGet":
                Adhan.download(c.getApplicationContext(), o.optString("url"));
                break;
            case "adhanCtl":
                StopGestures.configure(c.getApplicationContext(), o);
                break;
            case "wstyle":
                Style.configure(c.getApplicationContext(), o);
                break;
            case "pin":
                Widgets.pin(c, o.optString("w"));
                break;
            case "keep":
                KeepService.set(c.getApplicationContext(), o.optBoolean("on"));
                if (o.optBoolean("on")) {
                    MainActivity.askNotificationsNow();
                    MainActivity.askBatteryNow();
                }
                break;
            case "adhanStop":
                Adhan.stop(c.getApplicationContext());
                break;
            case "adhanState":
                Adhan.report(c.getApplicationContext());
                break;
            case "share":
                shareText(c, o);
                break;
            case "shareFile":
                shareFile(c, o, false);
                break;
            case "openFile":
                shareFile(c, o, true);
                break;
            default:
                break;
        }
    }

    private static void shareText(Context c, JSONObject o) {
        StringBuilder sb = new StringBuilder();
        String text = o.optString("text"), url = o.optString("url");
        if (!text.isEmpty()) sb.append(text);
        if (!url.isEmpty() && !text.contains(url)) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(url);
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, sb.toString());
        String title = o.optString("title");
        if (!title.isEmpty()) i.putExtra(Intent.EXTRA_SUBJECT, title);
        MainActivity.startSafe(c, Intent.createChooser(i, c.getString(R.string.share)));
    }

    /** Saves a file the page made, then shares it or opens it (for example a calendar file). */
    private static void shareFile(Context c, JSONObject o, boolean open) {
        try {
            byte[] data = Base64.decode(o.optString("data"), Base64.DEFAULT);
            if (data.length == 0 || data.length > 20 * 1024 * 1024) return;
            String name = o.optString("name", "file").replaceAll("[^A-Za-z0-9._-]", "_");
            if (name.isEmpty() || name.startsWith(".")) name = "file" + name;
            String mime = o.optString("mime", "application/octet-stream");
            int semi = mime.indexOf(';');
            if (semi > 0) mime = mime.substring(0, semi).trim();

            File dir = new File(c.getCacheDir(), "shared");
            if (!dir.exists() && !dir.mkdirs()) return;
            File f = new File(dir, name);
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(data);
            }
            Uri uri = FileProvider.getUriForFile(c, c.getPackageName() + ".files", f);

            if (open) {
                Intent v = new Intent(Intent.ACTION_VIEW);
                v.setDataAndType(uri, mime);
                v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                if (v.resolveActivity(c.getPackageManager()) != null) {
                    MainActivity.startSafe(c, Intent.createChooser(v, null));
                    return;
                }
            }
            Intent s = new Intent(Intent.ACTION_SEND);
            s.setType(mime);
            s.putExtra(Intent.EXTRA_STREAM, uri);
            String text = o.optString("text");
            if (!text.isEmpty()) s.putExtra(Intent.EXTRA_TEXT, text);
            s.setClipData(ClipData.newRawUri(name, uri));
            s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            MainActivity.startSafe(c, Intent.createChooser(s, c.getString(R.string.share)));
        } catch (Exception ignored) {
        }
    }
}
