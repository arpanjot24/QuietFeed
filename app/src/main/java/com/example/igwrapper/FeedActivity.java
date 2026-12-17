package com.example.igwrapper;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Menu;
import android.view.MenuItem;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/** instagram.com with the stories bar and sponsored posts hidden. Stories come back from the menu. */
public class FeedActivity extends Activity {
    private static final String HOME = "https://www.instagram.com/";
    private static final int STORIES = 1, RELOAD = 2, UPDATE = 3;
    private static final int PICK_FILE = 10;

    private WebView web;
    private SharedPreferences prefs;
    private String script;
    private ValueCallback<Uri[]> fileCallback;
    private File pendingUpdate; // downloaded, waiting for "allow installs from this app"

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("Quiet Feed");
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        script = readAsset("quiet.js");

        // Lets a PC with USB/wireless debugging switched on inspect the page, to fix the hiding when Instagram changes.
        WebView.setWebContentsDebuggingEnabled(Settings.Global.getInt(getContentResolver(), Settings.Global.ADB_ENABLED, 0) == 1
                || Settings.Global.getInt(getContentResolver(), "adb_wifi_enabled", 0) == 1);
        web = new WebView(this);
        setContentView(web);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Bridge(), "QuietApp");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String url = req.getUrl().toString();
                if (Links.isInApp(url)) return blockStories(url);
                openOutside(url); // other sites go to the phone's browser
                return true;
            }

            @Override
            public void onPageCommitVisible(WebView v, String url) { inject(); }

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
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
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
        checkForUpdate(false);
    }

    private boolean showStories() { return prefs.getBoolean("showStories", false); }

    /** True (and a short note) when stories are hidden and this link would open one. */
    private boolean blockStories(String url) {
        String path = Uri.parse(url).getPath();
        if (showStories() || path == null || !path.startsWith("/stories/")) return false;
        Toast.makeText(this, "Stories are hidden. Turn them on from the menu.", Toast.LENGTH_SHORT).show();
        return true;
    }

    private void inject() {
        web.evaluateJavascript("window.__quietShowStories=" + showStories() + ";" + script, null);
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
        public void blocked() {
            runOnUiThread(() -> Toast.makeText(FeedActivity.this, "Stories are hidden. Turn them on from the menu.", Toast.LENGTH_SHORT).show());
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

    @Override
    public boolean onCreateOptionsMenu(Menu m) {
        m.add(0, STORIES, 0, "Show stories").setCheckable(true).setChecked(showStories());
        m.add(0, RELOAD, 0, "Reload");
        m.add(0, UPDATE, 0, "Check for updates");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case STORIES:
                prefs.edit().putBoolean("showStories", !showStories()).apply();
                item.setChecked(showStories());
                inject();
                return true;
            case RELOAD: web.reload(); return true;
            case UPDATE: checkForUpdate(true); return true;
        }
        return super.onOptionsItemSelected(item);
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
