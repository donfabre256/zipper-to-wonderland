import { act, render } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { SkinAd } from "./SkinAds";

afterEach(() => { delete window.AndroidBridge; vi.useRealTimers(); });

it("requests the native banner every 30 seconds and hides it when dismissed", () => {
  vi.useFakeTimers();
  const show = vi.fn(), hide = vi.fn();
  window.AndroidBridge = { isNativeApp: () => true, showRewardedAd: vi.fn(), showBannerAd: show, hideBannerAd: hide };
  const view = render(<SkinAd banner />);
  expect(show).toHaveBeenCalledTimes(1);
  act(() => vi.advanceTimersByTime(29_999));
  expect(show).toHaveBeenCalledTimes(1);
  act(() => vi.advanceTimersByTime(1));
  expect(show).toHaveBeenCalledTimes(2);
  view.unmount();
  expect(hide).toHaveBeenCalledTimes(1);
  act(() => vi.advanceTimersByTime(30_000));
  expect(show).toHaveBeenCalledTimes(2);
});
it("rotates the native ad card to a new creative every 45 seconds", () => {
  vi.useFakeTimers();
  const view = render(<SkinAd />);
  const card = () => view.container.querySelector("aside")!.getAttribute("data-creative");
  expect(card()).toBe("0");
  act(() => vi.advanceTimersByTime(44_999));
  expect(card()).toBe("0");
  act(() => vi.advanceTimersByTime(1));
  expect(card()).toBe("1");
});
