export interface NativeCardAdsBridge {
  isNativeApp(): boolean;
  showNativeAd(slot: number, x: number, y: number, width: number, height: number): void;
  hideNativeAd(slot: number): void;
}
declare global {
  interface Window {
    AdMobBridge?: NativeCardAdsBridge;
  }
}
export function getNativeCardBridge(): NativeCardAdsBridge | null {
  if (typeof window === "undefined") return null;
  try {
    return window.AdMobBridge?.isNativeApp() === true ? window.AdMobBridge : null;
  } catch {
    return null;
  }
}
