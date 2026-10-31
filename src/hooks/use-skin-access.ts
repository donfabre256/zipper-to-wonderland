import { useEffect, useState } from "react";
import { grantSkin, parseGrants, SKIN_ACCESS_KEY, type SkinGrants } from "@/lib/skin-access";

export function useSkinAccess() {
  const [grants, setGrants] = useState<SkinGrants>({});
  const [clock, setClock] = useState(0);
  const [ready, setReady] = useState(false);
  useEffect(() => {
    const restore = () => {
      const now = Date.now();
      setClock(now);
      try { setGrants(parseGrants(localStorage.getItem(SKIN_ACCESS_KEY), now)); } catch { setGrants({}); }
      setReady(true);
    };
    restore();
    const tick = setInterval(() => setClock(Date.now()), 1000);
    window.addEventListener("storage", restore);
    document.addEventListener("visibilitychange", restore);
    return () => { clearInterval(tick); window.removeEventListener("storage", restore); document.removeEventListener("visibilitychange", restore); };
  }, []);
  const unlock = (id: string) => {
    const now = Date.now();
    try {
      const next = grantSkin(parseGrants(localStorage.getItem(SKIN_ACCESS_KEY), now), id, now);
      localStorage.setItem(SKIN_ACCESS_KEY, JSON.stringify(next));
      setGrants(next); setClock(now);
      return true;
    } catch { return false; }
  };
  return { grants, clock, ready, unlock };
}