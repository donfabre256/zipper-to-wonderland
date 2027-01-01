import { readFileSync } from "node:fs";
import { expect, it } from "vitest";

const base = "android/app/src/main/java/app/zipper/lock/";
const billing = readFileSync(`${base}PlayBilling.kt`, "utf8");
const screen = readFileSync(`${base}ZipperScreen.kt`, "utf8");
const auth = readFileSync(`${base}CloudAuth.kt`, "utf8");
const access = readFileSync(`${base}SkinAccess.kt`, "utf8");

it("requires server verification before granting and acknowledging subscription access", () => {
  expect(billing).toContain('"premium_monthly"');
  expect(billing.indexOf('auth.backendRequest("/api/public/android/subscription", JSONObject()'))
    .toBeLessThan(billing.indexOf("client.acknowledgePurchase"));
  expect(billing).toContain("if (!verificationReady.value)");
  expect(billing).toContain("setObfuscatedAccountId(accountId)");
  expect(access).toContain("PremiumAccess.active(now)");
});

it("records each completed gallery ad and grants only when the required count is reached", () => {
  expect(access).toContain("if (rewardCompletesUnlock(id, watched))");
  expect(access.indexOf("if (rewardCompletesUnlock(id, watched))")).toBeLessThan(access.indexOf("grant(id)"));
  expect(screen).toContain("if (!access.recordAd(selected.id))");
});

it("removes ad placements for subscribers while retaining the free and rewarded paths", () => {
  expect(screen).toContain("if (!premium && position > 0 && position % 6 == 0)");
  expect(screen).toContain('premium -> "Premium"');
  expect(screen).toContain("access.adsNeeded(selected.id)");
});

it("keeps native session credentials encrypted and signup confirmation explicit", () => {
  expect(auth).toContain("EncryptedSharedPreferences.create");
  expect(auth).toContain("Check your email to confirm your account");
  expect(auth).toContain("/auth/v1/token?grant_type=id_token");
  expect(auth).toContain("recoveryMode.value = type == \"recovery\"");
});
