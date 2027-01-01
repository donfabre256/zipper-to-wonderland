import { readFileSync } from "node:fs";
import { expect, it } from "vitest";

it("registers the provided AdMob App ID", () => {
  const xml = readFileSync("android/app/src/main/AndroidManifest.xml", "utf8");
  expect(xml).toContain(
    'android:name="com.google.android.gms.ads.APPLICATION_ID" android:value="ca-app-pub-1017076635200974~5446280592"',
  );
});

it("uses AdMob test ads while test mode is enabled", () => {
  const kotlin = readFileSync("android/app/src/main/java/app/zipper/lock/RewardedAds.kt", "utf8");
  const cache = readFileSync("android/app/src/main/java/app/zipper/lock/AdCache.kt", "utf8");
  const nativeKotlin = readFileSync("android/app/src/main/java/app/zipper/lock/NativeAdCard.kt", "utf8");
  expect(kotlin).toContain("val ADMOB_TEST_MODE: Boolean get() = DevOptions.testAds");
  expect(kotlin).toContain('const val ADMOB_PRODUCTION_REWARDED_AD_UNIT_ID = "ca-app-pub-1017076635200974/8277185387"');
  expect(kotlin).toContain('internal const val ADMOB_TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"');
  expect(kotlin).toContain("val adUnitId = if (ADMOB_TEST_MODE)");
  expect(kotlin).toContain("RewardedAd.load(");
  expect(kotlin).toContain("onLoading(true)");
  expect(kotlin).toContain("onLoading(false)");
  expect(kotlin).toContain("ad.show(activity)");
  expect(kotlin).toContain("rewardEarned = true");
  expect(nativeKotlin).toContain('const val ADMOB_PRODUCTION_NATIVE_UNIT_ID = "ca-app-pub-1017076635200974/7136822122"');
  expect(nativeKotlin).toContain('internal const val ADMOB_TEST_NATIVE_UNIT_ID = "ca-app-pub-3940256099942544/2247696110"');
  expect(cache).toContain("if (ADMOB_TEST_MODE) ADMOB_TEST_NATIVE_UNIT_ID");
  expect(cache).toContain("AdLoader.Builder");
});
