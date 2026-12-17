package com.example.igwrapper;

import static org.junit.Assert.*;
import org.junit.Test;

public class LinksTest {
    @Test public void keepsInstagramAndFacebookLoginInApp() {
        assertTrue(Links.isInApp("https://www.instagram.com/p/abc"));
        assertTrue(Links.isInApp("https://instagram.com/"));
        assertTrue(Links.isInApp("https://m.facebook.com/login"));
    }
    @Test public void sendsEverythingElseOut() {
        assertFalse(Links.isInApp("https://evilinstagram.com/"));
        assertFalse(Links.isInApp("https://instagram.com.evil.com/"));
        assertFalse(Links.isInApp("http://www.instagram.com/"));
        assertFalse(Links.isInApp("intent://instagram.com#Intent;end"));
        assertFalse(Links.isInApp("not a url"));
        assertFalse(Links.isWeb("intent://x"));
    }
    @Test public void pastLoginIsAnyInstagramPageButTheAuthSteps() {
        assertTrue(Links.isPastLogin("https://www.instagram.com/"));
        assertTrue(Links.isPastLogin("https://www.instagram.com/?__coig_login=1"));
        assertTrue(Links.isPastLogin("https://www.instagram.com/accounts/onetap/?next=%2F"));
        assertTrue(Links.isPastLogin("https://www.instagram.com/explore/"));
        assertFalse(Links.isPastLogin("https://www.instagram.com/accounts/login/"));
        assertFalse(Links.isPastLogin("https://www.instagram.com/accounts/login/two_factor"));
        assertFalse(Links.isPastLogin("https://www.instagram.com/challenge/action/"));
        assertFalse(Links.isPastLogin("https://www.instagram.com/auth_platform/codeentry/"));
        assertFalse(Links.isPastLogin("https://www.facebook.com/"));
    }
}
