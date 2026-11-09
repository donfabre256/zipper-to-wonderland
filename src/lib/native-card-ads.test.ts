import { afterEach, expect, it, vi } from "vitest";
import { getNativeCardBridge } from "./native-card-ads";

afterEach(() => {
  delete window.AdMobBridge;
});
it("uses the separate AdMob bridge without replacing Unity ads", () => {
  const bridge = { isNativeApp: () => true, showNativeAd: vi.fn(), hideNativeAd: vi.fn() };
  window.AdMobBridge = bridge;
  expect(getNativeCardBridge()).toBe(bridge);
});
it("safely falls back without a working native card bridge", () => {
  expect(getNativeCardBridge()).toBeNull();
  window.AdMobBridge = {
    isNativeApp: () => {
      throw new Error("closed");
    },
    showNativeAd: vi.fn(),
    hideNativeAd: vi.fn(),
  };
  expect(getNativeCardBridge()).toBeNull();
});
