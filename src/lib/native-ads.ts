export interface AndroidAdsBridge {
  isNativeApp(): boolean;
  showRewardedAd(skinId: string): void;
  showBannerAd(): void;
  hideBannerAd(): void;
}

declare global {
  interface Window {
    AndroidBridge?: AndroidAdsBridge;
    onRewardedAdCompleted?: (skinId: string) => void;
    onRewardedAdFailed?: (skinId: string, reason: string) => void;
  }
}

export function getNativeAdsBridge(): AndroidAdsBridge | null {
  if (typeof window === "undefined") return null;
  try {
    const bridge = window.AndroidBridge;
    return bridge?.isNativeApp() === true ? bridge : null;
  } catch { return null; }
}

// A single active request prevents duplicate callbacks or another skin's result
// from granting access. This is client-side access, not an anti-fraud boundary.
let pending: { skinId: string; complete: () => void; fail: (reason: string) => void } | null = null;

export function requestNativeReward(skinId: string, complete: () => void, fail: (reason: string) => void) {
  const bridge = getNativeAdsBridge();
  if (!bridge) { fail("Native ads are unavailable."); return () => {}; }
  if (pending) { fail("Another ad is already playing."); return () => {}; }
  const request = { skinId, complete, fail };
  pending = request;
  const finish = (id: string, reason?: string) => {
    if (pending !== request || id !== skinId) return;
    pending = null;
    cleanup();
    if (reason === undefined) complete(); else fail(reason);
  };
  const completed = (id: string) => finish(id);
  const failed = (id: string, reason: string) => finish(id, reason || "Ad unavailable. Please retry.");
  window.onRewardedAdCompleted = completed;
  window.onRewardedAdFailed = failed;
  const timer = window.setTimeout(() => finish(skinId, "Ad timed out. Please retry."), 180_000);
  function cleanup() {
    window.clearTimeout(timer);
    if (window.onRewardedAdCompleted === completed) delete window.onRewardedAdCompleted;
    if (window.onRewardedAdFailed === failed) delete window.onRewardedAdFailed;
  }
  try { bridge.showRewardedAd(skinId); } catch { finish(skinId, "Could not start the ad. Please retry."); }
  return () => { if (pending === request) pending = null; cleanup(); };
}