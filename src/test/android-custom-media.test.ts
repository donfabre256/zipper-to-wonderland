import { readFileSync } from "node:fs";
import { expect, it } from "vitest";
import { canUseSkin, grantSkin } from "../lib/skin-access";

const base = "android/app/src/main/java/app/zipper/lock/";
const store = readFileSync(`${base}CustomSkinStore.kt`, "utf8");
const screen = readFileSync(`${base}ZipperScreen.kt`, "utf8");
const cache = readFileSync(`${base}SkinImageCache.kt`, "utf8");
const player = readFileSync(`${base}VideoSkinFabric.kt`, "utf8");

it("saves personal media on the device before changing its saved catalog entry", () => {
  expect(store).toContain('File(context.filesDir, "custom_skins/$token")');
  expect(store).toContain("from.copyTo(to)");
  expect(store.indexOf('File(directory, "preview.jpg").outputStream()'))
    .toBeLessThan(store.indexOf("prefs.edit().putString(id, token).commit()"));
  expect(store).toContain("directory.deleteRecursively()");
  expect(store).toContain("if (!cover.isFile || !preview.isFile || (video && movies.isEmpty())) return null");
  expect(store).toContain(".size(1080, 1920).allowHardware(false)");
});

it("keeps both uploaded skin slots nonfree and checks access before selecting them", () => {
  expect(store).toContain('"custom-photo" -> PHOTO_SKINS.size');
  expect(store).toContain('"custom-video" -> PHOTO_SKINS.size + 1');
  expect(screen).toContain("access.isUnlocked(skinAccessIndex(selected), selected.id)");
  expect(screen).toContain("else pendingUnlock = selected");
  expect(screen).toContain("access.isUnlocked(skinAccessIndex(chosen), chosen.id, now.time)");
  const access = readFileSync(`${base}SkinAccess.kt`, "utf8");
  expect(access).toContain("const val FREE_SKIN_COUNT = 1");
  expect(access).toContain("index >= 0 &&");
  expect(canUseSkin(26, "custom-photo", {}, 1000)).toBe(false);
  expect(canUseSkin(27, "custom-video", {}, 1000)).toBe(false);
});

it.each([[26, "custom-photo"], [27, "custom-video"]] as const)(
  "expires rewarded access to uploaded slot %i after exactly 24 hours", (index, id) => {
    const now = 1000;
    const grants = grantSkin({}, id, now);
    expect(grants[id]).toBe(86_401_000);
    expect(canUseSkin(index, id, grants, now + 86_399_999)).toBe(true);
    expect(canUseSkin(index, id, grants, now + 86_400_000)).toBe(false);
    const access = readFileSync(`${base}SkinAccess.kt`, "utf8");
    expect(access).toContain("24L * 60 * 60 * 1000");
  },
);

it("loads only the chosen file without reading the user's whole photo library", () => {
  expect(screen).toContain("ActivityResultContracts.OpenDocument()");
  expect(screen).toContain('arrayOf("image/*")');
  expect(screen).toContain('arrayOf("video/*")');
  const manifest = readFileSync("android/app/src/main/AndroidManifest.xml", "utf8");
  expect(manifest).not.toContain("READ_MEDIA_IMAGES");
  expect(manifest).not.toContain("READ_MEDIA_VIDEO");
  expect(manifest).not.toContain("MANAGE_EXTERNAL_STORAGE");
  expect(screen).toContain("Build.VERSION.SDK_INT < 33");
  expect(screen).toContain("personal ?: runCatching { manager.builtInDrawable }.getOrNull()");
});

it("reloads replacement media and warms saved custom selections after screen-off", () => {
  expect(cache).toContain("cache.get(skin.cover)");
  expect(cache).toContain("cache.put(skin.cover, loaded)");
  expect(cache).toContain("CustomSkinStore(app).catalog()");
  expect(screen).toContain("LaunchedEffect(skin.cover)");
  expect(screen).toContain("customStore.catalog().firstOrNull");
  expect(screen).toContain('if (!src.startsWith("https://")) return src');
});

it("loops muted video only while the zipper is visible and pauses in the background", () => {
  expect(player).toContain("media.isLooping = playlist.size <= 1");
  expect(player).toContain("media.setVolume(0f, 0f)");
  expect(player).toContain("val playing = active && foreground");
  expect(player).toContain("else if (media.isPlaying) media.pause()");
  expect(player).toContain("Lifecycle.State.STARTED");
  expect(player).toContain("try { media.release() }");
  expect(player).toContain("surface?.release()");
  expect(screen).toContain("active = !showPack && !showSettings && shownP < 1f");
  expect(player).toContain("for (side in 0..1)");
  expect(player).toContain("cx - gap(y) else cx + gap(y)");
});