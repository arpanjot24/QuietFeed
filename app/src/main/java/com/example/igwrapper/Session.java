package com.example.igwrapper;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.CookieManager;
import android.webkit.WebSettings;

/** Login cookies (shared with the login WebView) and the app's settings. */
final class Session {
    static final String SITE = "https://www.instagram.com";
    static String userAgent = "";
    private static SharedPreferences prefs;

    static void init(Context c) {
        if (prefs != null) return;
        prefs = c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
        userAgent = WebSettings.getDefaultUserAgent(c); // same browser identity the login page used
    }

    static String cookies() {
        String c = CookieManager.getInstance().getCookie(SITE);
        return c == null ? "" : c;
    }

    static String cookie(String name) {
        for (String part : cookies().split(";\\s*")) if (part.startsWith(name + "=")) return part.substring(name.length() + 1);
        return "";
    }

    static boolean loggedIn() { return !cookie("sessionid").isEmpty(); }

    static void logout(Runnable done) {
        CookieManager.getInstance().removeAllCookies(ok -> { CookieManager.getInstance().flush(); done.run(); });
    }

    static boolean sendSeen() { return prefs.getBoolean("sendSeen", false); }
    static void setSendSeen(boolean on) { prefs.edit().putBoolean("sendSeen", on).apply(); }
}
