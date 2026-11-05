import { describe, expect, it, vi } from "vitest";
import { coverBrightness, createCoverCache, skinCoverSource } from "./skin-images";

describe("skin image loading", () => {
  it("uses lightweight covers on high-density phones", () => {
    const skin = { cover: "full.webp", coverSm: "small.webp" };
    expect(skinCoverSource(skin, 390, 3)).toBe("small.webp");
    expect(skinCoverSource(skin, 1280, 1)).toBe("full.webp");
    expect(skinCoverSource({ cover: "only.webp" }, 390, 2)).toBe("only.webp");
  });
  it("reuses concurrent and revisited cover decoding", async () => {
    const load = vi.fn(async (url: string) => url);
    const cached = createCoverCache(3, load);
    await Promise.all([cached("a"), cached("a")]);
    await cached("a");
    expect(load).toHaveBeenCalledTimes(1);
  });
  it("retains only three covers and evicts the least recently used", async () => {
    const load = vi.fn(async (url: string) => url);
    const cached = createCoverCache(3, load);
    for (const url of ["a", "b", "c", "a", "d", "a", "b"]) await cached(url);
    expect(load.mock.calls.map(([url]) => url)).toEqual(["a", "b", "c", "d", "b"]);
  });
  it("allows a failed download to retry", async () => {
    const load = vi.fn().mockRejectedValueOnce(new Error("offline")).mockResolvedValueOnce("ok");
    const cached = createCoverCache(3, load);
    await expect(cached("a")).rejects.toThrow("offline");
    await expect(cached("a")).resolves.toBe("ok");
    expect(load).toHaveBeenCalledTimes(2);
  });
  it("lifts dark skins more than light skins", () => {
    expect(coverBrightness(0.1)).toBeCloseTo(1.535);
    expect(coverBrightness(0.35)).toBeCloseTo(1.3225);
    expect(coverBrightness(0.8)).toBe(1.08);
    expect(coverBrightness(0)).toBe(1.6);
  });
});
