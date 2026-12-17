package com.example.igwrapper;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** Instagram's own login page, so passwords, 2-step codes and security checks all work as normal. */
public class LoginActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Session.init(this);
        WebView web = new WebView(this);
        setContentView(web);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                // Login, captcha and code checks hop across Meta's own sites: keep every web page here.
                return !Links.isWeb(req.getUrl().toString());
            }

            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                Uri u = Uri.parse(url); // shown under the title so a stuck step can be reported
                if (getActionBar() != null) getActionBar().setSubtitle(u.getHost() + u.getPath());
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (!Session.loggedIn() || !Links.isHome(url)) return; // still on login, captcha or code pages
                CookieManager.getInstance().flush();
                startActivity(new Intent(LoginActivity.this, FeedActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            }
        });
        String url = getIntent().getStringExtra("url");
        web.loadUrl(url != null ? url : Session.SITE + "/accounts/login/");
    }
}
