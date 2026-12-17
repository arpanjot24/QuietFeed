package com.example.igwrapper;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Checks GitHub for a newer Quiet Feed release, downloads it and opens Android's installer. */
final class Updater {
    static final String REPO = "arpanjot24/QuietFeed";
    // Releases are tagged quiet-feed-vN, N = versionCode.
    static final String TAG = "quiet-feed-v";

    static final class Update {
        final int code;
        final String url;
        Update(int code, String url) { this.code = code; this.url = url; }
    }

    interface Progress { void percent(int p); }

    /** The newest release newer than `current`, or null. */
    static Update check(int current) throws IOException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + REPO + "/releases?per_page=50").openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "quiet-feed-updater");
            if (c.getResponseCode() != 200) throw new IOException("GitHub answered " + c.getResponseCode());
            return newest(new JSONArray(read(c.getInputStream())), current);
        } finally {
            c.disconnect();
        }
    }

    static Update newest(JSONArray releases, int current) {
        Update best = null;
        for (int i = 0; i < releases.length(); i++) {
            JSONObject r = releases.optJSONObject(i);
            if (r == null || r.optBoolean("draft") || r.optBoolean("prerelease")) continue;
            String tag = r.optString("tag_name");
            if (!tag.startsWith(TAG)) continue;
            int code;
            try { code = Integer.parseInt(tag.substring(TAG.length())); } catch (NumberFormatException e) { continue; }
            if (code <= current || (best != null && code <= best.code)) continue;
            JSONArray assets = r.optJSONArray("assets");
            for (int a = 0; assets != null && a < assets.length(); a++) {
                JSONObject asset = assets.optJSONObject(a);
                String url = asset == null || asset.isNull("browser_download_url") ? null : asset.optString("browser_download_url");
                if (url != null && url.endsWith(".apk")) { best = new Update(code, url); break; }
            }
        }
        return best;
    }

    static File download(Activity a, String url, Progress p) throws IOException {
        File f = new File(a.getCacheDir(), "apk/update.apk");
        //noinspection ResultOfMethodCallIgnored
        f.getParentFile().mkdirs();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(); // follows GitHub's https redirect
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            if (c.getResponseCode() != 200) throw new IOException("download answered " + c.getResponseCode());
            long total = c.getContentLengthLong(), done = 0;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[64 * 1024];
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    done += n;
                    if (total > 0) p.percent((int) (done * 100 / total));
                }
            }
            return f;
        } finally {
            c.disconnect();
        }
    }

    static boolean canInstall(Activity a) {
        return Build.VERSION.SDK_INT < 26 || a.getPackageManager().canRequestPackageInstalls();
    }

    /** Opens the installer; if installs from this app aren't allowed yet, opens that setting instead and returns false. */
    static boolean install(Activity a, File f) {
        if (!canInstall(a)) {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            return false;
        }
        Uri uri = FileProvider.getUriForFile(a, a.getPackageName() + ".fileprovider", f);
        a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        return true;
    }

    static String read(InputStream in) throws IOException {
        try (InputStream i = in) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = i.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }
}
