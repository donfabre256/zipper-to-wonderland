import { beforeEach, expect, it, vi } from "vitest";

const { getUser, maybeSingle } = vi.hoisted(() => ({ getUser: vi.fn(), maybeSingle: vi.fn() }));
vi.mock("@supabase/supabase-js", () => ({
  createClient: () => ({
    auth: { getUser },
    from: () => ({ select: () => ({ eq: () => ({ maybeSingle }) }) }),
  }),
}));
import { handleSubscriptionGet, handleSubscriptionPost } from "../lib/android-subscription.server";

beforeEach(() => {
  vi.stubEnv("SUPABASE_URL", "https://cloud.example.test");
  vi.stubEnv("SUPABASE_PUBLISHABLE_KEY", "sb_publishable_test");
  vi.stubEnv("GOOGLE_PLAY_SERVICE_ACCOUNT_JSON", "");
  getUser.mockResolvedValue({ data: { user: { id: "123e4567-e89b-42d3-a456-426614174000" } }, error: null });
  maybeSingle.mockResolvedValue({ data: null, error: null });
});

it("rejects callers without authentication before reading subscription data", async () => {
  const response = await handleSubscriptionGet(new Request("https://app.example.test/api/public/android/subscription"));
  expect(response.status).toBe(401);
});

it("rejects an invalid account token before providing private status", async () => {
  getUser.mockResolvedValueOnce({ data: { user: null }, error: { message: "Invalid token" } });
  const response = await handleSubscriptionGet(new Request("https://app.example.test/api/public/android/subscription", {
    headers: { Authorization: "Bearer invalid" },
  }));
  expect(response.status).toBe(401);
});

it("reports checkout unavailable without Play verification credentials and never grants access", async () => {
  const response = await handleSubscriptionGet(new Request("https://app.example.test/api/public/android/subscription", {
    headers: { Authorization: "Bearer valid" },
  }));
  expect(await response.json()).toMatchObject({ active: false, verificationConfigured: false });
  const purchase = await handleSubscriptionPost(new Request("https://app.example.test/api/public/android/subscription", {
    method: "POST", headers: { Authorization: "Bearer valid", "Content-Type": "application/json" },
    body: JSON.stringify({ purchaseToken: "unverified-purchase-token" }),
  }));
  expect(purchase.status).toBe(503);
});
