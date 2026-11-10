import { readFileSync } from "node:fs";
import { expect, it } from "vitest";

it("registers the provided AdMob App ID", () => {
  const xml = readFileSync("android/app/src/main/AndroidManifest.xml", "utf8");
  expect(xml).toContain(
    'android:name="com.google.android.gms.ads.APPLICATION_ID" android:value="ca-app-pub-1017076635200974~5446280592"',
  );
});
