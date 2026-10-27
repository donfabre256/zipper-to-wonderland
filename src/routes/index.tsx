import { createFileRoute } from "@tanstack/react-router";
import { ZipperLock } from "@/components/ZipperLock";

export const Route = createFileRoute("/")({
  head: () => ({
    meta: [
      { title: "Zipper Lock Screen" },
      { name: "description", content: "Unzip a realistic metal zipper to unlock your screen." },
      { property: "og:title", content: "Zipper Lock Screen" },
      { property: "og:description", content: "Unzip a realistic metal zipper to unlock your screen." },
      { property: "og:type", content: "website" },
      { name: "twitter:card", content: "summary_large_image" },
    ],
  }),
  component: ZipperLock,
});
