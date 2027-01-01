import { existsSync, readFileSync } from "node:fs";
import { expect, it } from "vitest";

const skins = readFileSync("android/app/src/main/java/app/zipper/lock/PhotoSkins.kt", "utf8");
const resources = (url: string) => {
  const file = url.split("/").pop() ?? "";
  const name = file.slice(0, file.lastIndexOf(".")).toLowerCase().replaceAll("-", "_");
  return `android/app/src/main/res/drawable-nodpi/web_${name}.webp`;
};

it("bundles every remote skin cover, preview, puller, and tooth for offline loading", () => {
  const urls = [...new Set(skins.match(/https:\/\/[^"\s]+/g) ?? [])];
  expect(urls).toHaveLength(86);
  const missing = urls.filter((url) => !existsSync(resources(url)));
  expect(missing).toEqual([]);
});

it("includes the three original web skins before all 23 photo skins", () => {
  const ids = [...skins.slice(0, skins.indexOf("val VIDEO_SKINS")).matchAll(/PhotoSkin\("([^"]+)"/g)].map((match) => match[1]);
  expect(ids.slice(0, 3)).toEqual(["cursed", "inferno", "clash"]);
  expect(ids).toHaveLength(26);
  expect(new Set(ids).size).toBe(26);
  const web = readFileSync("src/components/ZipperLock.tsx", "utf8");
  const photoWeb = readFileSync("src/lib/photo-skins.ts", "utf8");
  const catalog = web.slice(web.indexOf("const WALLS:"), web.indexOf("const SPACING"));
  const classics = [...catalog.matchAll(/\{ id: "([^"]+)", name:/g)].map((match) => match[1]);
  const photos = [...photoWeb.matchAll(/id: "([^"]+)"/g)].map((match) => match[1]);
  expect(ids).toEqual([...classics, ...photos]);
});

it("bundles every local skin source including the original classic skins", () => {
  const sources = [...new Set(skins.match(/res:[^"\s]+/g) ?? [])];
  expect(sources.length).toBeGreaterThanOrEqual(16);
  expect(sources.filter((source) => !existsSync(`android/app/src/main/res/drawable-nodpi/${source.slice(4)}.webp`))).toEqual([]);
  for (const id of ["cursed", "inferno", "clash"]) {
    for (const kind of ["sm", "preview"]) {
      expect(readFileSync(`android/app/src/main/res/drawable-nodpi/classic_${id}_${kind}.webp`))
        .toEqual(readFileSync(`src/assets/cover-${id}-${kind}.webp`));
    }
  }
});

it("keeps only Cursed Clash free like the web without changing rewarded expiry", () => {
  const androidAccess = readFileSync("android/app/src/main/java/app/zipper/lock/SkinAccess.kt", "utf8");
  const webAccess = readFileSync("src/lib/skin-access.ts", "utf8");
  expect(androidAccess).toContain("const val FREE_SKIN_COUNT = 1");
  expect(webAccess).toContain("FREE_SKIN_COUNT = 1");
  expect(androidAccess).toContain("24L * 60 * 60 * 1000");
  expect(skins.match(/PhotoSkin\("([^"]+)"/)?.[1]).toBe("cursed");
});

it("arms exactly one automatic zipper launch after each normal screen-off", () => {
  const service = readFileSync("android/app/src/main/java/app/zipper/lock/LockScreenService.kt", "utf8");
  expect(service).toMatch(/Intent\.ACTION_SCREEN_ON -> if \(consumeWake\(context\)\) launchZipper\(context\)/);
  expect(service).toContain("armForNextWake(context)\n                        launchZipper(context, screenOff = true)");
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
  expect(activity).toMatch(/private fun backToPhone\(\) \{\s*openingPhone = false\s*verifiedForCycle = false\s*LockScreenService\.releaseUntilNextScreenOff\(this\)/);
  expect(activity).toContain("onBackPressedDispatcher.addCallback(this) { backToPhone() }");
  expect(activity).not.toContain("tries++ > 200");
});
