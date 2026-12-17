package com.example.igwrapper;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.junit.Test;

public class UpdaterTest {
    private static String rel(String tag, String extra, String asset) {
        return "{\"tag_name\":\"" + tag + "\"" + extra + ",\"assets\":[{\"browser_download_url\":\"" + asset + "\"}]}";
    }

    @Test public void picksNewestQuietFeedReleaseOnly() throws Exception {
        JSONArray r = new JSONArray("[" + String.join(",",
                rel("v50", "", "https://x/GK-Prep.apk"),                       // GK Prep: ignored
                rel("quiet-feed-v9", ",\"prerelease\":true", "https://x/9.apk"), // not final
                rel("quiet-feed-v8", "", "https://x/notes.txt"),               // no APK
                rel("quiet-feed-v6", "", "https://x/6.apk"),
                rel("quiet-feed-v7", "", "https://x/7.apk")) + "]");
        Updater.Update u = Updater.newest(r, 5);
        assertEquals(7, u.code);
        assertEquals("https://x/7.apk", u.url);
        assertNull(Updater.newest(r, 7));
    }
}
