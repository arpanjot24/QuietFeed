package com.example.igwrapper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Talks to the same endpoints instagram.com's own web page uses, with the logged-in cookies.
 * shortcut: these are unofficial endpoints; when Instagram changes them, this file is what to update.
 */
final class Api {
    static final class AuthException extends IOException {
        AuthException() { super("Please log in again"); }
    }

    /** Instagram wants a security check (captcha, code): show its page, keep the login. */
    static final class CheckException extends IOException {
        final String url;
        CheckException(String url) { super("Instagram wants a security check"); this.url = url; }
    }

    static final class Media {
        final String image, video;
        Media(String image, String video) { this.image = image; this.video = video; }
        boolean isVideo() { return video != null; }
    }

    static final class Post {
        String id, user, avatar, caption;
        long likes;
        boolean liked;
        final List<Media> media = new ArrayList<>();
    }

    static final class Reel {
        String id, ownerId, user, avatar;
        boolean unseen;
    }

    static final class Story {
        String pk;
        long takenAt;
        Media media;
    }

    static final class Page {
        final List<Post> posts;
        final String next; // null = no more pages
        Page(List<Post> posts, String next) { this.posts = posts; this.next = next; }
    }

    // ---------- requests ----------

    static Page timeline(String maxId) throws IOException, JSONException {
        String form = maxId == null ? "reason=cold_start_fetch" : "reason=pagination&max_id=" + enc(maxId);
        return parseTimeline(new JSONObject(request("POST", "/api/v1/feed/timeline/", form)));
    }

    static List<Reel> reelsTray() throws IOException, JSONException {
        return parseTray(new JSONObject(request("GET", "/api/v1/feed/reels_tray/", null)));
    }

    static List<Story> reel(String reelId) throws IOException, JSONException {
        return parseReel(new JSONObject(request("GET", "/api/v1/feed/reels_media/?reel_ids=" + enc(reelId), null)), reelId);
    }

    static void like(String mediaId, boolean like) throws IOException {
        request("POST", "/api/v1/web/likes/" + enc(mediaId) + (like ? "/like/" : "/unlike/"), "");
    }

    /** Tells Instagram you watched a story. Only called when the user turned that on. */
    static void markSeen(Reel r, Story s) throws IOException {
        request("POST", "/api/v1/stories/reel/seen/",
                "reelMediaId=" + enc(s.pk) + "&reelMediaOwnerId=" + enc(r.ownerId) + "&reelId=" + enc(r.id)
                        + "&reelMediaTakenAt=" + s.takenAt + "&viewSeenAt=" + System.currentTimeMillis() / 1000);
    }

    private static String request(String method, String path, String form) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(Session.SITE + path).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Cookie", Session.cookies());
            c.setRequestProperty("X-CSRFToken", Session.cookie("csrftoken"));
            c.setRequestProperty("X-IG-App-ID", "936619743392459"); // the id instagram.com's web page sends
            c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
            c.setRequestProperty("User-Agent", Session.userAgent);
            c.setRequestProperty("Referer", Session.SITE + "/");
            if (form != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                try (OutputStream out = c.getOutputStream()) { out.write(form.getBytes(StandardCharsets.UTF_8)); }
            }
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String to = String.valueOf(c.getHeaderField("Location"));
                if (to.contains("/accounts/login")) throw new AuthException();
                if (to.contains("challenge") || to.contains("checkpoint")) throw new CheckException(to);
                throw new IOException("Instagram answered " + code + " → " + to);
            }
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = in == null ? "" : read(in);
            if (code == 401 || body.contains("\"login_required\"")) throw new AuthException();
            if (body.contains("checkpoint_required") || body.contains("challenge_required")) {
                String url = null;
                try { url = str(new JSONObject(body), "checkpoint_url"); } catch (JSONException ignored) { }
                throw new CheckException(url != null && url.startsWith("https://") ? url : Session.SITE + "/");
            }
            if (code >= 400) throw new IOException("Instagram answered " + code + ": " + body.substring(0, Math.min(150, body.length())));
            return body;
        } finally {
            c.disconnect();
        }
    }

    static String read(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = i.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static String enc(String s) throws IOException { return URLEncoder.encode(s, "UTF-8"); }

    // ---------- parsing (pure, unit-tested) ----------

    static Page parseTimeline(JSONObject o) {
        List<Post> out = new ArrayList<>();
        JSONArray items = o.has("feed_items") ? o.optJSONArray("feed_items") : o.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            // Suggestions, "you're all caught up" markers etc. have no media_or_ad and are skipped too.
            JSONObject m = it.has("media_or_ad") ? it.optJSONObject("media_or_ad") : it.has("media_type") ? it : null;
            if (m == null || isAd(m)) continue;
            Post p = parsePost(m);
            if (p != null) out.add(p);
        }
        String next = o.optBoolean("more_available", false) ? str(o, "next_max_id") : null;
        return new Page(out, next);
    }

    static boolean isAd(JSONObject m) {
        return m.has("ad_id") || m.has("ad_action") || m.has("injected") || "ad".equals(str(m, "product_type"));
    }

    static Post parsePost(JSONObject m) {
        Post p = new Post();
        p.id = str(m, "pk") != null ? str(m, "pk") : str(m, "id");
        JSONObject u = m.has("user") ? m.optJSONObject("user") : m.optJSONObject("owner");
        p.user = str(u, "username");
        p.avatar = str(u, "profile_pic_url");
        p.caption = str(m.optJSONObject("caption"), "text");
        p.likes = m.optLong("like_count");
        p.liked = m.optBoolean("has_liked");
        JSONArray car = m.optJSONArray("carousel_media");
        if (car == null) addMedia(p.media, m);
        else for (int i = 0; i < car.length(); i++) addMedia(p.media, car.optJSONObject(i));
        return p.id == null || p.media.isEmpty() ? null : p;
    }

    static List<Reel> parseTray(JSONObject o) {
        List<Reel> out = new ArrayList<>();
        JSONArray tray = o.optJSONArray("tray");
        for (int i = 0; tray != null && i < tray.length(); i++) {
            JSONObject r = tray.optJSONObject(i);
            if (r == null || str(r, "id") == null || isAd(r)) continue;
            JSONObject u = r.optJSONObject("user");
            Reel x = new Reel();
            x.id = str(r, "id");
            x.ownerId = str(u, "pk") != null ? str(u, "pk") : x.id;
            x.user = str(u, "username");
            x.avatar = str(u, "profile_pic_url");
            x.unseen = r.optLong("latest_reel_media") > r.optLong("seen");
            out.add(x);
        }
        return out;
    }

    static List<Story> parseReel(JSONObject o, String reelId) {
        JSONObject reels = o.optJSONObject("reels");
        JSONObject reel = reels == null ? null : reels.optJSONObject(reelId);
        JSONArray list = o.optJSONArray("reels_media");
        if (reel == null && list != null && list.length() > 0) reel = list.optJSONObject(0);
        List<Story> out = new ArrayList<>();
        JSONArray items = reel == null ? null : reel.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null || isAd(it)) continue;
            List<Media> m = new ArrayList<>();
            addMedia(m, it);
            if (m.isEmpty()) continue;
            Story s = new Story();
            s.pk = str(it, "pk");
            s.takenAt = it.optLong("taken_at");
            s.media = m.get(0);
            out.add(s);
        }
        return out;
    }

    private static void addMedia(List<Media> out, JSONObject m) {
        if (m == null) return;
        JSONObject iv = m.optJSONObject("image_versions2");
        JSONArray candidates = iv == null ? null : iv.optJSONArray("candidates");
        String image = candidates == null || candidates.length() == 0 ? null : str(candidates.optJSONObject(0), "url");
        JSONArray vv = m.optJSONArray("video_versions");
        String video = vv == null || vv.length() == 0 ? null : str(vv.optJSONObject(0), "url");
        if (image != null || video != null) out.add(new Media(image, video));
    }

    /** Field as a string, or null when missing or JSON null. */
    static String str(JSONObject o, String key) {
        return o == null || o.isNull(key) ? null : o.opt(key).toString();
    }
}
