import { act, render } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { NativeSkinCard } from "./NativeSkinCard";

afterEach(() => {
  delete window.AdMobBridge;
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  vi.useRealTimers();
});
it("requests visible native creatives every 45 seconds and removes them on dismissal", () => {
  vi.useFakeTimers();
  vi.stubGlobal(
    "ResizeObserver",
    class {
      observe() {}
      disconnect() {}
    },
  );
  vi.stubGlobal("requestAnimationFrame", () => 1);
  vi.stubGlobal("cancelAnimationFrame", vi.fn());
  vi.spyOn(HTMLElement.prototype, "getBoundingClientRect").mockReturnValue({
    x: 10,
    y: 50,
    top: 50,
    bottom: 350,
    left: 10,
    right: 110,
    width: 100,
    height: 300,
    toJSON() {},
  });
  const show = vi.fn(),
    hide = vi.fn();
  window.AdMobBridge = { isNativeApp: () => true, showNativeAd: show, hideNativeAd: hide };
  const view = render(<NativeSkinCard slot={2} />);
  act(() => vi.advanceTimersByTime(44_999));
  expect(show).not.toHaveBeenCalled();
  act(() => vi.advanceTimersByTime(1));
  expect(show).toHaveBeenCalledWith(
    2,
    10 / window.innerWidth,
    50 / window.innerHeight,
    100 / window.innerWidth,
    300 / window.innerHeight,
  );
  view.unmount();
  expect(hide).toHaveBeenCalledWith(2);
  act(() => vi.advanceTimersByTime(45_000));
  expect(show).toHaveBeenCalledTimes(1);
});
