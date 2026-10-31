import { describe, expect, it } from "vitest";
import { BANNER_REFRESH_MS, canUseSkin, countdown, grantSkin, parseGrants } from "./skin-access";

describe("skin monetization rules", () => {
  it("allows exactly the first three skins without a reward", () => {
    expect([0, 1, 2, 3, 4].map(i => canUseSkin(i, `skin-${i}`, {}, 1000))).toEqual([true, true, true, false, false]);
  });
  it("grants only the rewarded skin for exactly 24 hours", () => {
    const grants = grantSkin({}, "frost", 1000);
    expect(grants["frost"]).toBe(86_401_000);
    expect(canUseSkin(3, "frost", grants, 86_400_999)).toBe(true);
    expect(canUseSkin(3, "frost", grants, 86_401_000)).toBe(false);
    expect(canUseSkin(4, "lava", grants, 1001)).toBe(false);
  });
  it("restores valid persisted rewards and rejects expired or malformed values", () => {
    expect(parseGrants(JSON.stringify({ frost: 86_401_000, lava: 500, invalid: "forever" }), 1000)).toEqual({ frost: 86_401_000 });
    expect(parseGrants("broken", 1000)).toEqual({});
    expect(countdown(86_401_000, 1000)).toBe("24:00:00");
  });
  it("refreshes banners every 30 seconds", () => { expect(BANNER_REFRESH_MS).toBe(30_000); });
});