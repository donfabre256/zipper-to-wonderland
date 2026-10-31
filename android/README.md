# Android APK build

Run **Actions → Build Android APK → Run workflow** in the connected GitHub repository. Download `zipper-lock-screen-debug-apk` from that run's artifacts. This is a debug-signed installable APK, not a signed Play Store release. The workflow also runs Android lint. No web build is needed: the Java WebView loads the published app. Publish web changes before testing them in the APK. Internet access is required.

Optional GitHub repository variable `ZIPPER_APP_URL` overrides the default published HTTPS origin. Local build requires JDK 17, Gradle 8.11.1, and Android SDK 35: `gradle -p android assembleDebug lintDebug`.

## Overlay configuration

Open the installed app and tap **Enable zipper overlay**. Grant “Display over other apps”, return and tap Enable again. On Android 13+, allow notifications and tap Enable again. The running service listens for screen wake and presents a decorative zipper overlay. Dismiss it with its always-visible button; disable it in the app or with the notification's **Stop** action. It does not restart after reboot or force-stop. No full-screen intent, accessibility service, boot receiver, wake lock, or security bypass is used.

This does NOT replace Android's secure keyguard: PIN, password, biometrics, and system lock screen remain authoritative. Android/OEM policies can suppress overlays on the secure lock screen; test real target devices. The specialUse foreground-service declaration is for this explicit user-enabled screen-wake overlay and requires Google Play review before store distribution. Ads and rewards currently simulate viewing only; no AdMob SDK or production revenue is configured. localStorage rewards can be edited by the user and are not production anti-fraud enforcement. Custom image selection is available in the main app; overlay WebViews do not open file pickers.
