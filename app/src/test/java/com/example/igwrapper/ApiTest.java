package com.example.igwrapper;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

public class ApiTest {
    private static String img(String url) { return "\"image_versions2\":{\"candidates\":[{\"url\":\"" + url + "\"}]}"; }

    @Test public void timelineDropsAdsAndNonPosts() throws Exception {
        JSONObject o = new JSONObject("{\"more_available\":true,\"next_max_id\":\"abc\",\"feed_items\":["
                + "{\"media_or_ad\":{\"pk\":1,\"ad_id\":\"9\",\"user\":{\"username\":\"brand\"}," + img("ad.jpg") + "}},"
                + "{\"suggested_users\":{}},"
                + "{\"media_or_ad\":{\"pk\":2,\"user\":{\"username\":\"amy\"},\"caption\":null,\"like_count\":5," + img("a.jpg") + "}},"
                + "{\"media_or_ad\":{\"pk\":3,\"user\":{\"username\":\"bo\"},\"caption\":{\"text\":\"hi\"},\"carousel_media\":["
                + "{" + img("c1.jpg") + "},{" + img("c2.jpg") + ",\"video_versions\":[{\"url\":\"c2.mp4\"}]}]}},"
                + "{\"media_or_ad\":{\"pk\":4,\"injected\":{},\"user\":{\"username\":\"sponsor\"}," + img("x.jpg") + "}}"
                + "]}");
        Api.Page page = Api.parseTimeline(o);
        assertEquals(2, page.posts.size());
        assertEquals("abc", page.next);

        Api.Post amy = page.posts.get(0);
        assertEquals("2", amy.id);
        assertEquals("amy", amy.user);
        assertNull(amy.caption);
        assertEquals(5, amy.likes);

        Api.Post bo = page.posts.get(1);
        assertEquals("hi", bo.caption);
        assertEquals(2, bo.media.size());
        assertFalse(bo.media.get(0).isVideo());
        assertEquals("c2.mp4", bo.media.get(1).video);
    }

    @Test public void lastPageHasNoNext() throws Exception {
        assertNull(Api.parseTimeline(new JSONObject("{\"more_available\":false,\"next_max_id\":\"x\",\"feed_items\":[]}")).next);
    }

    @Test public void trayMarksUnseen() throws Exception {
        List<Api.Reel> tray = Api.parseTray(new JSONObject("{\"tray\":["
                + "{\"id\":11,\"latest_reel_media\":200,\"seen\":100,\"user\":{\"pk\":11,\"username\":\"amy\"}},"
                + "{\"id\":12,\"latest_reel_media\":200,\"seen\":200,\"user\":{\"pk\":12,\"username\":\"bo\"}}]}"));
        assertEquals(2, tray.size());
        assertTrue(tray.get(0).unseen);
        assertFalse(tray.get(1).unseen);
        assertEquals("11", tray.get(0).ownerId);
    }

    @Test public void reelReadsBothResponseShapes() throws Exception {
        String items = "\"items\":[{\"pk\":7,\"taken_at\":123," + img("s.jpg") + "},{\"pk\":8,\"ad_id\":1," + img("ad.jpg") + "}]";
        List<Api.Story> a = Api.parseReel(new JSONObject("{\"reels\":{\"11\":{" + items + "}}}"), "11");
        List<Api.Story> b = Api.parseReel(new JSONObject("{\"reels_media\":[{" + items + "}]}"), "11");
        assertEquals(1, a.size());
        assertEquals(1, b.size());
        assertEquals("7", a.get(0).pk);
        assertEquals(123, a.get(0).takenAt);
        assertEquals("s.jpg", a.get(0).media.image);
    }
}
