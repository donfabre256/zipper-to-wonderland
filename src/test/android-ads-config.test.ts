import { readFileSync } from "node:fs";
import { expect, it } from "vitest";

it("registers the provided AdMob App ID", () => {
  const xml = readFileSync("android/app/src/main/AndroidManifest.xml", "utf8");
  expect(xml).toContain(
    'android:name="com.google.android.gms.ads.APPLICATION_ID" android:value="ca-app-pub-1017076635200974~5446280592"',
  );
});

it("uses the configured Unity Android game and rewarded placement in test mode", () => {
  const kotlin = readFileSync("android/app/src/main/java/app/zipper/lock/RewardedAds.kt", "utf8");
  expect(kotlin).toContain('const val UNITY_GAME_ID = "800418475"');
  expect(kotlin).toContain('const val UNITY_REWARDED_PLACEMENT = "BP_Rewarded_Android"');
  expect(kotlin).toContain("const val UNITY_TEST_MODE = true");
  expect(kotlin).toContain("ensureUnityAdsInitialized(activity)");
  expect(kotlin).toContain("UnityAds.load(UNITY_REWARDED_PLACEMENT");
});
