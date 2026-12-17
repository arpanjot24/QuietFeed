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

    /** Logged-in landing pages: the feed, or the "save your login info?" prompt. */
    static boolean isHome(String url) {
        try {
            URI u = new URI(url);
            String path = u.getPath() == null ? "" : u.getPath();
            return isInApp(url) && u.getHost().endsWith("instagram.com")
                    && (path.isEmpty() || path.equals("/") || path.startsWith("/accounts/onetap"));
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isWeb(String url) {
        return url.startsWith("https://") || url.startsWith("http://");
    }
}
