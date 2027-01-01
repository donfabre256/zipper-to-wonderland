# Android APK build

In the connected GitHub repository, open **Actions → Build Android APK → Run workflow**. Download `zipper-lock-screen-debug-apk` from the completed run. This is a debug-signed installable APK, not a signed Play Store release.

Local builds require JDK 17, Gradle 8.11.1, and Android SDK 35:

```sh
gradle -p android --no-daemon assembleDebug
```

## Lock-screen behavior

Open the installed app once, allow “Display over other apps”, and allow notifications on Android 13 or newer. The foreground service preloads the selected skin when the screen turns off and opens the lock activity when the screen turns on. It restarts after reboot. Unlocking returns to the phone's real home screen and keeps the closed zipper activity warm for the next wake.

Android can still stop background work after force-stop or under aggressive manufacturer battery rules. If wake-up is unreliable, exclude Zipper Lock Screen from battery optimization in the phone's system settings.

This does not replace Android's secure keyguard. PIN, password, pattern, and biometric security remain authoritative. Device and manufacturer testing is still required.

## Skins and performance

All 23 skins reuse the web app's existing pictures. Every cover, thumbnail, puller, and tooth has a bundled WebP copy, so skin selection does not depend on a network connection. A process-wide three-entry cache decodes the selected artwork once and reuses it between screen wakes.

## Ads

The configured AdMob App ID is in `AndroidManifest.xml`. While `ADMOB_TEST_MODE = true`, native placements use Google's official native test unit `ca-app-pub-3940256099942544/2247696110`, and rewarded skin unlocking uses Google's official rewarded test unit `ca-app-pub-3940256099942544/5224354917`. Set `ADMOB_TEST_MODE = false` to use the production native unit `ca-app-pub-1017076635200974/7136822122` and rewarded unit `ca-app-pub-1017076635200974/8277185387`. Only an earned rewarded-ad completion grants 24-hour access.

Do not tap live ads on your own phone. Configure consent and privacy disclosures before store distribution. Physical-device testing is required to verify ad fill, rewards, background launch behavior, and manufacturer-specific lock-screen restrictions.


## Native accounts and Premium setup

The native settings page includes **Account & Premium** and **Hide clock and text**. The latter hides the time, date, and overlay wording while leaving accessible Settings, Skins, Open phone icons and Android Back available.

Email signup keeps confirmation enabled. Before testing confirmation or password reset, add `zipperlock://auth` in **Lovable → More → Users → Auth settings → Advanced → Redirect URLs**. This native project does not receive Expo's automatically registered redirects.

Native Google sign-in uses Android Credential Manager. It needs the app owner's Google Web OAuth client ID in `GOOGLE_WEB_CLIENT_ID` in `android/gradle.properties` (public, not a secret), an Android OAuth client for package `app.zipper.lock` and the installed build's signing SHA-1, and the same Web client enabled under **Lovable → More → Users → Auth settings → Google → Your own credentials**. The managed web Google credentials cannot be reused as this app's native client. Until configured, the native screen explicitly says Google sign-in is unavailable; email sign-in remains available.

For Google Play:

1. In Play Console, create the subscription **`premium_monthly`** with an auto-renewing **monthly** base plan, US price **$1.00/month**, and activate it. Local prices and any applicable taxes are shown by Google Play at checkout; the app uses the actual Play product price, not a locally collected card payment.
2. Enable the Google Play Developer API, create a service account, and grant it access to this Play Console application and subscriptions. Store its complete JSON key as **`GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`** in **Lovable → Project Settings → Secrets**, never in Android or GitHub source. The secure form was skipped, so verification is not configured yet.
3. Publish this project's server endpoint `/api/public/android/subscription`. The native client reaches the published endpoint; preview changes alone do not update that endpoint.
4. Upload a correctly signed release to a Play testing track and use Play license testers to test purchase, restore, renewal, expiry, cancellation, and account switching. A sideloaded debug APK alone does not prove Play checkout works.

A verified active subscription unlocks every skin and hides skin-pack ads. Only gallery photo/video skins require **two completed rewarded ads** for each 24-hour unlock; built-in nonfree skins require one. Partial gallery-ad progress is saved. Subscriber access is verified against the signed-in account and current Google Play state; offline access is limited to one hour after a successful check and never beyond subscription expiry. Unconfigured verification disables checkout rather than charging users for access that cannot be confirmed.

Native profile fields are private to their account. Tokens use Android encrypted storage; if the keystore is unavailable, the session stays in memory and is not written to plain preferences. Gallery media stays on the phone and is not uploaded by sign-in.
