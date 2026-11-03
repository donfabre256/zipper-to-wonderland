import { useEffect, useState } from "react";
import { Wifi } from "lucide-react";

type Battery = { level: number; charging: boolean; addEventListener: (e: string, f: () => void) => void };

export function StatusBar({ time }: { time: string }) {
  const [battery, setBattery] = useState({ level: 100, charging: false });
  useEffect(() => {
    const nav = navigator as Navigator & { getBattery?: () => Promise<Battery> };
    let alive = true;
    nav.getBattery?.().then(b => {
      const sync = () => { if (alive) setBattery({ level: Math.round(b.level * 100), charging: b.charging }); };
      sync(); b.addEventListener("levelchange", sync); b.addEventListener("chargingchange", sync);
    }).catch(() => {});
    return () => { alive = false; };
  }, []);
  return (
    <div role="status" aria-label="Phone status" className="pointer-events-none absolute inset-x-0 top-0 z-20 flex h-[calc(env(safe-area-inset-top)+1.75rem)] items-end justify-between px-5 pb-1 text-xs font-semibold text-foreground drop-shadow">
      <span className="flex items-center gap-1.5"><span className="tabular-nums">{time}</span><span className="font-medium opacity-80">Zipper</span></span>
      <span className="flex items-center gap-1.5">
        <span aria-label="Signal" className="flex items-end gap-[2px]">
          {[4, 6, 8, 10].map(h => <span key={h} className="w-[3px] rounded-sm bg-foreground" style={{ height: h }} />)}
        </span>
        <Wifi aria-label="Wi-Fi" className="h-3.5 w-3.5" />
        <span className="tabular-nums">{battery.level}%</span>
        <span aria-label="Battery" className="relative flex h-3 w-6 items-center rounded-[3px] border border-foreground p-[1px]">
          <span className={`h-full rounded-[1px] ${battery.level <= 20 && !battery.charging ? "bg-destructive" : "bg-foreground"}`} style={{ width: `${battery.level}%` }} />
          <span className="absolute -right-[3px] h-1.5 w-[2px] rounded-r bg-foreground" />
        </span>
      </span>
    </div>
  );
}
