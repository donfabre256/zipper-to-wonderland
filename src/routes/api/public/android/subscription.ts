import { createFileRoute } from "@tanstack/react-router";

export const Route = createFileRoute("/api/public/android/subscription")({
  server: {
    handlers: {
      GET: async ({ request }) => {
        const { handleSubscriptionGet } = await import("@/lib/android-subscription.server");
        return handleSubscriptionGet(request).catch(() => Response.json({ error: "Subscription service unavailable" }, { status: 503 }));
      },
      POST: async ({ request }) => {
        const { handleSubscriptionPost } = await import("@/lib/android-subscription.server");
        return handleSubscriptionPost(request).catch(() => Response.json({ error: "Purchase verification unavailable" }, { status: 503 }));
      },
    },
  },
});
