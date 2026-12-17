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
    @Test public void homeIsOnlyTheLoggedInLanding() {
        assertTrue(Links.isHome("https://www.instagram.com/"));
        assertTrue(Links.isHome("https://www.instagram.com/accounts/onetap/?next=%2F"));
        assertFalse(Links.isHome("https://www.instagram.com/accounts/login/"));
        assertFalse(Links.isHome("https://www.instagram.com/challenge/action/"));
        assertFalse(Links.isHome("https://www.facebook.com/"));
    }
}
