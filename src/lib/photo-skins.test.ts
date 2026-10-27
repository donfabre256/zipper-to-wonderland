import { describe, expect, it } from "vitest";
import { PHOTO_SKINS } from "./photo-skins";

describe("uploaded zipper skins", () => {
  it.each(["frost", "lava", "diamond"])("provides independent moving photo hardware for %s", (id) => {
    const skin = PHOTO_SKINS.find((entry) => entry.id === id);
    expect(skin).toBeDefined();
    expect(skin?.hardware.pull).toContain(`${id}-pull.png`);
    expect(skin?.hardware.tooth).toContain(`${id}-tooth.png`);
    expect(skin?.cover).not.toBe(skin?.preview);
  });
});