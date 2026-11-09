package app.zipper.lock;

import android.app.Activity;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import android.webkit.JavascriptInterface;
import com.google.android.gms.ads.*;
import com.google.android.gms.ads.nativead.*;
import com.google.android.ump.*;
import java.util.HashMap;
import java.util.Map;

/** Native SDK-rendered assets and clicks; installed only in the main trusted WebView. */
public final class AdMobNativeBridge {
    private final Activity activity;
    private final FrameLayout host;
    private final Button privacy;
    private final Map<Integer, Slot> slots = new HashMap<>();
    private final Map<Integer, Long> lastRequests = new HashMap<>();
    private boolean ready, resumed, destroyed, initializing;
    private static final class Slot {
        NativeAd ad;
        NativeAdView view;
        FrameLayout.LayoutParams bounds;
        boolean loading;
    }
    public AdMobNativeBridge(Activity activity, FrameLayout host, Button privacy) {
        this.activity = activity; this.host = host; this.privacy = privacy;
    }
    public void initialize() {
        ConsentInformation consent = UserMessagingPlatform.getConsentInformation(activity);
        privacy.setOnClickListener(v -> UserMessagingPlatform.showPrivacyOptionsForm(activity, error -> {
            if (!consent.canRequestAds()) clear();
            else startAds(consent);
        }));
        consent.requestConsentInfoUpdate(activity, new ConsentRequestParameters.Builder().build(), () -> {
            if (destroyed) return;
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity, error -> startAds(consent));
        }, error -> startAds(consent));
        startAds(consent);
    }
    private void startAds(ConsentInformation consent) {
        if (destroyed) return;
        privacy.setVisibility(consent.getPrivacyOptionsRequirementStatus() == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED ? View.VISIBLE : View.GONE);
        if (!consent.canRequestAds() || initializing || ready) return;
        initializing = true;
        MobileAds.initialize(activity, status -> activity.runOnUiThread(() -> {
            if (destroyed) return;
            ready = true;
            for (Map.Entry<Integer, Slot> entry : slots.entrySet()) load(entry.getKey(), entry.getValue());
        }));
    }
    @JavascriptInterface public boolean isNativeApp() { return true; }
    @JavascriptInterface public void showNativeAd(int id, double x, double y, double width, double height) {
        activity.runOnUiThread(() -> {
            if (destroyed || id < 0 || id > 20 || !Double.isFinite(x) || !Double.isFinite(y)
                || !Double.isFinite(width) || !Double.isFinite(height) || x < 0 || y < 0 || width <= 0 || height <= 0 || x + width > 1.001 || y + height > 1.001) return;
            int w = host.getWidth(), h = host.getHeight();
            if (w == 0 || h == 0) return;
            Slot slot = slots.get(id);
            if (slot == null) { slot = new Slot(); slots.put(id, slot); }
            slot.bounds = new FrameLayout.LayoutParams((int)(width * w), (int)(height * h));
            slot.bounds.leftMargin = (int)(x * w); slot.bounds.topMargin = (int)(y * h);
            if (slot.view != null) slot.view.setLayoutParams(slot.bounds);
            load(id, slot);
        });
    }
    private void load(int id, Slot slot) {
        long now = SystemClock.elapsedRealtime();
        Long last = lastRequests.get(id);
        if (!ready || !resumed || destroyed || slot.loading || !UserMessagingPlatform.getConsentInformation(activity).canRequestAds()
            || (last != null && now - last < 45_000)) return;
        slot.loading = true; lastRequests.put(id, now);
        new AdLoader.Builder(activity, BuildConfig.ADMOB_NATIVE_UNIT_ID).forNativeAd(ad -> {
            if (destroyed || !resumed || slots.get(id) != slot) { ad.destroy(); return; }
            slot.loading = false;
            if (slot.view != null) { host.removeView(slot.view); slot.view.destroy(); }
            if (slot.ad != null) slot.ad.destroy();
            slot.ad = ad; slot.view = render(ad);
            host.addView(slot.view, slot.bounds);
        }).withAdListener(new AdListener() {
            @Override public void onAdFailedToLoad(LoadAdError error) { slot.loading = false; }
        }).withNativeAdOptions(new NativeAdOptions.Builder()
            .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT).build())
            .build().loadAd(new AdRequest.Builder().build());
    }
    private NativeAdView render(NativeAd ad) {
        NativeAdView view = new NativeAdView(activity);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = (int)(6 * activity.getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        content.setBackgroundColor(android.graphics.Color.WHITE);
        TextView badge = text("Sponsored", 10); content.addView(badge);
        MediaView media = new MediaView(activity);
        content.addView(media, new LinearLayout.LayoutParams(-1, 0, 1)); view.setMediaView(media);
        ImageView icon = new ImageView(activity);
        content.addView(icon, new LinearLayout.LayoutParams(pad * 4, pad * 4)); view.setIconView(icon);
        if (ad.getIcon() != null) icon.setImageDrawable(ad.getIcon().getDrawable()); else icon.setVisibility(View.GONE);
        TextView headline = text(ad.getHeadline(), 12); headline.setMaxLines(2); content.addView(headline); view.setHeadlineView(headline);
        Button action = new Button(activity); action.setText(ad.getCallToAction()); action.setTextSize(11); action.setMinHeight(0); action.setMinimumHeight(0);
        content.addView(action, new LinearLayout.LayoutParams(-1, -2)); view.setCallToActionView(action);
        if (ad.getCallToAction() == null) action.setVisibility(View.GONE);
        view.addView(content, new FrameLayout.LayoutParams(-1, -1));
        view.setNativeAd(ad);
        return view;
    }
    private TextView text(String value, int size) {
        TextView text = new TextView(activity); text.setText(value); text.setTextSize(size); text.setTextColor(android.graphics.Color.BLACK); return text;
    }
    @JavascriptInterface public void hideNativeAd(int id) { activity.runOnUiThread(() -> remove(id)); }
    private void remove(int id) {
        Slot slot = slots.remove(id);
        if (slot == null) return;
        if (slot.view != null) { host.removeView(slot.view); slot.view.destroy(); }
        if (slot.ad != null) slot.ad.destroy();
    }
    private void clear() { for (Integer id : new java.util.ArrayList<>(slots.keySet())) remove(id); }
    public void onResume() { resumed = true; }
    public void onStop() { resumed = false; clear(); }
    public void destroy() { destroyed = true; clear(); }
}