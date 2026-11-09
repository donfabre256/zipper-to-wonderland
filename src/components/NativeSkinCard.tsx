import { useEffect, useRef } from "react";
import { BadgeDollarSign } from "lucide-react";
import { getNativeCardBridge } from "@/lib/native-card-ads";
import { NATIVE_CARD_ROTATE_MS } from "@/lib/skin-access";

export function NativeSkinCard({ slot }: { slot: number }) {
  const ref = useRef<HTMLElement>(null);
  useEffect(() => {
    const bridge = getNativeCardBridge();
    const element = ref.current;
    if (!bridge || !element) return;
    let frame = 0;
    let settle = 0;
    const hide = () => {
      try {
        bridge.hideNativeAd(slot);
      } catch {
        /* Activity closed. */
      }
    };
    const update = () => {
      const box = element.getBoundingClientRect();
      const drawer = element.closest('[role="dialog"]')?.getBoundingClientRect();
      const top = Math.max(0, drawer?.top ?? 0),
        bottom = Math.min(window.innerHeight, drawer?.bottom ?? window.innerHeight);
      if (
        document.visibilityState !== "visible" ||
        box.width <= 0 ||
        box.height <= 0 ||
        box.top < top ||
        box.bottom > bottom ||
        box.left < 0 ||
        box.right > window.innerWidth
      ) {
        hide();
        return;
      }
      try {
        bridge.showNativeAd(
          slot,
          box.left / window.innerWidth,
          box.top / window.innerHeight,
          box.width / window.innerWidth,
          box.height / window.innerHeight,
        );
      } catch {
        hide();
      }
    };
    const schedule = () => {
      cancelAnimationFrame(frame);
      frame = requestAnimationFrame(update);
    };
    const scroll = () => {
      hide();
      window.clearTimeout(settle);
      settle = window.setTimeout(schedule, 150);
    };
    const observer = new ResizeObserver(schedule);
    observer.observe(element);
    document.addEventListener("scroll", scroll, true);
    document.addEventListener("visibilitychange", schedule);
    window.addEventListener("resize", schedule);
    const interval = setInterval(update, NATIVE_CARD_ROTATE_MS);
    const opened = window.setTimeout(schedule, 400);
    schedule();
    return () => {
      cancelAnimationFrame(frame);
      window.clearTimeout(opened);
      window.clearTimeout(settle);
      clearInterval(interval);
      observer.disconnect();
      document.removeEventListener("scroll", scroll, true);
      document.removeEventListener("visibilitychange", schedule);
      window.removeEventListener("resize", schedule);
      hide();
    };
  }, [slot]);
  return (
    <aside
      ref={ref}
      aria-label="Sponsored skin-pack card"
      className="flex min-h-64 min-w-0 flex-col items-center justify-center gap-2 rounded-lg border border-border bg-muted text-muted-foreground"
    >
      <BadgeDollarSign className="h-7 w-7" />
      <span className="text-[10px] uppercase">Sponsored</span>
    </aside>
  );
}
