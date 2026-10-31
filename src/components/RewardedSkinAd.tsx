import { useEffect, useState } from "react";
import { Play, Gift, Pause } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogTitle, DialogDescription } from "@/components/ui/dialog";
import { REWARDED_SECONDS } from "@/lib/skin-access";

export function RewardedSkinAd({ name, onClose, onClaim }: { name: string; onClose: () => void; onClaim: () => boolean }) {
  const [remaining, setRemaining] = useState(REWARDED_SECONDS);
  const [playing, setPlaying] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => {
    if (!playing || remaining === 0) return;
    const timer = setInterval(() => {
      if (document.visibilityState === "visible") setRemaining(value => Math.max(0, value - 1));
    }, 1000);
    return () => clearInterval(timer);
  }, [playing, remaining]);
  return <Dialog open onOpenChange={open => { if (!open) onClose(); }}>
    <DialogContent className="max-w-[calc(100%-2rem)] sm:max-w-sm">
      <DialogTitle>{name}</DialogTitle>
      <DialogDescription>Watch Ad to Unlock for 24 Hours</DialogDescription>
      <div className="flex aspect-video flex-col items-center justify-center gap-3 rounded-lg bg-primary/10 text-primary">
        <Gift className="h-12 w-12" /><span className="text-xs uppercase">Rewarded ad simulation</span>
        <span className="text-3xl font-semibold tabular-nums">{remaining === 0 ? "Reward ready" : `${remaining}s`}</span>
      </div>
      <progress aria-label="Ad watch progress" max={REWARDED_SECONDS} value={REWARDED_SECONDS - remaining} className="h-2 w-full accent-primary" />
      {remaining > 0 ? <Button onClick={() => setPlaying(value => !value)}>{playing ? <Pause className="h-4 w-4" /> : <Play className="h-4 w-4" />}{playing ? "Pause ad" : "Watch ad"}</Button>
        : <Button onClick={() => { if (!onClaim()) setError("Allow browser storage to save your 24-hour unlock."); }}><Gift className="h-4 w-4" />Unlock for 24 hours</Button>}
      {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
      <Button variant="ghost" onClick={onClose}>Cancel</Button>
    </DialogContent>
  </Dialog>;
}