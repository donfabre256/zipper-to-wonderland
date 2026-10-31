import { useEffect, useState } from "react";
import { ArrowUpRight, BadgeDollarSign, Sparkles } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogTitle, DialogDescription } from "@/components/ui/dialog";
import { BANNER_REFRESH_MS } from "@/lib/skin-access";

const ADS = ["A little more wonder", "Make it your own", "Your next favorite look"];

export function SkinAd({ banner = false }: { banner?: boolean }) {
  const [creative, setCreative] = useState(0);
  const [details, setDetails] = useState(false);
  useEffect(() => {
    if (!banner) return;
    const timer = setInterval(() => setCreative(value => (value + 1) % ADS.length), BANNER_REFRESH_MS);
    return () => clearInterval(timer);
  }, [banner]);
  return <>
    <aside aria-label={banner ? "Sponsored banner" : "Sponsored skin-pack card"} data-creative={creative}
      className={banner ? "mt-4 flex min-h-24 items-center gap-3 border-y border-border py-3" : "flex min-w-0 flex-col items-center justify-center gap-3 rounded-lg border border-primary/40 bg-primary/10 p-2 text-center"}>
      <BadgeDollarSign className="h-7 w-7 shrink-0 text-primary" />
      <div className="min-w-0 flex-1">
        <span className="text-[10px] font-medium uppercase text-primary">Sponsored · Demo ad</span>
        <h3 className="mt-1 whitespace-normal text-sm font-semibold">{ADS[creative]}</h3>
      </div>
      <Button size="sm" variant="outline" className="max-w-full gap-1 whitespace-normal text-xs" onClick={() => setDetails(true)}>View offer <ArrowUpRight className="h-3 w-3 shrink-0" /></Button>
    </aside>
    <Dialog open={details} onOpenChange={setDetails}><DialogContent className="max-w-[calc(100%-2rem)] sm:max-w-sm">
      <Sparkles className="h-8 w-8 text-primary" /><DialogTitle>Demo sponsored offer</DialogTitle>
      <DialogDescription>This is a sample ad placement. No purchase or advertiser connection is active.</DialogDescription>
      <Button onClick={() => setDetails(false)}>Done</Button>
    </DialogContent></Dialog>
  </>;
}