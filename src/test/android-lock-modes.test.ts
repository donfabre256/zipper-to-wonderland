import { readFileSync } from "node:fs";
import { expect, it } from "vitest";

const activity = readFileSync("android/app/src/main/java/app/zipper/lock/MainActivity.kt", "utf8");
const service = readFileSync("android/app/src/main/java/app/zipper/lock/LockScreenService.kt", "utf8");
const settings = readFileSync("android/app/src/main/java/app/zipper/lock/LockSettings.kt", "utf8");
const zipper = readFileSync("android/app/src/main/java/app/zipper/lock/ZipperScreen.kt", "utf8");

it("persists exactly the three requested lock modes with wake-to-zipper as the default", () => {
  expect(settings).toMatch(/enum class LockMode \{\s*WAKE_TO_ZIPPER,\s*VERIFY_BEFORE_UNZIP,\s*ALWAYS_ON,/);
  expect(settings).toContain("getSharedPreferences(PREFS, Context.MODE_PRIVATE)");
  expect(settings).toContain("getString(MODE, LockMode.WAKE_TO_ZIPPER.name)");
  expect(activity).toContain("LockSettings.setMode(this@MainActivity, mode)");
});

it("launches on screen-off only in always-on mode and suppresses its duplicate screen-on launch", () => {
  expect(service).toMatch(/if \(LockSettings\.mode\(context\) == LockMode\.ALWAYS_ON\) \{\s*\/\/ The activity turns[^\n]*\s*\/\/ Disarm screen-on[^\n]*\s*releaseUntilNextScreenOff\(context\)\s*launchZipper\(context\)/);
});

it("keeps the always-on zipper screen awake and clears that flag in other modes", () => {
  expect(activity).toMatch(/if \(lockMode\.value == LockMode\.ALWAYS_ON\) \{[\s\S]*?FLAG_KEEP_SCREEN_ON\)\s*\} else \{\s*window\.clearFlags\(WindowManager\.LayoutParams\.FLAG_KEEP_SCREEN_ON\)/);
});

it("requires phone authentication on the first verify-first touch and opens directly after verification", () => {
  expect(zipper).toMatch(/if \(mode == LockMode\.VERIFY_BEFORE_UNZIP && !verified && testSkin == null\) \{\s*down\.consume\(\)\s*onAuthenticate \{ verified = it \}/);
  expect(activity).toMatch(/private fun authenticateBeforeUnzip[\s\S]*?km\.requestDismissKeyguard/);
  expect(activity).toMatch(/if \(lockMode\.value == LockMode\.VERIFY_BEFORE_UNZIP && verifiedForCycle\) \{\s*goHome\(\)/);
});

it("refreshes the current time and date instead of keeping the activity creation time", () => {
  expect(zipper).toMatch(/while \(true\) \{\s*now = Date\(\)\s*kotlinx\.coroutines\.delay\(1000L\)/);
  expect(zipper).toContain("SimpleDateFormat(\"EEEE, MMMM d\", Locale.getDefault()).format(now)");
});

it("places the phone wallpaper behind the parting fabric for a progressive reveal", () => {
  expect(zipper).toContain("WallpaperManager.getInstance(context)");
  expect(zipper).toMatch(/WallpaperBackdrop\(\)\s*BoxWithConstraints/);
  expect(zipper).toContain("drawHalves(current.cover, cx, h, pullY, openAt)");
});
