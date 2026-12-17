package com.example.igwrapper;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.Manifest;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;

import org.json.JSONException;
import org.json.JSONObject;

/** instagram.com with the stories bar, ads and suggestions hidden, plus extras. Each one has a switch in Settings. */
public class FeedActivity extends Activity {
    private static final String HOME = "https://www.instagram.com/";
    // Settings switches: key, label, on at first. The page script reads them all through QuietApp.flags().
    private static final String[] KEYS = {"hideStories", "hideAds", "hideSuggestedPosts", "hidePeople",
            "hideFeedReels", "hideExplore", "hideReelsTab", "hideCounts", "caughtUp",
            "autoScroll", "keepSound", "reelsLimit", "landscapeFit",
            "pullRefresh", "darkMode", "saveButton", "openLinks"};
    private static final String[] LABELS = {"Hide stories", "Hide ads", "Hide suggested posts", "Hide people to follow",
            "Hide Reels in the home feed", "Hide the Explore grid (Search stays)", "Hide the Reels tab", "Hide like, comment and view counts",
            "Stop the feed at \"You're all caught up\"",
            "Reels: play the next one automatically", "Reels: keep the sound on", "Reels: daily time limit",
            "Reels: show the whole video in landscape",
            "Pull down to refresh", "Dark mode when the device is dark", "Save button on posts and Reels",
            "Open Instagram links in Quiet Feed"};
    private static final boolean[] DEFAULTS = {true, true, true, true,
            false, false, false, false, false,
            true, true, false, true,
            true, true, true, false};
    private static final int[] LIMITS = {10, 15, 20, 30, 45, 60, 90};
    private static final int PICK_FILE = 10, STORAGE = 11;

    private WebView web;
    private ProgressBar progress;
    private boolean earlyScript, shown;
    private SharedPreferences prefs;
    private String script;
    private FrameLayout root;
    private SwipeRefreshLayout pull;
    private ImageView logo;
    private volatile boolean pullAllowed;
    private ValueCallback<Uri[]> fileCallback;
    private File pendingUpdate; // downloaded, waiting for "allow installs from this app"

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle state) {
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        if (!on("darkMode")) setTheme(R.style.AppTheme_Light); // else the theme follows the device (values-night)
        super.onCreate(state);
        // Draw under the status and navigation bars (Android 15+ always does), and pad the page clear of them.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        script = readAsset("quiet.js");
        int page = dark() ? Color.BLACK : Color.WHITE;

        // Lets a PC with USB/wireless debugging switched on inspect the page, to fix the hiding when Instagram changes.
        WebView.setWebContentsDebuggingEnabled(Settings.Global.getInt(getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1
                || Settings.Global.getInt(getContentResolver(), "adb_wifi_enabled", 0) == 1);
        web = new WebView(this);
        web.setBackgroundColor(page);
        web.setAlpha(0f); // faded in once Instagram's page has drawn
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(false);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(Color.parseColor("#E1306C")));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(page);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
        this.root = root;
        // Quiet Feed's mark in the middle while Instagram loads, instead of a blank screen.
        logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        int logoSize = (int) (72 * getResources().getDisplayMetrics().density);
        root.addView(logo, new FrameLayout.LayoutParams(logoSize, logoSize, Gravity.CENTER));
        pull = new SwipeRefreshLayout(this);
        // Must be MATCH_PARENT: with the default (wrap content) the page sees a screen height of 0 ("100vh" = 0),
        // and Reels, which are sized by it, collapse to black.
        pull.addView(web, new android.view.ViewGroup.LayoutParams(-1, -1));
        pull.setColorSchemeColors(Color.parseColor("#E1306C"));
        pull.setOnChildScrollUpCallback((parent, child) -> !pullAllowed); // the page says when it's at the top
        pull.setOnRefreshListener(() -> {
            web.reload();
            pull.postDelayed(() -> pull.setRefreshing(false), 1500);
        });
        root.addView(pull);
        addGear(root);
        int barHeight = (int) (3 * getResources().getDisplayMetrics().density);
        root.addView(progress, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, barHeight, Gravity.TOP));
        progress.setScaleY(2f);
        setContentView(root);
        paintBars(page);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Bridge(), "QuietApp");
        // Hide the stories before Instagram draws them, where the WebView supports it; else after each page loads.
        earlyScript = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
        if (earlyScript) WebViewCompat.addDocumentStartJavaScript(web, script, Collections.singleton("https://www.instagram.com"));

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String url = req.getUrl().toString();
                if (Links.isInApp(url)) return blockStories(url);
                openOutside(url); // other sites go to the phone's browser
                return true;
            }

            @Override
            public void onPageCommitVisible(WebView v, String url) {
                inject();
                matchBars();
                if (!shown) {
                    shown = true;
                    web.animate().alpha(1f).setDuration(220).start();
                    logo.animate().alpha(0f).setDuration(220).withEndAction(() -> logo.setVisibility(View.GONE)).start();
                }
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                inject();
                pull.setRefreshing(false);
                CookieManager.getInstance().flush(); // keep the login
            }

            @Override
            public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
                // Instagram changes pages without loading new ones: catch a story opened that way.
                if (blockStories(url)) {
                    if (v.canGoBack()) v.goBack(); else v.loadUrl(HOME);
                }
                v.postDelayed(FeedActivity.this::matchBars, 300); // e.g. dark Reels vs. the white feed
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                progress.setProgress(p, true);
                if (p >= 100) progress.animate().alpha(0f).setDuration(250).start();
                else if (progress.getAlpha() < 1f) progress.animate().alpha(1f).setDuration(120).start();
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    startActivityForResult(params.createIntent(), PICK_FILE);
                } catch (ActivityNotFoundException e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });

        String link = linkIn(getIntent());
        if (link != null) web.loadUrl(link);
        else if (state != null) web.restoreState(state);
        else web.loadUrl(HOME);
        if (!handleShortcut(getIntent())) checkForUpdate(false);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String link = linkIn(intent);
        if (link != null) web.loadUrl(link);
        else handleShortcut(intent);
    }

    /** An instagram.com link opened from another app (when "Open Instagram links in Quiet Feed" is on). */
    private static String linkIn(Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction()) || intent.getData() == null) return null;
        String url = intent.getData().toString();
        return Links.isInApp(url) ? url : null;
    }

    private boolean dark() {
        return on("darkMode") && (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** The long-press shortcuts on the app icon. */
    private boolean handleShortcut(Intent intent) {
        String a = intent == null ? null : intent.getAction();
        if ("com.example.igwrapper.SETTINGS".equals(a)) { openSettings(); return true; }
        if ("com.example.igwrapper.UPDATE".equals(a)) { checkForUpdate(true); return true; }
        return false;
    }

    /** Give the strips behind the status and navigation bars the page's own background colour. */
    private void matchBars() {
        String url = web.getUrl(), path = url == null ? null : Uri.parse(url).getPath();
        if (path != null && path.startsWith("/reels")) { paintBars(Color.BLACK); return; } // full-screen video
        web.evaluateJavascript("(function(){var b=getComputedStyle(document.body||document.documentElement).backgroundColor;"
                + "if(/rgba\\(0, 0, 0, 0\\)|transparent/.test(b))b=getComputedStyle(document.documentElement).backgroundColor;return b})()", r -> {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("rgba?\\((\\d+), (\\d+), (\\d+)(, ([\\d.]+))?").matcher(r == null ? "" : r);
            if (!m.find() || (m.group(5) != null && Float.parseFloat(m.group(5)) < 0.5f)) return;
            paintBars(Color.rgb(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))));
        });
    }

    private void paintBars(int color) {
        root.setBackgroundColor(color);
        boolean light = (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000 > 140;
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.setAppearanceLightStatusBars(light);
        c.setAppearanceLightNavigationBars(light);
    }

    // The four "hide" switches were stored as "show" settings in versions 10 and 11: keep reading those.
    private static String legacy(String key) {
        switch (key) {
            case "hideStories": return "showStories";
            case "hideAds": return "show_ads";
            case "hideSuggestedPosts": return "show_suggestedPosts";
            case "hidePeople": return "show_suggestedPeople";
            default: return null;
        }
    }

    private boolean on(String key) {
        String old = legacy(key);
        if (old != null) return !prefs.getBoolean(old, false);
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return prefs.getBoolean("f_" + key, DEFAULTS[i]);
        return false;
    }

    private void set(String key, boolean value) {
        String old = legacy(key);
        prefs.edit().putBoolean(old != null ? old : "f_" + key, old != null ? !value : value).apply();
    }

    private int limitMinutes() { return prefs.getInt("limitMinutes", 20); }

    private String flags() {
        JSONObject o = new JSONObject();
        try {
            for (String k : KEYS) o.put(k, on(k));
            o.put("limitMinutes", limitMinutes());
        } catch (JSONException ignored) { }
        return o.toString();
    }

    private void openSettings() {
        boolean[] checked = new boolean[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) checked[i] = on(KEYS[i]);
        new AlertDialog.Builder(this)
                .setTitle("Quiet Feed settings")
                .setMultiChoiceItems(LABELS, checked, (d, which, value) -> {
                    String key = KEYS[which];
                    set(key, value);
                    if (key.equals("darkMode")) { d.dismiss(); recreate(); return; }
                    if (key.equals("openLinks")) setOpenLinks(value);
                    inject(); // takes effect on the page right away
                })
                .setPositiveButton("Done", null)
                .setNeutralButton("Reels limit: " + limitMinutes() + " min", (d, w) -> pickLimit())
                .setNegativeButton("Check for updates", (d, w) -> checkForUpdate(true))
                .show();
    }

    private void pickLimit() {
        String[] names = new String[LIMITS.length];
        int current = 0;
        for (int i = 0; i < LIMITS.length; i++) {
            names[i] = LIMITS[i] + " minutes a day";
            if (LIMITS[i] == limitMinutes()) current = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Reels daily time limit")
                .setSingleChoiceItems(names, current, (d, which) -> {
                    prefs.edit().putInt("limitMinutes", LIMITS[which]).apply();
                    if (!on("reelsLimit")) set("reelsLimit", true);
                    inject();
                    d.dismiss();
                    openSettings();
                })
                .show();
    }

    /** The Settings button: a small gear floating over the page. Tap it for Settings; drag it out of the way
     *  if it covers something (its place is remembered). */
    @SuppressLint("ClickableViewAccessibility")
    private void addGear(FrameLayout parent) {
        float dp = getResources().getDisplayMetrics().density;
        int size = (int) (40 * dp), pad = (int) (9 * dp);
        ImageView gear = new ImageView(this);
        gear.setImageResource(R.drawable.ic_gear);
        gear.setPadding(pad, pad, pad, pad);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(Color.argb(150, 0, 0, 0));
        gear.setBackground(bg);
        gear.setElevation(4 * dp);
        gear.setContentDescription("Quiet Feed settings");
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.START);
        parent.addView(gear, lp);
        // Starts at the top right; afterwards wherever it was last dropped (as a fraction of the screen).
        parent.post(() -> placeGear(gear, parent, prefs.getFloat("gearX", 1f), prefs.getFloat("gearY", 0f)));
        // Again whenever the screen changes size or the system bars move (rotation, keyboard).
        parent.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                v.post(() -> placeGear(gear, parent, prefs.getFloat("gearX", 1f), prefs.getFloat("gearY", 0f))));
        float[] down = new float[4];
        boolean[] dragged = new boolean[1];
        gear.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawX(); down[1] = e.getRawY(); down[2] = v.getX(); down[3] = v.getY();
                    dragged[0] = false;
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - down[0], dy = e.getRawY() - down[1];
                    if (!dragged[0] && Math.hypot(dx, dy) < 12 * dp) return true;
                    dragged[0] = true;
                    v.setX(clamp(down[2] + dx, freeX(parent), parent.getWidth() - parent.getPaddingRight() - v.getWidth()));
                    v.setY(clamp(down[3] + dy, parent.getPaddingTop(), parent.getHeight() - parent.getPaddingBottom() - v.getHeight()));
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                    if (dragged[0]) {
                        float w = parent.getWidth() - parent.getPaddingRight() - v.getWidth() - freeX(parent);
                        float h = parent.getHeight() - parent.getPaddingBottom() - v.getHeight() - parent.getPaddingTop();
                        prefs.edit().putFloat("gearX", w <= 0 ? 1f : (v.getX() - freeX(parent)) / w)
                                .putFloat("gearY", h <= 0 ? 0f : (v.getY() - parent.getPaddingTop()) / h).apply();
                    } else {
                        v.performClick();
                        openSettings();
                    }
                    return true;
            }
            return false;
        });
    }

    private static float freeX(FrameLayout parent) { return parent.getPaddingLeft(); }

    private static float clamp(float v, float min, float max) { return Math.max(min, Math.min(max, v)); }

    private void placeGear(View gear, FrameLayout parent, float fx, float fy) {
        float margin = 10 * getResources().getDisplayMetrics().density;
        float minX = parent.getPaddingLeft() + margin, maxX = parent.getWidth() - parent.getPaddingRight() - gear.getWidth() - margin;
        float minY = parent.getPaddingTop() + margin, maxY = parent.getHeight() - parent.getPaddingBottom() - gear.getHeight() - margin;
        if (maxX < minX || maxY < minY) return;
        gear.setX(minX + (maxX - minX) * clamp(fx, 0, 1));
        gear.setY(minY + (maxY - minY) * clamp(fy, 0, 1));
    }

    /** A quick upward swipe on the page, the same as a finger: Reels auto-scroll uses it. */
    private void swipeUp() {
        int w = web.getWidth(), h = web.getHeight();
        if (w == 0 || h == 0) return;
        float x = w * 0.6f, from = h * 0.75f, to = h * 0.3f;
        long start = android.os.SystemClock.uptimeMillis();
        int steps = 8;
        web.dispatchTouchEvent(android.view.MotionEvent.obtain(start, start, android.view.MotionEvent.ACTION_DOWN, x, from, 0));
        for (int i = 1; i <= steps; i++) {
            float y = from + (to - from) * i / steps;
            long t = start + i * 15L;
            int action = i == steps ? android.view.MotionEvent.ACTION_UP : android.view.MotionEvent.ACTION_MOVE;
            web.postDelayed(() -> web.dispatchTouchEvent(android.view.MotionEvent.obtain(start, t, action, x, y, 0)), i * 15L);
        }
    }

    /** Seconds of Reels watched today, after adding the given seconds. */
    private synchronized int reelsTick(int seconds) {
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        int used = today.equals(prefs.getString("reelsDay", "")) ? prefs.getInt("reelsUsed", 0) : 0;
        used += Math.max(0, Math.min(seconds, 10));
        prefs.edit().putString("reelsDay", today).putInt("reelsUsed", used).apply();
        return used;
    }

    /** Lets Android offer Quiet Feed for instagram.com links. Android 12+ also wants the app's "Open supported links". */
    private void setOpenLinks(boolean value) {
        getPackageManager().setComponentEnabledSetting(new ComponentName(this, getPackageName() + ".LinkAlias"),
                value ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
        if (value && Build.VERSION.SDK_INT >= 31) {
            new AlertDialog.Builder(this)
                    .setTitle("One more step")
                    .setMessage("On the next screen, turn on \"Open supported links\" and tick instagram.com.")
                    .setPositiveButton("Open", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:" + getPackageName())));
                        } catch (ActivityNotFoundException ignored) { }
                    })
                    .setNegativeButton("Later", null)
                    .show();
        }
    }

    /** Saves a photo or video to the gallery (Pictures or Movies / Quiet Feed). */
    private void download(String url, String name, boolean video) {
        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, STORAGE);
            Toast.makeText(this, "Allow storage, then tap Save again", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url))
                    .setTitle(name)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES,
                            "Quiet Feed/" + name.replaceAll("[^A-Za-z0-9._-]", "_"));
            if (Build.VERSION.SDK_INT < 29) r.allowScanningByMediaScanner();
            ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
            Toast.makeText(this, video ? "Saving the video to Movies / Quiet Feed" : "Saving to Pictures / Quiet Feed", Toast.LENGTH_SHORT).show();
        } catch (RuntimeException e) {
            Toast.makeText(this, "Couldn't save this one", Toast.LENGTH_SHORT).show();
        }
    }

    /** True (and a short note) when stories are hidden and this link would open one. */
    private boolean blockStories(String url) {
        String path = Uri.parse(url).getPath();
        if (!on("hideStories") || path == null || !path.startsWith("/stories/")) return false;
        Toast.makeText(this, "Stories are hidden. Turn them on in Settings.", Toast.LENGTH_SHORT).show();
        return true;
    }

    private void inject() {
        // With the early script the page already has it: just re-check. Otherwise add it now.
        web.evaluateJavascript(earlyScript ? "window.__quiet&&window.__quiet.apply()" : script, null);
    }

    private void openOutside(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (ActivityNotFoundException ignored) { }
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            return Updater.read(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private final class Bridge {
        @JavascriptInterface
        public String flags() { return FeedActivity.this.flags(); }

        @JavascriptInterface
        public void top(boolean atTop) { pullAllowed = atTop; }

        @JavascriptInterface
        public void swipeUp() { runOnUiThread(FeedActivity.this::swipeUp); }

        @JavascriptInterface
        public int reelsTick(int seconds) { return FeedActivity.this.reelsTick(seconds); }

        @JavascriptInterface
        public void save(String url, String name, boolean video) {
            if (url != null && url.startsWith("https://")) runOnUiThread(() -> download(url, name, video));
        }

        @JavascriptInterface
        public void toast(String message) {
            runOnUiThread(() -> Toast.makeText(FeedActivity.this, message, Toast.LENGTH_SHORT).show());
        }

        @JavascriptInterface
        public void blocked() {
            runOnUiThread(() -> Toast.makeText(FeedActivity.this, "Stories are hidden. Turn them on in Settings.", Toast.LENGTH_SHORT).show());
        }
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == PICK_FILE && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data));
            fileCallback = null;
            return;
        }
        super.onActivityResult(request, result, data);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingUpdate != null && Updater.canInstall(this)) {
            Updater.install(this, pendingUpdate);
            pendingUpdate = null;
        }
    }

    private void checkForUpdate(boolean asked) {
        Bg.run(this, () -> {
            try { return Updater.check(BuildConfig.VERSION_CODE); } catch (Exception e) { return null; } // offline: try next launch
        }, u -> {
            if (u == null) {
                if (asked) Toast.makeText(this, "You have the newest version (" + BuildConfig.VERSION_CODE + ")", Toast.LENGTH_SHORT).show();
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Update available")
                    .setMessage("Version " + u.code + " is ready (you have " + BuildConfig.VERSION_CODE + "). You stay logged in.")
                    .setPositiveButton("Update", (d, w) -> downloadUpdate(u))
                    .setNegativeButton("Later", null)
                    .show();
        }, null);
    }

    private void downloadUpdate(Updater.Update u) {
        AlertDialog progress = new AlertDialog.Builder(this).setTitle("Downloading update").setMessage("0%").setCancelable(false).show();
        Bg.run(this, () -> Updater.download(this, u.url, p -> runOnUiThread(() -> progress.setMessage(p + "%"))), f -> {
            if (!Updater.install(this, f)) {
                pendingUpdate = f;
                Toast.makeText(this, "Allow installs from Quiet Feed, then come back", Toast.LENGTH_LONG).show();
            }
        }, progress::dismiss);
    }
}
