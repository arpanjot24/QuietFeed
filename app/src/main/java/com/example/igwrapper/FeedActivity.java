package com.example.igwrapper;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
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
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;

/** instagram.com with the stories bar and sponsored posts hidden. Stories come back from the menu. */
public class FeedActivity extends Activity {
    private static final String HOME = "https://www.instagram.com/";
    // What the page script can hide, with the switch labels in Settings. All hidden at first.
    private static final String[] KINDS = {"stories", "ads", "suggestedPosts", "suggestedPeople"};
    private static final String[] LABELS = {"Show stories", "Show ads", "Show suggested posts", "Show people to follow"};
    private static final int PICK_FILE = 10;

    private WebView web;
    private ProgressBar progress;
    private boolean earlyScript, shown;
    private SharedPreferences prefs;
    private String script;
    private FrameLayout root;
    private ValueCallback<Uri[]> fileCallback;
    private File pendingUpdate; // downloaded, waiting for "allow installs from this app"

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Draw under the status and navigation bars (Android 15+ always does), and pad the page clear of them.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        script = readAsset("quiet.js");

        // Lets a PC with USB/wireless debugging switched on inspect the page, to fix the hiding when Instagram changes.
        WebView.setWebContentsDebuggingEnabled(Settings.Global.getInt(getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1
                || Settings.Global.getInt(getContentResolver(), "adb_wifi_enabled", 0) == 1);
        web = new WebView(this);
        web.setBackgroundColor(Color.WHITE);
        web.setAlpha(0f); // faded in once Instagram's page has drawn
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(false);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(Color.parseColor("#E1306C")));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
        this.root = root;
        root.addView(web);
        int barHeight = (int) (3 * getResources().getDisplayMetrics().density);
        root.addView(progress, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, barHeight, Gravity.TOP));
        progress.setScaleY(2f);
        setContentView(root);
        paintBars(Color.WHITE);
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
                if (!shown) { shown = true; web.animate().alpha(1f).setDuration(220).start(); }
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                inject();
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

        if (state != null) web.restoreState(state);
        else web.loadUrl(HOME);
        if (!handleShortcut(getIntent())) checkForUpdate(false);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleShortcut(intent);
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

    /** Whether the user switched this kind back on in Settings. */
    private boolean show(String kind) {
        if (kind.equals("stories")) return prefs.getBoolean("showStories", false); // name kept from version 10
        return prefs.getBoolean("show_" + kind, false);
    }

    private void setShow(String kind, boolean on) {
        prefs.edit().putBoolean(kind.equals("stories") ? "showStories" : "show_" + kind, on).apply();
    }

    private void openSettings() {
        boolean[] checked = new boolean[KINDS.length];
        for (int i = 0; i < KINDS.length; i++) checked[i] = show(KINDS[i]);
        new AlertDialog.Builder(this)
                .setTitle("Settings")
                .setMultiChoiceItems(LABELS, checked, (d, which, on) -> {
                    setShow(KINDS[which], on);
                    inject(); // takes effect on the page right away
                })
                .setPositiveButton("Done", null)
                .show();
    }

    /** True (and a short note) when stories are hidden and this link would open one. */
    private boolean blockStories(String url) {
        String path = Uri.parse(url).getPath();
        if (show("stories") || path == null || !path.startsWith("/stories/")) return false;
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
        public boolean show(String kind) { return FeedActivity.this.show(kind); }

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
