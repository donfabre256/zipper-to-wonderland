import { describe, expect, it } from "vitest";

import { obfuscatedAccountId, PLAY_PRODUCT_ID, subscriptionEntitlement } from "../lib/play-subscription";

const userId = "123e4567-e89b-42d3-a456-426614174000";
const purchase = (state: string, expiryTime: string) => ({
  subscriptionState: state,
  lineItems: [{ productId: PLAY_PRODUCT_ID, expiryTime, autoRenewingPlan: {} }],
  externalAccountIdentifiers: { obfuscatedExternalAccountId: obfuscatedAccountId(userId) },
});

describe("Google Play monthly entitlement", () => {
  it("grants all-skin access only when the verified subscription has not expired", () => {
    const now = Date.parse("2026-12-12T00:00:00Z");
    expect(subscriptionEntitlement(purchase("SUBSCRIPTION_STATE_ACTIVE", "2027-01-12T00:00:00Z"), userId, now).active).toBe(true);
    expect(subscriptionEntitlement(purchase("SUBSCRIPTION_STATE_ACTIVE", "2026-12-12T00:00:00Z"), userId, now).active).toBe(false);
  });

  it("keeps cancelled access until expiry but never grants paused, held, or expired access", () => {
    const future = "2027-01-12T00:00:00Z";
    const now = Date.parse("2026-12-12T00:00:00Z");
    expect(subscriptionEntitlement(purchase("SUBSCRIPTION_STATE_CANCELED", future), userId, now).active).toBe(true);
    expect(subscriptionEntitlement(purchase("SUBSCRIPTION_STATE_IN_GRACE_PERIOD", future), userId, now).active).toBe(true);
    for (const state of ["SUBSCRIPTION_STATE_PAUSED", "SUBSCRIPTION_STATE_ON_HOLD", "SUBSCRIPTION_STATE_EXPIRED", "SUBSCRIPTION_STATE_PENDING"]) {
      expect(subscriptionEntitlement(purchase(state, future), userId, now).active).toBe(false);
    }
  });

  it("rejects a purchase token presented under another app account", () => {
    const otherUser = "123e4567-e89b-42d3-a456-426614174001";
    expect(subscriptionEntitlement(purchase("SUBSCRIPTION_STATE_ACTIVE", "2027-01-12T00:00:00Z"), otherUser).active).toBe(false);
  });

  it("rejects a different Play product even with a future expiry", () => {
    const wrongProduct = purchase("SUBSCRIPTION_STATE_ACTIVE", "2027-01-12T00:00:00Z");
    wrongProduct.lineItems[0]!.productId = "other_product";
    expect(subscriptionEntitlement(wrongProduct, userId).active).toBe(false);
  });
});
