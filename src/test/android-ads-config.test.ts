import { readFileSync } from "node:fs";
import { expect, it } from "vitest";

it("registers the provided AdMob App ID", () => {
  const xml = readFileSync("android/app/src/main/AndroidManifest.xml", "utf8");
  expect(xml).toContain(
    'android:name="com.google.android.gms.ads.APPLICATION_ID" android:value="ca-app-pub-1017076635200974~5446280592"',
  );
});
it("selects the provided native unit only when test mode is explicitly disabled", () => {
  const gradle = readFileSync("android/app/build.gradle", "utf8");
  expect(gradle).toContain(
    "providers.gradleProperty('admobTestMode').orElse('true').get() == 'false' ? '\"ca-app-pub-1017076635200974/7136822122\"' : '\"ca-app-pub-3940256099942544/2247696110\"'",
  );
});
