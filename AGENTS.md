<!-- LOVABLE:BEGIN -->
> [!IMPORTANT]
> This project is connected to [Lovable](https://lovable.dev). Avoid rewriting
> published git history — force pushing, or rebasing/amending/squashing commits
> that are already pushed — as it rewrites history on Lovable's side and the
> user will likely lose their project history.
>
> Commits you push to the connected branch sync back to Lovable and show up in
> the editor, so keep the branch in a working state.
<!-- LOVABLE:END -->

- Photo zipper skins separate fabric from extracted transparent puller/teeth sprites, rendered by the shared Canvas interaction so the original photo hardware moves without a baked-in duplicate.
- Screenshot skin packs use WebP fabric, separate transparent WebP hardware, and small lazy-loaded previews; only the selected full-resolution skin loads to keep Android downloads and memory bounded.
- Skin cover loading uses a three-entry LRU of processed canvases and the same responsive URL for fabric and wallpaper to avoid duplicate downloads and repeated filtering.
- Pointer tracking and release thresholds live in the tested zipper-motion module; dragging follows pointer coordinates directly while easing applies only after release.
- Skin access rules live in the tested skin-access module; localStorage rewards remain client-side access, not trusted production ad verification.
- Android is a native Jetpack Compose app (MainActivity.kt + ZipperScreen.kt); live AdMob native ads render via SDK-owned NativeAdView in Compose AndroidView (play-services-ads), so keep build.gradle dependencies in sync with any Java/Kotlin sources added.
- Android's skin catalog starts with the classic entries from ZipperLock.tsx in the same order, followed by src/lib/photo-skins.ts; bundle covers, previews, teeth and pullers in res/drawable-nodpi and use classic hardware dimensions for web-generated gold sprites, so the complete catalog works offline and first-skin access matches the web.
- Android keeps a process-wide three-skin decoded bitmap cache and preloads the selected skin on screen-off; the screen-on receiver opens the warm activity without turning the screen on at screen-off.
- Android skin access (SkinAccess.kt) mirrors src/lib/skin-access.ts in SharedPreferences; rewarded unlocks use AdMob (production rewarded unit ca-app-pub-1017076635200974/8277185387) in RewardedAds.kt.
- Android drag gestures write plain Compose state (dragP) inside awaitEachGesture and launch Animatable work via scope; why: AwaitPointerEventScope is @RestrictsSuspension, so calling snapTo/stop there breaks the APK build.
- Android lock screen never traps the user: dismiss cancel/error and Back move the task back so the phone's own lock takes over.
- Android personal media uses OpenDocument and validated app-private copies with bounded photo/poster previews; custom access indices follow built-ins and cache keys use the cover URI, so replaced media survives restart without stale artwork or unintended free access.
- Android video fabric uses one muted looping MediaPlayer/TextureView clipped into the zipper's two panels; pause when hidden or backgrounded and release on disposal, so videos reveal the wallpaper without per-frame bitmap allocation.

- Native accounts use Cloud Auth, encrypted Android token storage (memory-only if the keystore fails), and owner-only profiles; account screens require the phone keyguard to be dismissed to avoid exposing personal data over the lock.
- Google Play subscriptions are verified in the authenticated stable Android API against the app account identifier; clients never write subscriptions or trust reward callbacks as subscription proof, so payment tokens cannot unlock another account.
- Native gallery rewards use SkinRules.kt and persisted completed-ad counts; keep subscription access separate from 24-hour rewards so either can expire independently.
