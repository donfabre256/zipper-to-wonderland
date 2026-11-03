import { expect, it } from "vitest";
import { formatClock, parseSettings } from "./lock-settings";

it("shows 12h and 24h clock formats", () => {
  const d = new Date(2026, 0, 1, 15, 5);
  expect(formatClock(d, false)).toBe("3:05");
  expect(formatClock(d, true)).toBe("15:05");
  expect(formatClock(new Date(2026, 0, 1, 0, 7), false)).toBe("12:07");
});

it("keeps sound and vibration on by default and remembers turning them off", () => {
  expect(parseSettings(null)).toEqual({ sound: true, haptics: true, clock24: false });
  expect(parseSettings('{"sound":false,"haptics":false,"clock24":true}')).toEqual({ sound: false, haptics: false, clock24: true });
});
