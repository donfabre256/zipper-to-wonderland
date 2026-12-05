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

it("preloads on screen-off without launching the activity until screen-on", () => {
  const service = readFileSync("android/app/src/main/java/app/zipper/lock/LockScreenService.kt", "utf8");
  const screenOff = service.match(/Intent\.ACTION_SCREEN_OFF -> ([^\n]+)/)?.[1];
  const screenOn = service.match(/Intent\.ACTION_SCREEN_ON -> ([^\n]+)/)?.[1];
  expect(screenOff).toBe("SkinImageCache.preloadSelected(context)");
  expect(screenOn).toContain("context.startActivity(");
});
