package com.example.igwrapper;

import android.app.Activity;
import android.content.ActivityNotFoundException;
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
                String url = req.getUrl().toString();
                if (!req.isForMainFrame() || Links.isInApp(url)) return false; // the captcha runs in its own frame
                if (Links.isWeb(url)) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
                    catch (ActivityNotFoundException ignored) { }
                }
                return true;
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
