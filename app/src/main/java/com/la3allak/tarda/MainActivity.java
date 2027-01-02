package com.la3allak.tarda;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.MutableContextWrapper;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/**
 * Shows the live page in a WebView. The WebView is kept for the whole life of the
 * process (not of this screen), so the Quran audio keeps playing when the screen is
 * closed, locked or the app is in the background.
 */
public class MainActivity extends Activity {

    static final String HOME = "https://ahmedtharwatkha-creator.github.io/azkar-almuslim/";
    static final String HOST = "ahmedtharwatkha-creator.github.io";
    static final String ORIGIN = "https://" + HOST;
    static final String PATH = "/azkar-almuslim";

    private static final int REQ_GEO = 11;
    private static final int REQ_NOTIF = 12;

    static WebView web;
    private static MutableContextWrapper webCtx;
    private static String injectJs;
    static MainActivity current;
    private static final Handler main = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private GeolocationPermissions.Callback geoCb;
    private String geoOrigin;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        KeepService.start(getApplicationContext());
        current = this;

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat wic = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        wic.setAppearanceLightStatusBars(false);
        wic.setAppearanceLightNavigationBars(false);

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0F5132);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout()
                    | WindowInsetsCompat.Type.ime());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        setContentView(root);

        if (web == null) {
            webCtx = new MutableContextWrapper(this);
            web = createWebView(webCtx);
            web.loadUrl(HOME);
        } else {
            webCtx.setBaseContext(this);
            ViewGroup p = (ViewGroup) web.getParent();
            if (p != null) p.removeView(web);
        }
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    /** ▶ on the home-screen widget: continue the last thing that was playing. */
    private static boolean resumePending;
    private static final String RESUME_JS = "(function t(n){if(window.resGo&&document.readyState==='complete'"
            + "&&!(document.getElementById('playerBar')||{classList:{contains:function(){return false}}}).classList.contains('show'))"
            + "{setTimeout(function(){window.resGo()},300)}else if(n<60){setTimeout(function(){t(n+1)},250)}})(0)";

    private static String goPending;

    /** The widget's shortcuts: wait for the page to be ready, then open the section. */
    private static String goJs(String w) {
        String act;
        if (w.equals("eg") || w.equals("sa")) {
            act = "goTab('radio');var b=document.getElementById('" + (w.equals("eg") ? "radEG" : "radSA")
                    + "');if(!b.classList.contains('on'))radPlay('" + w + "')";
        } else if (w.equals("listen")) {
            act = "goTab('listen')";
        } else if (w.equals("mushaf")) {
            act = "goTab('mushaf')";
        } else {
            int cat = w.equals("morning") ? 0 : w.equals("evening") ? 1 : w.equals("sleep") ? 2 : 4;
            act = "goCat(" + cat + ");window.scrollTo(0,0)";
        }
        return "(function t(n){if(document.readyState==='complete'&&window.goCat&&window.radPlay){setTimeout(function(){"
                + act + "},400)}else if(n<60){setTimeout(function(){t(n+1)},250)}})(0)";
    }

    private void handleIntent(Intent i) {
        if (i != null && PlayerWidget.A_GO.equals(i.getAction())) {
            i.setAction(null);
            String where = i.getStringExtra("go");
            if (where == null || !where.matches("eg|sa|listen|mushaf|morning|evening|sleep|salah")) return;
            String js = goJs(where);
            if (web != null && web.getProgress() >= 100 && web.getUrl() != null && isInternal(Uri.parse(web.getUrl()))) {
                runJs(js);
            } else {
                goPending = js;
            }
            return;
        }
        if (i == null || !PlayerWidget.A_RESUME.equals(i.getAction())) return;
        i.setAction(null);
        if (web != null && web.getProgress() >= 100 && web.getUrl() != null && isInternal(Uri.parse(web.getUrl()))) {
            runJs(RESUME_JS);
        } else {
            resumePending = true;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        current = this;
        if (web != null) {
            web.onResume();
            web.resumeTimers();
        }
        Dhikr.schedule(getApplicationContext());
        Remind.schedule(getApplicationContext());
        // Back from the system settings: the alarm permission may have changed.
        if (Adhan.prefs(this).getBoolean("on", false)) {
            Adhan.schedule(getApplicationContext());
            Adhan.report(getApplicationContext());
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // On purpose we do NOT call web.onPause() or pauseTimers(): the page must keep
        // playing and moving to the next surah while the app is in the background.
        try { CookieManager.getInstance().flush(); } catch (Exception ignored) {}
    }

    @Override
    protected void onDestroy() {
        if (root != null && web != null && web.getParent() == root) root.removeView(web);
        if (current == this) current = null;
        if (web != null && webCtx != null) webCtx.setBaseContext(getApplicationContext());
        if (isFinishing() && PlaybackService.inst == null && web != null) {
            // Nothing is playing: free the page completely.
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    /** One step back inside the page; only from the home screen do we offer to leave. */
    private static final String BACK_JS = "(function(){function el(i){return document.getElementById(i)}"
            + "var L=[['shModal','show','closeShare()'],['vSheet','show','vClose()'],['scModal','show','scClose()'],['adhModal','show','closeAdhan()'],"
            + "['remModal','show','closeRem()'],['hdSheet','show','hdClose()'],['noorModal','show','closeNoor()'],['drawer','show',\"el('drawer').classList.remove('show')\"],"
            + "['moreSheet','show','closeMore()'],['buView','open','closeBukhari()'],['riyadView','open','closeRiyad()'],['radioView','open','closeRadio()'],"
            + "['quranView','open','closeQuran()'],['mushafView','open','closeMushaf()'],['audioView','open','closeAudio()']];"
            + "var ask=el('adhAsk');if(ask){ask.remove();return 'done'}"
            + "for(var i=0;i<L.length;i++){var e=el(L[i][0]);if(e&&e.classList.contains(L[i][1])){"
            + "var bs=e.querySelectorAll('button');for(var k=0;k<bs.length;k++){if(bs[k].offsetParent&&bs[k].textContent.indexOf('رجوع')>-1){bs[k].click();return 'done'}}"
            + "try{eval(L[i][2])}catch(x){e.classList.remove(L[i][1])}return 'done'}}"
            + "if(window.goTab&&!document.body.classList.contains('vhome')){goTab('home');window.scrollTo(0,0);return 'done'}"
            + "return 'home'})()";
    private AlertDialog leaveDialog;

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (web == null) {
            askToLeave();
            return;
        }
        web.evaluateJavascript(BACK_JS, r -> {
            if ("\"done\"".equals(r) || isFinishing()) return;
            if (web != null && web.canGoBack()) web.goBack();
            else askToLeave();
        });
    }

    private void askToLeave() {
        if (leaveDialog != null && leaveDialog.isShowing()) return;
        leaveDialog = new AlertDialog.Builder(this)
                .setTitle("خلي بالك")
                .setMessage("أنت هتخرج من البرنامج. متأكد؟")
                // Keeps the app (and the audio) alive, like the home button does.
                .setPositiveButton("اخرج", (d, i) -> moveTaskToBack(true))
                .setNegativeButton("لا، خليني", null)
                .show();
    }

    // ---------------------------------------------------------------- WebView

    @SuppressLint("SetJavaScriptEnabled")
    private static WebView createWebView(Context ctx) {
        WebView w = new WebView(ctx);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setGeolocationEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportMultipleWindows(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setUserAgentString(s.getUserAgentString() + " LQApp/2.4");
        w.setBackgroundColor(0xFFF5F0E6);
        if (Build.VERSION.SDK_INT >= 26) {
            // Keep the page's process important even when the screen is off.
            w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        }

        injectJs = readAsset(ctx, "inject.js");
        boolean docStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
        if (docStart) {
            try {
                WebViewCompat.addDocumentStartJavaScript(w, injectJs, Collections.singleton(ORIGIN));
            } catch (Exception e) {
                docStart = false;
            }
        }
        final boolean haveDocStart = docStart;

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(w, "LQBridge", Collections.singleton(ORIGIN),
                    (view, message, sourceOrigin, isMainFrame, replyProxy) -> {
                        if (isMainFrame && message.getData() != null) Bridge.handle(message.getData());
                    });
        } else {
            w.addJavascriptInterface(new Object() {
                @JavascriptInterface
                public void postMessage(String data) {
                    main.post(() -> Bridge.handle(data));
                }
            }, "LQBridge");
        }

        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (isInternal(u)) return false;
                openExternal(u);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (!haveDocStart && isInternal(Uri.parse(url))) view.evaluateJavascript(injectJs, null);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                // Safe to run twice: the script returns at once if it already ran.
                if (isInternal(Uri.parse(url))) {
                    view.evaluateJavascript(injectJs, null);
                    if (goPending != null) {
                        view.evaluateJavascript(goPending, null);
                        goPending = null;
                    }
                    if (resumePending) {
                        resumePending = false;
                        view.evaluateJavascript(RESUME_JS, null);
                    }
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {
                    view.loadDataWithBaseURL(null, offlineHtml(), "text/html", "utf-8", null);
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // The page's process was stopped by the system: start over cleanly.
                if (view == web) {
                    ViewGroup p = (ViewGroup) view.getParent();
                    if (p != null) p.removeView(view);
                    view.destroy();
                    web = null;
                    PlaybackService.stopNow();
                    MainActivity a = current;
                    if (a != null) a.recreate();
                } else {
                    view.destroy();
                }
                return true;
            }
        });

        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                MainActivity a = current;
                if (a == null) { callback.invoke(origin, false, false); return; }
                a.askLocation(origin, callback);
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                MainActivity a = current;
                if (a == null || a.isFinishing()) { result.confirm(); return true; }
                new AlertDialog.Builder(a)
                        .setMessage(message)
                        .setPositiveButton(R.string.ok, (d, i) -> result.confirm())
                        .setOnCancelListener(d -> result.confirm())
                        .show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                MainActivity a = current;
                if (a == null || a.isFinishing()) { result.cancel(); return true; }
                new AlertDialog.Builder(a)
                        .setMessage(message)
                        .setPositiveButton(R.string.ok, (d, i) -> result.confirm())
                        .setNegativeButton(R.string.cancel, (d, i) -> result.cancel())
                        .setOnCancelListener(d -> result.cancel())
                        .show();
                return true;
            }
        });

        w.setDownloadListener((url, ua, cd, mime, len) -> openExternal(Uri.parse(url)));
        return w;
    }

    static boolean isInternal(Uri u) {
        if (u == null) return false;
        String sc = u.getScheme();
        if ("about".equals(sc) || "data".equals(sc) || "blob".equals(sc)) return true;
        String p = u.getPath() == null ? "" : u.getPath();
        return "https".equals(sc) && HOST.equalsIgnoreCase(u.getHost())
                && (p.equals(PATH) || p.startsWith(PATH + "/"));
    }

    static void openExternal(Uri u) {
        Context c = current != null ? current : appContext();
        if (c == null || u == null) return;
        try {
            Intent i;
            if ("intent".equals(u.getScheme())) {
                i = Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME);
                i.addCategory(Intent.CATEGORY_BROWSABLE);
                i.setComponent(null);
                i.setSelector(null);
                try {
                    startSafe(c, i);
                } catch (ActivityNotFoundException e) {
                    String fb = i.getStringExtra("browser_fallback_url");
                    if (fb != null && fb.startsWith("https://")) startSafe(c, new Intent(Intent.ACTION_VIEW, Uri.parse(fb)));
                    else throw e;
                }
                return;
            }
            i = new Intent(Intent.ACTION_VIEW, u);
            startSafe(c, i);
        } catch (Exception e) {
            Toast.makeText(c, R.string.no_app, Toast.LENGTH_SHORT).show();
        }
    }

    static void startSafe(Context c, Intent i) {
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    static Context appContext() {
        if (web != null) return web.getContext().getApplicationContext();
        return null;
    }

    /** Runs a command in the page (from the notification or the lock screen). */
    static void runJs(String js) {
        main.post(() -> {
            if (web != null) web.evaluateJavascript(js, null);
        });
    }

    private static String readAsset(Context c, String name) {
        try (InputStream in = c.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return "";
        }
    }

    private static String offlineHtml() {
        return "<!doctype html><html lang='ar' dir='rtl'><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<style>body{font-family:sans-serif;background:#f5f0e6;color:#0f5132;text-align:center;padding:60px 20px}"
                + "button{background:#0f5132;color:#fff;border:0;border-radius:999px;padding:12px 28px;font-size:18px;margin-top:20px}</style></head>"
                + "<body><h2>لعلّك ترضى</h2><p>مفيش اتصال بالإنترنت دلوقتي.</p>"
                + "<button onclick=\"location.href='" + HOME + "'\">حاول تاني</button></body></html>";
    }

    // ---------------------------------------------------------------- permissions

    private static final int REQ_ADHAN_FILE = 13;

    /** Lets the user choose any audio file on the phone as the muezzin. */
    void pickAdhan() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), REQ_ADHAN_FILE);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQ_ADHAN_FILE || result != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final android.content.Context app = getApplicationContext();
        String name = "صوت من موبايلك";
        try (android.database.Cursor q = getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst() && q.getString(0) != null) name = q.getString(0);
        } catch (Exception ignored) {}
        final String shown = name;
        new Thread(() -> {
            java.io.File f = Adhan.customFile(app), dir = f.getParentFile();
            if (dir == null || (!dir.exists() && !dir.mkdirs())) return;
            java.io.File tmp = new java.io.File(dir, "custom.part");
            boolean ok = true;
            try (java.io.InputStream in = app.getContentResolver().openInputStream(uri);
                 java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                byte[] b = new byte[16384];
                long total = 0;
                int n;
                while ((n = in.read(b)) > 0) {
                    total += n;
                    if (total > 25L * 1024 * 1024) { ok = false; break; }
                    out.write(b, 0, n);
                }
            } catch (Exception e) {
                ok = false;
            }
            if (ok && tmp.renameTo(f)) Adhan.prefs(app).edit().putString("customName", shown).apply();
            else //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            main.post(() -> Adhan.report(app));
        }).start();
    }

    void askLocation(String origin, GeolocationPermissions.Callback cb) {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            cb.invoke(origin, true, false);
            return;
        }
        geoCb = cb;
        geoOrigin = origin;
        requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION}, REQ_GEO);
    }

    /** Asks once for notifications, so the player shows on the lock screen (Android 13+). */
    static void askNotificationsOnce() {
        MainActivity a = current;
        if (a == null || Build.VERSION.SDK_INT < 33) return;
        if (a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences sp = a.getSharedPreferences("lq", MODE_PRIVATE);
        if (sp.getBoolean("askedNotif", false)) return;
        sp.edit().putBoolean("askedNotif", true).apply();
        a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
    }

    /** Once, when the adhan is on: ask the system not to put the app to sleep, so the adhan is on time. */
    static void askBatteryOnce() {
        main.postDelayed(() -> {
            MainActivity a = current;
            if (a == null || a.isFinishing() || Build.VERSION.SDK_INT < 23) return;
            android.os.PowerManager pm = (android.os.PowerManager) a.getSystemService(Context.POWER_SERVICE);
            if (pm == null || pm.isIgnoringBatteryOptimizations(a.getPackageName())) return;
            SharedPreferences sp = a.getSharedPreferences("lq", MODE_PRIVATE);
            if (sp.getBoolean("askedBattery", false)) return;
            sp.edit().putBoolean("askedBattery", true).apply();
            new AlertDialog.Builder(a)
                    .setTitle("عشان الأذان ما يتأخرش")
                    .setMessage("اسمح للبرنامج يشتغل والشاشة مقفولة. دوس «تمام» واختار «سماح».")
                    .setPositiveButton("تمام", (d, i) -> {
                        try {
                            a.startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:" + a.getPackageName())));
                        } catch (Exception ignored) {}
                    })
                    .setNegativeButton("بعدين", null)
                    .show();
        }, 2500);
    }

    /** The user turned on "always in the background": ask to be left out of battery saving. */
    static void askBatteryNow() {
        MainActivity a = current;
        if (a == null || Build.VERSION.SDK_INT < 23) return;
        android.os.PowerManager pm = (android.os.PowerManager) a.getSystemService(Context.POWER_SERVICE);
        if (pm == null || pm.isIgnoringBatteryOptimizations(a.getPackageName())) return;
        try {
            a.startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (Exception ignored) {}
    }

    /** Asks for notifications when the adhan is turned on, so its stop button shows. */
    static void askNotificationsNow() {
        MainActivity a = current;
        if (a == null || Build.VERSION.SDK_INT < 33) return;
        if (a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_NOTIF) Adhan.report(getApplicationContext());
        if (code == REQ_GEO && geoCb != null) {
            boolean ok = false;
            for (int r : res) if (r == PackageManager.PERMISSION_GRANTED) ok = true;
            geoCb.invoke(geoOrigin, ok, false);
            geoCb = null;
        }
    }
}
