# Android APK build

Run **Actions → Build Android APK → Run workflow** in the connected GitHub repository. Download `zipper-lock-screen-debug-apk` from that run's artifacts. This is a debug-signed installable APK, not a signed Play Store release. The workflow also runs Android lint. No web build is needed: the Java WebView loads the published app. Publish web changes before testing them in the APK. Internet access is required.

Optional GitHub repository variable `ZIPPER_APP_URL` overrides the default published HTTPS origin. Local build requires JDK 17, Gradle 8.11.1, and Android SDK 35: `gradle -p android assembleDebug lintDebug`.

## Overlay configuration

Open the installed app and tap **Enable zipper overlay**. Grant “Display over other apps”, return and tap Enable again. On Android 13+, allow notifications and tap Enable again. The running service listens for screen wake and presents a decorative zipper overlay. Dismiss it with its always-visible button; disable it in the app or with the notification's **Stop** action. It does not restart after reboot or force-stop. No full-screen intent, accessibility service, boot receiver, wake lock, or security bypass is used.

This does NOT replace Android's secure keyguard: PIN, password, biometrics, and system lock screen remain authoritative. Android/OEM policies can suppress overlays on the secure lock screen; test real target devices. The specialUse foreground-service declaration is for this explicit user-enabled screen-wake overlay and requires Google Play review before store distribution. Custom image selection is available in the main app; overlay WebViews do not open file pickers.

## Unity Ads

The main activity integrates Unity Ads 4.12.5 from Maven Central. Game ID: `800418475`; rewarded placement: `BP_Rewarded_Android`; banner placement: `BP_Banner_Android`. Confirm these Android placements and Game ID are active in your Unity dashboard before device testing. Test ads are enabled by default for all builds. Only after validation, compile with `-PunityAdsTestMode=false` for production ads; signing a release does not automatically disable test mode. The existing GitHub workflow builds with test mode enabled.

The trusted main WebView exposes `AndroidBridge`: `isNativeApp()`, `showRewardedAd(skinId)`, `showBannerAd()`, and `hideBannerAd()`. Only completed rewarded ads dispatch `onRewardedAdCompleted(skinId)`; skipped/failed ads dispatch `onRewardedAdFailed(skinId, reason)` without granting access. A banner appears below the main WebView only while the selector is open, with 30-second foreground refresh requests and overlapping loads prevented. Check Unity's applicable refresh policies before production use. Banners are destroyed on stop/dismissal/activity destruction. The overlay intentionally has no ads bridge or SDK ad surfaces; do not display ads over other apps or on the secure keyguard. Web previews (and the overlay) retain the simulation.

Rewards still persist for 24 hours in localStorage and can be modified by the user; native callbacks are not production anti-fraud enforcement. The fifth sponsored grid card remains a clearly marked demo, since this integration adds rewarded and banner formats, not a Unity native-feed ad format. Configure applicable consent/privacy disclosures and verify real device loading, skipped/completed rewards, offline failures, rotation, and banner lifecycle before store distribution. Publish the web integration before building/testing the APK.
