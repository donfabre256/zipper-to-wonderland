export const SETTINGS_KEY = "zipper-settings-v1";
export type LockSettings = { sound: boolean; haptics: boolean; clock24: boolean };
export const DEFAULT_SETTINGS: LockSettings = { sound: true, haptics: true, clock24: false };

export function parseSettings(raw: string | null): LockSettings {
  try {
    const v: unknown = JSON.parse(raw ?? "{}");
    if (!v || typeof v !== "object") return DEFAULT_SETTINGS;
    const o = v as Record<string, unknown>;
    const pick = (k: keyof LockSettings) => typeof o[k] === "boolean" ? o[k] as boolean : DEFAULT_SETTINGS[k];
    return { sound: pick("sound"), haptics: pick("haptics"), clock24: pick("clock24") };
  } catch { return DEFAULT_SETTINGS; }
}

export function formatClock(d: Date, clock24: boolean) {
  const h = d.getHours(), m = String(d.getMinutes()).padStart(2, "0");
  return clock24 ? `${String(h).padStart(2, "0")}:${m}` : `${h % 12 || 12}:${m}`;
}

/** Idle hop of the puller in px: a quick bounce every 2.4s, still otherwise. */
export function idleBounce(ms: number) {
  const phase = (ms % 2400) / 2400;
  return phase < 0.3 ? Math.abs(Math.sin((phase / 0.3) * Math.PI * 2)) * 9 * (1 - phase / 0.3) : 0;
}
