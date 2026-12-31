

import { createFileRoute } from "@tanstack/react-router";
import { Download } from "lucide-react";
import { ZipperLock } from "@/components/ZipperLock";

/** Always the newest APK: every GitHub Actions build replaces this file. */
const APK_URL =
  "https://github.com/donfabre256/zipper-to-wonderland/releases/download/apk/zipper-lock-screen.apk";

function HomePage() {
  return (
    <>
      <ZipperLock />
      <a
        href={APK_URL}
        download
        className="fixed right-4 top-[calc(env(safe-area-inset-top)+0.75rem)] z-50 flex items-center gap-2 rounded-full bg-glass px-4 py-2 text-sm font-semibold text-foreground backdrop-blur-md"
      >
        <Download className="h-4 w-4" aria-hidden />
        Download APK
      </a>
    </>
  );
}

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
  component: HomePage,
});

