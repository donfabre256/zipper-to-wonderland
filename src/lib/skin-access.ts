export const FREE_SKIN_COUNT = 1;
export const UNLOCK_DURATION_MS = 24 * 60 * 60 * 1000;
export const BANNER_REFRESH_MS = 30_000;
export const NATIVE_CARD_ROTATE_MS = 45_000;
export const REWARDED_SECONDS = 10;
export const SKIN_ACCESS_KEY = "zipper-skin-access-v1";
export type SkinGrants = Record<string, number>;

export function canUseSkin(index: number, id: string, grants: SkinGrants, now: number) {
  return index >= 0 && (index < FREE_SKIN_COUNT || (grants[id] ?? 0) > now);
}
export function grantSkin(grants: SkinGrants, id: string, now: number): SkinGrants {
  return { ...grants, [id]: now + UNLOCK_DURATION_MS };
}
export function parseGrants(raw: string | null, now: number): SkinGrants {
  try {
    const value: unknown = JSON.parse(raw ?? "{}");
    if (!value || typeof value !== "object" || Array.isArray(value)) return {};
    return Object.fromEntries(Object.entries(value).filter(([, expiry]) =>
      typeof expiry === "number" && Number.isFinite(expiry) && expiry > now && expiry <= now + UNLOCK_DURATION_MS));
  } catch { return {}; }
}
export function countdown(expiry: number, now: number) {
  const seconds = Math.max(0, Math.ceil((expiry - now) / 1000));
  return [Math.floor(seconds / 3600), Math.floor(seconds / 60) % 60, seconds % 60]
    .map((part) => String(part).padStart(2, "0")).join(":");
}