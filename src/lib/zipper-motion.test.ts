import { describe, expect, it } from "vitest";
import { progressAtPointer, releaseMode } from "./zipper-motion";

describe("finger tracking", () => {
  it("tracks the exact finger displacement without easing lag", () => {
    expect(progressAtPointer(420, 50, 844)).toBe(0.5);
    expect(progressAtPointer(582, 50, 844)).toBe(0.75);
  });
  it("clamps dragging at the screen endpoints", () => {
    expect(progressAtPointer(-100, 50, 844)).toBe(0);
    expect(progressAtPointer(1500, 50, 844)).toBe(1);
  });
  it("opens at 80 percent and springs back below 80 percent", () => {
    expect(releaseMode(0.8)).toBe("open");
    expect(releaseMode(0.799)).toBe("spring");
  });
  it("springs closed after a cancelled gesture", () => {
    expect(releaseMode(0.95, true)).toBe("spring");
  });
});