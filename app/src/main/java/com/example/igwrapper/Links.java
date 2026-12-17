package com.example.igwrapper;

import java.net.URI;

/** Decides which links stay in the app; everything else opens in the phone's browser. */
final class Links {
    private static final String[] IN_APP = {"instagram.com", "facebook.com"}; // facebook.com: "Log in with Facebook"

    static boolean isInApp(String url) {
        try {
            URI u = new URI(url);
            String host = u.getHost();
            if (!"https".equals(u.getScheme()) || host == null) return false;
            for (String h : IN_APP) if (host.equals(h) || host.endsWith("." + h)) return true;
        } catch (Exception ignored) { }
        return false;
    }

    private static final String[] AUTH_STEPS = {"/accounts/login", "/accounts/signup", "/accounts/emailsignup",
            "/accounts/password", "/challenge", "/two_factor", "/auth_platform", "/checkpoint"};

    /** Any Instagram page past the login, captcha and code steps. */
    static boolean isPastLogin(String url) {
        try {
            URI u = new URI(url);
            String path = u.getPath() == null ? "" : u.getPath();
            if (!isInApp(url) || !u.getHost().endsWith("instagram.com")) return false;
            for (String step : AUTH_STEPS) if (path.startsWith(step)) return false;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isWeb(String url) {
        return url.startsWith("https://") || url.startsWith("http://");
    }
}
