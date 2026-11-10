package app.zipper.lock;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;

public class MainActivity extends Activity {
    private WebView web;
    private UnityAdsBridge ads;
    private AdMobNativeBridge nativeAds;
    private android.webkit.ValueCallback<Uri[]> fileCallback;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        Button enable = new Button(this);
        enable.setText("Enable zipper overlay");
        enable.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                return;
            }
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                return;
            }
        if (Build.VERSION.SDK_INT >= 26) {
    startForegroundService(new Intent(this, LockScreenService.class));
} else {
    startService(new Intent(this, LockScreenService.class));
}

        });
        Button stop = new Button(this);
        stop.setText("Disable zipper overlay");
        stop.setOnClickListener(v -> stopService(new Intent(this, LockScreenService.class)));
        layout.addView(enable); layout.addView(stop);
        web = new WebView(this);
        configure(web);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, android.webkit.ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                try { startActivityForResult(pick, 2); } catch (android.content.ActivityNotFoundException e) { fileCallback.onReceiveValue(null); fileCallback = null; }
                return true;
            }
        });
        android.widget.FrameLayout webFrame = new android.widget.FrameLayout(this);
        webFrame.addView(web, new android.widget.FrameLayout.LayoutParams(-1, -1));
        android.widget.FrameLayout nativeHost = new android.widget.FrameLayout(this);
        webFrame.addView(nativeHost, new android.widget.FrameLayout.LayoutParams(-1, -1));
        layout.addView(webFrame, new LinearLayout.LayoutParams(-1, 0, 1));
        Button privacy = new Button(this); privacy.setText("Ad privacy choices"); privacy.setVisibility(android.view.View.GONE);
        layout.addView(privacy);
        nativeAds = new AdMobNativeBridge(this, nativeHost, privacy);
        web.addJavascriptInterface(nativeAds, "AdMobBridge");
        LinearLayout bannerHost = new LinearLayout(this);
        bannerHost.setGravity(android.view.Gravity.CENTER);
        bannerHost.setVisibility(android.view.View.GONE);
        layout.addView(bannerHost, new LinearLayout.LayoutParams(-1, -2));
        ads = new UnityAdsBridge(this, web, bannerHost);
        web.addJavascriptInterface(ads, "AndroidBridge");
        setContentView(layout);
        ads.initialize();
        nativeAds.initialize();
        web.loadUrl(BuildConfig.APP_URL);
    }
    static void configure(WebView view) {
        view.getSettings().setJavaScriptEnabled(true);
        view.getSettings().setDomStorageEnabled(true);
        view.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest request) {
                Uri allowed = Uri.parse(BuildConfig.APP_URL);
                return !"https".equals(request.getUrl().getScheme()) || !allowed.getHost().equals(request.getUrl().getHost());
            }
        });
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == 2 && fileCallback != null) {
            fileCallback.onReceiveValue(result == RESULT_OK && data != null && data.getData() != null ? new Uri[]{data.getData()} : null);
            fileCallback = null;
        }
    }
    @Override protected void onDestroy() {
        if (ads != null) ads.destroy();
        if (nativeAds != null) nativeAds.destroy();
        if (web != null) web.removeJavascriptInterface("AdMobBridge");
        if (fileCallback != null) fileCallback.onReceiveValue(null);
        if (web != null) web.destroy();
        super.onDestroy();
    }
    @Override protected void onResume() { super.onResume(); if (ads != null) ads.onResume(); if (nativeAds != null) nativeAds.onResume(); }
    @Override protected void onStop() { if (ads != null) ads.onStop(); if (nativeAds != null) nativeAds.onStop(); super.onStop(); }
}
