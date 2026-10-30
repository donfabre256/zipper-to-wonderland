import { describe, expect, it } from "vitest";
import { PHOTO_SKINS } from "./photo-skins";

describe("uploaded zipper skins", () => {
  it.each(["frost", "lava", "diamond"])("provides independent moving photo hardware for %s", (id) => {
    const skin = PHOTO_SKINS.find((entry) => entry.id === id);
    expect(skin).toBeDefined();
    expect(skin?.hardware?.pull).toContain(`${id}-pull.png`);
    expect(skin?.hardware?.tooth).toContain(`${id}-tooth.png`);
    expect(skin?.cover).not.toBe(skin?.preview);
  });
});

describe("screenshot skin pack", () => {
  it("includes all 20 screenshot skins with unique ids", () => {
    const ids = [
      "pearl-silk", "velvet-gold", "rose-gold", "leather-silver", "emerald",
      "sapphire", "ruby", "amethyst", "onyx", "pearl-white",
      "candy", "fire-dragon", "ice-dragon", "lightning", "blood-drip",
      "toxic-slime", "gold-bar", "silver-bullet", "monogram", "streetwear",
    ];
    for (const id of ids) {
      const skin = PHOTO_SKINS.find((entry) => entry.id === id);
      expect(skin, id).toBeDefined();
      expect(skin?.cover, id).toContain(`skin-${id}.jpg`);
    }
    expect(new Set(PHOTO_SKINS.map((s) => s.id)).size).toBe(PHOTO_SKINS.length);
  });
});
