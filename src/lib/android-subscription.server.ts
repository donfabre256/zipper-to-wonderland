import { createClient } from "@supabase/supabase-js";
import { sign as cryptoSign, createPrivateKey } from "node:crypto";
import { z } from "zod";

import type { Database } from "@/integrations/supabase/types";
import {
  PLAY_PACKAGE_NAME,
  PLAY_PRODUCT_ID,
  playPurchaseSchema,
  subscriptionEntitlement,
} from "@/lib/play-subscription";

const verifyInput = z.object({
  purchaseToken: z.string().min(20).max(4096),
});

function cloudClients(accessToken: string) {
  const url = process.env["SUPABASE_URL"];
  const key = process.env["SUPABASE_PUBLISHABLE_KEY"];
  if (!url || !key) throw new Error("Cloud authentication is not configured");
  const options = {
    auth: { storage: undefined, persistSession: false, autoRefreshToken: false },
    global: {
      headers: { Authorization: `Bearer ${accessToken}` },
      fetch: (input: RequestInfo | URL, init?: RequestInit) => {
        const headers = new Headers(init?.headers);
        if (key.startsWith("sb_") && headers.get("Authorization") === `Bearer ${key}`) {
          headers.delete("Authorization");
        }
        headers.set("apikey", key);
        return fetch(input, { ...init, headers });
      },
    },
  };
  const authClient = createClient<Database>(url, key, options);
  const dataClient = createClient<Database>(url, key, options);
  return { authClient, dataClient };
}

function base64Url(value: string | Buffer): string {
  return Buffer.from(value).toString("base64url");
}

async function googlePlayAccessToken(): Promise<string | null> {
  const raw = process.env["GOOGLE_PLAY_SERVICE_ACCOUNT_JSON"];
  if (!raw) return null;
  const credentials = z.object({
    client_email: z.string().email(),
    private_key: z.string().min(100),
    token_uri: z.string().url().optional(),
  }).parse(JSON.parse(raw));
  const issuedAt = Math.floor(Date.now() / 1000);
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = base64Url(JSON.stringify({
    iss: credentials.client_email,
    scope: "https://www.googleapis.com/auth/androidpublisher",
    aud: credentials.token_uri ?? "https://oauth2.googleapis.com/token",
    iat: issuedAt,
    exp: issuedAt + 3600,
  }));
  const unsigned = `${header}.${claims}`;
  const signature = cryptoSign(
    "RSA-SHA256",
    Buffer.from(unsigned),
    createPrivateKey(credentials.private_key),
  ).toString("base64url");
  const response = await fetch(credentials.token_uri ?? "https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${unsigned}.${signature}`,
    }),
  });
  if (!response.ok) {
    console.error("Google Play authentication failed", response.status);
    throw new Error("Google Play authentication failed");
  }
  const token = z.object({ access_token: z.string().min(1) }).parse(await response.json());
  return token.access_token;
}

function json(body: object, status = 200) {
  return Response.json(body, {
    status,
    headers: { "Cache-Control": "no-store" },
  });
}


export async function handleSubscriptionGet(request: Request) {

        const accessToken = request.headers.get("authorization")?.replace(/^Bearer /i, "");
        if (!accessToken) return json({ error: "Sign in required" }, 401);
        const { authClient, dataClient } = cloudClients(accessToken);
        const { data: authData, error: authError } = await authClient.auth.getUser(accessToken);
        if (authError || !authData.user) return json({ error: "Sign in required" }, 401);
        const { data, error } = await dataClient.from("subscriptions")
          .select("product_id, purchase_token, subscription_state, expires_at, auto_renewing")
          .eq("user_id", authData.user.id)
          .maybeSingle();
        if (error) {
          console.error("Subscription read failed", error.message);
          return json({ error: "Subscription status unavailable" }, 500);
        }
        const googleToken = await googlePlayAccessToken();
        if (!googleToken) return json({ active: false, verificationConfigured: false, expiresAt: null, autoRenewing: false });
        if (!data) return json({ active: false, verificationConfigured: true, expiresAt: null, autoRenewing: false });
        const response = await fetch(
          `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PLAY_PACKAGE_NAME}/purchases/subscriptionsv2/tokens/${encodeURIComponent(data.purchase_token)}`,
          { headers: { Authorization: `Bearer ${googleToken}`, Accept: "application/json" } },
        );
        if (response.status === 404 || response.status === 410) return json({ active: false, verificationConfigured: true, expiresAt: null, autoRenewing: false });
        if (!response.ok) return json({ error: "Google Play status unavailable" }, 503);
        const purchase = playPurchaseSchema.parse(await response.json());
        const entitlement = subscriptionEntitlement(purchase, authData.user.id);
        return json({ ...entitlement, verificationConfigured: true, productId: PLAY_PRODUCT_ID, state: purchase.subscriptionState });
}

export async function handleSubscriptionPost(request: Request) {

        const accessToken = request.headers.get("authorization")?.replace(/^Bearer /i, "");
        if (!accessToken) return json({ error: "Sign in required" }, 401);
        const parsed = verifyInput.safeParse(await request.json().catch(() => null));
        if (!parsed.success) return json({ error: "Invalid purchase" }, 400);
        const { authClient } = cloudClients(accessToken);
        const { data: authData, error: authError } = await authClient.auth.getUser(accessToken);
        if (authError || !authData.user) return json({ error: "Sign in required" }, 401);

        const googleToken = await googlePlayAccessToken();
        if (!googleToken) return json({ error: "Play verification is not configured" }, 503);
        const token = encodeURIComponent(parsed.data.purchaseToken);
        const purchaseResponse = await fetch(
          `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PLAY_PACKAGE_NAME}/purchases/subscriptionsv2/tokens/${token}`,
          { headers: { Authorization: `Bearer ${googleToken}`, Accept: "application/json" } },
        );
        if (!purchaseResponse.ok) {
          console.error("Google Play purchase verification failed", purchaseResponse.status);
          return json({ error: "Google Play could not verify this purchase" }, 502);
        }
        const purchase = playPurchaseSchema.parse(await purchaseResponse.json());
        const entitlement = subscriptionEntitlement(purchase, authData.user.id);
        if (!entitlement.expiresAt) return json({ error: "This purchase belongs to a different account or product" }, 403);

        const { supabaseAdmin } = await import("@/integrations/supabase/client.server");
        const { error } = await supabaseAdmin.from("subscriptions").upsert({
          user_id: authData.user.id,
          product_id: PLAY_PRODUCT_ID,
          purchase_token: parsed.data.purchaseToken,
          subscription_state: purchase.subscriptionState,
          expires_at: entitlement.expiresAt,
          auto_renewing: entitlement.autoRenewing,
          updated_at: new Date().toISOString(),
        });
        if (error) {
          console.error("Verified subscription save failed", error.message);
          return json({ error: "Could not save subscription" }, 500);
        }
        return json({
          verificationConfigured: true,
          active: entitlement.active,
          productId: PLAY_PRODUCT_ID,
          state: purchase.subscriptionState,
          expiresAt: entitlement.expiresAt,
          autoRenewing: entitlement.autoRenewing,
        });
}
