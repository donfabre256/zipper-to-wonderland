import { existsSync, readFileSync } from "node:fs";
import { expect, it } from "vitest";

const skins = readFileSync("android/app/src/main/java/app/zipper/lock/PhotoSkins.kt", "utf8");
const resources = (url: string) => {
  const file = url.split("/").pop()!;
  const name = file.slice(0, file.lastIndexOf(".")).toLowerCase().replaceAll("-", "_");
  return `android/app/src/main/res/drawable-nodpi/web_${name}.webp`;
};

it("bundles every remote skin cover, preview, puller, and tooth for offline loading", () => {
  const urls = [...new Set(skins.match(/https:\/\/[^"\s]+/g) ?? [])];
  expect(urls).toHaveLength(86);
  const missing = urls.filter((url) => !existsSync(resources(url)));
  expect(missing).toEqual([]);
});

it("arms exactly one automatic zipper launch after each normal screen-off", () => {
  const service = readFileSync("android/app/src/main/java/app/zipper/lock/LockScreenService.kt", "utf8");
  expect(service).toMatch(/Intent\.ACTION_SCREEN_ON -> if \(consumeWake\(context\)\) launchZipper\(context\)/);
  expect(service).toMatch(/else \{\s*\/\/ Prepare artwork[^\n]*\s*armForNextWake\(context\)/);
  expect(service).toContain("putBoolean(ARMED, false).commit()");
});

it("keeps the zipper open during handover instead of immediately resetting it", () => {
  const zipper = readFileSync("android/app/src/main/java/app/zipper/lock/ZipperScreen.kt", "utf8");
  expect(zipper).not.toMatch(/onUnlocked\(\)\s*progress\.snapTo\(0f\)/);
  expect(zipper).toContain("LaunchedEffect(resetKey, mode)");
  expect(zipper).toContain('"Open phone"');
});

it("releases automatic relocking on every Android exit path", () => {
  const activity = readFileSync("android/app/src/main/java/app/zipper/lock/MainActivity.kt", "utf8");
  expect(activity).toMatch(/onDismissError\(\) \{ exitToPhoneLock\(\) \}/);
  expect(activity).toMatch(/onDismissCancelled\(\) \{ exitToPhoneLock\(\) \}/);
  expect(activity).toMatch(/private fun goHome\(\) \{\s*openingPhone = false\s*verifiedForCycle = false\s*LockScreenService\.releaseUntilNextScreenOff\(this\)/);
  expect(activity).toMatch(/override fun onBackPressed\(\) \{\s*\/\/ Safety exit[^\n]*\s*openingPhone = false\s*verifiedForCycle = false\s*LockScreenService\.releaseUntilNextScreenOff\(this\)/);
  expect(activity).not.toContain("tries++ > 200");
});
