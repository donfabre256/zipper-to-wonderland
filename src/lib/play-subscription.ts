import { z } from "zod";

export const PLAY_PRODUCT_ID = "premium_monthly";
export const PLAY_PACKAGE_NAME = "app.zipper.lock";

export const playPurchaseSchema = z.object({
  subscriptionState: z.string(),
  lineItems: z.array(z.object({
    productId: z.string(),
    expiryTime: z.string().datetime({ offset: true }).optional(),
    autoRenewingPlan: z.object({ autoRenewEnabled: z.boolean().optional() }).nullable().optional(),
  })).min(1),
  externalAccountIdentifiers: z.object({
    obfuscatedExternalAccountId: z.string().optional(),
  }).optional(),
}).passthrough();

export type PlayPurchase = z.infer<typeof playPurchaseSchema>;
export type SubscriptionEntitlement = {
  active: boolean;
  expiresAt: string | null;
  autoRenewing: boolean;
};

export function obfuscatedAccountId(userId: string): string {
  return userId.replaceAll("-", "");
}

/** Google Play remains authoritative; cancellation keeps access only until its expiry. */
export function subscriptionEntitlement(
  purchase: PlayPurchase,
  userId: string,
  now = Date.now(),
): SubscriptionEntitlement {
  const accountId = purchase.externalAccountIdentifiers?.obfuscatedExternalAccountId;
  if (accountId !== obfuscatedAccountId(userId)) {
    return { active: false, expiresAt: null, autoRenewing: false };
  }

  const item = purchase.lineItems.find((lineItem) => lineItem.productId === PLAY_PRODUCT_ID);
  const expiry = item?.expiryTime ? Date.parse(item.expiryTime) : Number.NaN;
  if (!item || !Number.isFinite(expiry)) {
    return { active: false, expiresAt: null, autoRenewing: false };
  }

  const accessibleStates = new Set([
    "SUBSCRIPTION_STATE_ACTIVE",
    "SUBSCRIPTION_STATE_CANCELED",
    "SUBSCRIPTION_STATE_IN_GRACE_PERIOD",
  ]);
  return {
    active: accessibleStates.has(purchase.subscriptionState) && expiry > now,
    expiresAt: new Date(expiry).toISOString(),
    autoRenewing: item.autoRenewingPlan?.autoRenewEnabled === true,
  };
}
