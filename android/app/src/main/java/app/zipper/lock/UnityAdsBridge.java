package app.zipper.lock;

import android.app.Activity;
import android.os.SystemClock;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.LinearLayout;
import com.unity3d.ads.*;
import com.unity3d.services.banners.BannerView;
import com.unity3d.services.banners.UnityBannerSize;
import com.unity3d.services.banners.BannerErrorInfo;
import org.json.JSONObject;

/** Only installed on the main app's trusted HTTPS WebView, never the overlay. */
public final class UnityAdsBridge implements IUnityAdsInitializationListener {
    private static final String GAME_ID = "800418475";
    private static final String REWARDED = "BP_Rewarded_Android";
    private static final String BANNER = "BP_Banner_Android";
    private final Activity activity;
    private final WebView web;
    private final LinearLayout bannerHost;
    private boolean initialized, destroyed, resumed, bannerWanted, bannerLoading;
    private String initError, pendingSkin;
    private BannerView banner;
    private long lastBannerLoad;

    public UnityAdsBridge(Activity activity, WebView web, LinearLayout bannerHost) {
        this.activity = activity; this.web = web; this.bannerHost = bannerHost;
    }
    public void initialize() { UnityAds.initialize(activity, GAME_ID, BuildConfig.UNITY_ADS_TEST_MODE, this); }
    @JavascriptInterface public boolean isNativeApp() { return true; }
    @JavascriptInterface public void showRewardedAd(String skinId) {
        activity.runOnUiThread(() -> {
            if (destroyed || skinId == null || !skinId.matches("[a-zA-Z0-9_-]{1,80}")) return;
            if (pendingSkin != null) { callback(false, skinId, "Another ad is already playing."); return; }
            if (!resumed) { callback(false, skinId, "Return to the app to watch an ad."); return; }
            if (initError != null) { callback(false, skinId, initError); return; }
            pendingSkin = skinId;
            if (initialized) loadReward();
        });
    }
    private void loadReward() {
        UnityAds.load(REWARDED, new UnityAdsLoadOptions(), new IUnityAdsLoadListener() {
            @Override public void onUnityAdsAdLoaded(String placement) {
                activity.runOnUiThread(() -> {
                    if (destroyed || pendingSkin == null) return;
                    if (!resumed) { finish(false, "Return to the app and retry."); return; }
                    UnityAds.show(activity, REWARDED, new UnityAdsShowOptions(), new IUnityAdsShowListener() {
                        @Override public void onUnityAdsShowStart(String id) {}
                        @Override public void onUnityAdsShowClick(String id) {}
                        @Override public void onUnityAdsShowFailure(String id, UnityAds.UnityAdsShowError error, String message) {
                            activity.runOnUiThread(() -> finish(false, "Ad could not be shown. Please retry."));
                        }
                        @Override public void onUnityAdsShowComplete(String id, UnityAds.UnityAdsShowCompletionState state) {
                            activity.runOnUiThread(() -> finish(state == UnityAds.UnityAdsShowCompletionState.COMPLETED,
                                "Ad skipped. Watch the complete ad to unlock."));
                        }
                    });
                });
            }
            @Override public void onUnityAdsFailedToLoad(String id, UnityAds.UnityAdsLoadError error, String message) {
                activity.runOnUiThread(() -> finish(false, "Ad unavailable. Please retry later."));
            }
        });
    }
    private void finish(boolean completed, String reason) {
        String skin = pendingSkin; pendingSkin = null;
        if (skin != null) callback(completed, skin, reason);
    }
    private void callback(boolean completed, String skin, String reason) {
        if (destroyed) return;
        // JSON quoting prevents a skin ID or SDK message from becoming JavaScript.
        String fn = completed ? "onRewardedAdCompleted" : "onRewardedAdFailed";
        web.evaluateJavascript("if(typeof window." + fn + "==='function'){window." + fn + "("
            + JSONObject.quote(skin) + (completed ? "" : "," + JSONObject.quote(reason)) + ");}", null);
    }
    @Override public void onInitializationComplete() {
        activity.runOnUiThread(() -> {
            if (destroyed) return;
            initialized = true;
            if (pendingSkin != null) loadReward();
            if (bannerWanted) loadBanner();
        });
    }
    @Override public void onInitializationFailed(UnityAds.UnityAdsInitializationError error, String message) {
        activity.runOnUiThread(() -> {
            initError = "Ads could not initialize. Please reopen the app and retry.";
            finish(false, initError);
        });
    }
    @JavascriptInterface public void showBannerAd() {
        activity.runOnUiThread(() -> { if (!destroyed) { bannerWanted = true; loadBanner(); } });
    }
    @JavascriptInterface public void hideBannerAd() {
        activity.runOnUiThread(() -> { bannerWanted = false; destroyBanner(); });
    }
    private void loadBanner() {
        if (destroyed || !resumed || !initialized || !bannerWanted || bannerLoading) return;
        long now = SystemClock.elapsedRealtime();
        if (banner != null && now - lastBannerLoad < 30_000) return;
        if (banner == null) {
            banner = new BannerView(activity, BANNER, new UnityBannerSize(320, 50));
            banner.setListener(new BannerView.IListener() {
                @Override public void onBannerLoaded(BannerView view) {
                    activity.runOnUiThread(() -> { if (banner == view) { bannerLoading = false; bannerHost.setVisibility(android.view.View.VISIBLE); } });
                }
                @Override public void onBannerClick(BannerView view) {}
                @Override public void onBannerShown(BannerView view) {}
                @Override public void onBannerLeftApplication(BannerView view) {}
                @Override public void onBannerFailedToLoad(BannerView view, BannerErrorInfo error) {
                    activity.runOnUiThread(() -> { if (banner == view) { bannerLoading = false; bannerHost.setVisibility(android.view.View.GONE); } });
                }
            });
            bannerHost.addView(banner);
        }
        bannerLoading = true; lastBannerLoad = now; banner.load();
    }
    private void destroyBanner() {
        if (banner != null) { banner.destroy(); bannerHost.removeAllViews(); banner = null; }
        bannerLoading = false; bannerHost.setVisibility(android.view.View.GONE);
    }
    public void onResume() { resumed = true; if (bannerWanted) loadBanner(); }
    public void onStop() { resumed = false; destroyBanner(); }
    public void destroy() { destroyed = true; pendingSkin = null; destroyBanner(); web.removeJavascriptInterface("AndroidBridge"); }
}