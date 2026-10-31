import { afterEach, describe, expect, it, vi } from "vitest";
import { getNativeAdsBridge, requestNativeReward } from "./native-ads";
import { grantSkin } from "./skin-access";

afterEach(() => { delete window.AndroidBridge; vi.useRealTimers(); });

describe("Unity rewarded bridge", () => {
  function install() {
    window.AndroidBridge = { isNativeApp: () => true, showRewardedAd: vi.fn(), showBannerAd: vi.fn(), hideBannerAd: vi.fn() };
    return window.AndroidBridge;
  }
  it("falls back when the bridge is absent or unavailable", () => {
    expect(getNativeAdsBridge()).toBeNull();
    install().isNativeApp = () => { throw new Error("closed"); };
    expect(getNativeAdsBridge()).toBeNull();
  });
  it("unlocks only the requested skin for 24 hours on completed callback, once", () => {
    const bridge = install();
    const complete = vi.fn(() => grantSkin({}, "frost", 1000));
    const cancel = requestNativeReward("frost", complete, vi.fn());
    expect(bridge.showRewardedAd).toHaveBeenCalledWith("frost");
    window.onRewardedAdCompleted?.("lava");
    expect(complete).not.toHaveBeenCalled();
    const callback = window.onRewardedAdCompleted;
    callback?.("frost"); callback?.("frost");
    expect(complete).toHaveBeenCalledTimes(1);
    expect(complete.mock.results[0]?.value).toEqual({ frost: 86_401_000 });
    cancel();
  });
  it("does not unlock on skipped or failed ads", () => {
    install();
    const complete = vi.fn(), fail = vi.fn();
    const cancel = requestNativeReward("lava", complete, fail);
    window.onRewardedAdFailed?.("lava", "Ad skipped");
    window.onRewardedAdCompleted?.("lava");
    expect(fail).toHaveBeenCalledWith("Ad skipped");
    expect(complete).not.toHaveBeenCalled();
    cancel();
  });
  it("ignores completion after cancellation", () => {
    install();
    const complete = vi.fn();
    const cancel = requestNativeReward("ruby", complete, vi.fn());
    const callback = window.onRewardedAdCompleted;
    cancel(); callback?.("ruby");
    expect(complete).not.toHaveBeenCalled();
  });
  it("fails a timed-out request without granting access", () => {
    vi.useFakeTimers(); install();
    const complete = vi.fn(), fail = vi.fn();
    requestNativeReward("ruby", complete, fail);
    vi.advanceTimersByTime(180_000);
    expect(fail).toHaveBeenCalledWith("Ad timed out. Please retry.");
    expect(complete).not.toHaveBeenCalled();
  });
});