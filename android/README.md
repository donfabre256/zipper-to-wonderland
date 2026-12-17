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
