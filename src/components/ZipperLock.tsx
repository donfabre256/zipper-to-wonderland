import { useEffect, useRef, useState } from "react";
import { Search, Mic, Palette, Upload, Lock, Phone, MessageCircle, Camera, Music, Map, Settings, Mail, Calendar, Image as ImageIcon, Globe, Cloud, Clock } from "lucide-react";
import jjk from "@/assets/wall-jjk.jpg";
import fire from "@/assets/wall-fire.jpg";
import coverClash from "@/assets/cover-clash.jpg";
import coverInferno from "@/assets/cover-inferno.jpg";
import coverCursed from "@/assets/cover-cursed.jpg";

type Wall = { id: string; name: string; src: string; cover: string; tape: string; tapeDark: string; emblem: string; glow: string };
const WALLS: Wall[] = [
  { id: "cursed", name: "Cursed Clash", cover: coverCursed, src: jjk, tape: "#2a3fd1", tapeDark: "#0d1660", emblem: "⚡", glow: "#4f7bff" },
  { id: "inferno", name: "Inferno Moon", cover: coverInferno, src: fire, tape: "#1f6be0", tapeDark: "#0a2a70", emblem: "🔥", glow: "#ff7a1a" },
  { id: "clash", name: "Blade Rivals", cover: coverClash, src: jjk, tape: "#1a1a1a", tapeDark: "#000000", emblem: "⚡", glow: "#ff3b3b" },
];

const SPACING = 12;
const TOP = 46;

function makeTooth(dpr: number) {
  const w = 22, h = 11;
  const c = document.createElement("canvas");
  c.width = w * dpr; c.height = h * dpr;
  const g = c.getContext("2d")!;
  g.scale(dpr, dpr);
  const gr = g.createLinearGradient(0, 0, 0, h);
  gr.addColorStop(0, "#fff4c8"); gr.addColorStop(0.25, "#f1c75b"); gr.addColorStop(0.5, "#b07a1c");
  gr.addColorStop(0.72, "#e3b04a"); gr.addColorStop(1, "#4d3206");
  g.fillStyle = gr;
  // scoop shape: flat base on the tape, rounded head pointing toward the center
  g.beginPath();
  g.moveTo(0, 2); g.lineTo(12, 1.5);
  g.bezierCurveTo(22, 0, 22, h, 12, h - 1.5);
  g.lineTo(0, h - 2); g.closePath();
  g.fill();
  g.strokeStyle = "rgba(50,30,0,0.75)"; g.lineWidth = 0.8; g.stroke();
  // head dimple + specular
  const hg = g.createRadialGradient(15, h / 2 - 1, 0.5, 15, h / 2, 5);
  hg.addColorStop(0, "rgba(255,255,240,0.95)"); hg.addColorStop(1, "rgba(255,255,240,0)");
  g.fillStyle = hg; g.beginPath(); g.arc(15, h / 2, 5, 0, Math.PI * 2); g.fill();
  g.fillStyle = "rgba(255,255,255,0.7)"; g.fillRect(2, 2.5, 9, 1);
  return c;
}

export function ZipperLock() {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [wallIdx, setWallIdx] = useState(0);
  const [custom, setCustom] = useState<string | null>(null);
  const [unlocked, setUnlocked] = useState(false);
  const [showPicker, setShowPicker] = useState(false);
  const [now, setNow] = useState<Date | null>(null);
  const [progress, setProgress] = useState(0);
  const state = useRef({ p: 0, v: 0, extra: 0, mode: "idle" as "idle" | "drag" | "spring" | "open" | "done", off: 0, lastTooth: 0, lastClick: 0 });
  const audio = useRef<{ ctx: AudioContext; buf: AudioBuffer } | null>(null);
  const tapeRef = useRef<Wall>(WALLS[0]!);
  const coverImg = useRef<HTMLImageElement | null>(null);

  const wall: Wall = wallIdx < WALLS.length ? WALLS[wallIdx]! : { id: "custom", name: "Custom", src: jjk, cover: custom ?? coverCursed, tape: "#2a2a2a", tapeDark: "#000", emblem: "★", glow: "#f1c75b" };
  tapeRef.current = wall;

  useEffect(() => {
    const img = new Image();
    img.src = wall.cover;
    img.onload = () => { coverImg.current = img; };
  }, [wall.cover]);

  useEffect(() => {
    setNow(new Date());
    const t = setInterval(() => setNow(new Date()), 1000);
    return () => clearInterval(t);
  }, []);

  useEffect(() => {
    const cv = canvasRef.current!;
    const ctx = cv.getContext("2d")!;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    let W = 0, H = 0;
    const resize = () => {
      W = window.innerWidth; H = window.innerHeight;
      cv.width = W * dpr; cv.height = H * dpr;
      cv.style.width = W + "px"; cv.style.height = H + "px";
    };
    resize();
    window.addEventListener("resize", resize);
    const fabric = ctx.createPattern(makeFabric(), "repeat")!;
    const tooth = makeTooth(dpr);
    const s = state.current;
    const range = () => H - TOP - 150;
    const sliderY = () => TOP + s.p * range();

    const gap = (y: number, sY: number) => {
      if (y >= sY) return 0;
      const t = (sY - y) / Math.max(sY, 1);
      const open = Math.min(1, Math.max(0, s.p) * 1.25);
      return (W * 0.5 * open) * Math.pow(t, 0.85) + s.extra * W * 0.7 * t + s.extra * W * 0.2;
    };

    const click = () => {
      const a = audio.current; if (!a) return;
      const t = performance.now(); if (t - s.lastClick < 14) return;
      s.lastClick = t;
      const src = a.ctx.createBufferSource(); src.buffer = a.buf;
      const bp = a.ctx.createBiquadFilter(); bp.type = "bandpass";
      bp.frequency.value = 2200 + Math.random() * 1800; bp.Q.value = 2.5;
      const gn = a.ctx.createGain(); const n = a.ctx.currentTime;
      gn.gain.setValueAtTime(0.5, n); gn.gain.exponentialRampToValueAtTime(0.001, n + 0.035);
      src.connect(bp).connect(gn).connect(a.ctx.destination);
      src.start();
    };
    const toothTick = () => {
      const idx = Math.floor(sliderY() / SPACING);
      if (idx !== s.lastTooth) {
        click();
        if (idx % 2 === 0 && navigator.vibrate) navigator.vibrate(4);
        s.lastTooth = idx;
      }
    };

    const ensureAudio = () => {
      if (audio.current) { audio.current.ctx.resume(); return; }
      try {
        const AC = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
        const actx = new AC();
        const buf = actx.createBuffer(1, actx.sampleRate * 0.04, actx.sampleRate);
        const d = buf.getChannelData(0);
        for (let i = 0; i < d.length; i++) d[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / d.length, 3);
        audio.current = { ctx: actx, buf };
      } catch { /* no audio */ }
    };

    const down = (e: PointerEvent) => {
      if (s.mode === "open" || s.mode === "done") return;
      const sY = sliderY();
      const dx = e.clientX - W / 2, dy = e.clientY - (sY + 50);
      if (Math.hypot(dx, dy) > 75) return;
      ensureAudio();
      if (!document.fullscreenElement && document.documentElement.requestFullscreen) {
        document.documentElement.requestFullscreen().catch(() => {});
      }
      s.mode = "drag"; s.v = 0; s.off = e.clientY - sY;
      cv.setPointerCapture(e.pointerId);
    };
    const move = (e: PointerEvent) => {
      if (s.mode !== "drag") return;
      const target = Math.min(1, Math.max(0, (e.clientY - s.off - TOP) / range()));
      s.p += (target - s.p) * 0.6;
      toothTick();
    };
    const up = () => {
      if (s.mode !== "drag") return;
      s.mode = s.p >= 0.8 ? "open" : "spring";
      if (s.mode === "open" && navigator.vibrate) navigator.vibrate([10, 30, 20]);
    };
    cv.addEventListener("pointerdown", down);
    cv.addEventListener("pointermove", move);
    cv.addEventListener("pointerup", up);
    cv.addEventListener("pointercancel", up);

    let raf = 0, last = performance.now(), lastP = -1;
    const frame = (t: number) => {
      const dt = Math.min(0.033, (t - last) / 1000); last = t;
      if (s.mode === "spring") {
        const a = -260 * s.p - 14 * s.v;
        s.v += a * dt; s.p += s.v * dt;
        toothTick();
        if (Math.abs(s.p) < 0.0015 && Math.abs(s.v) < 0.02) { s.p = 0; s.v = 0; s.mode = "idle"; }
      } else if (s.mode === "open") {
        if (s.p < 0.999) { s.p += (1 - s.p) * Math.min(1, dt * 14); toothTick(); }
        else { s.p = 1; s.extra = Math.min(1, s.extra + dt * 2.2); if (s.extra >= 1) { s.mode = "done"; setUnlocked(true); } }
      }
      if (Math.abs(s.p - lastP) > 0.002) { lastP = s.p; setProgress(s.p); }
      draw();
      raf = requestAnimationFrame(frame);
    };

    const draw = () => {
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, W, H);
      if (s.mode === "done") return;
      const cx = W / 2;
      const sY = sliderY();
      const { tape, tapeDark } = tapeRef.current;
      ctx.globalAlpha = 1 - s.extra * 0.9;

      const step = 8;
      const edge = (side: -1 | 1) => {
        const pts: [number, number][] = [];
        for (let y = 0; y <= sY; y += step) pts.push([cx + side * gap(y, sY), y]);
        pts.push([cx, sY]);
        pts.push([cx, H]);
        return pts;
      };
      for (const side of [-1, 1] as const) {
        const pts = edge(side);
        // fabric
        ctx.save();
        ctx.beginPath();
        ctx.moveTo(side < 0 ? -10 : W + 10, -10);
        for (const [x, y] of pts) ctx.lineTo(x + side * -0.5, y);
        ctx.lineTo(side < 0 ? -10 : W + 10, H + 10);
        ctx.closePath();
        ctx.shadowColor = "rgba(0,0,0,0.75)"; ctx.shadowBlur = 24; ctx.shadowOffsetX = side * -6;
        ctx.fillStyle = fabric; ctx.fill();
        ctx.shadowColor = "transparent";
        // fold shading
        const sh = ctx.createLinearGradient(cx, 0, cx + side * -90, 0);
        sh.addColorStop(0, "rgba(255,255,255,0.08)"); sh.addColorStop(0.3, "rgba(0,0,0,0)"); sh.addColorStop(1, "rgba(0,0,0,0.25)");
        ctx.fillStyle = sh; ctx.fill();
        ctx.restore();
        // tape
        ctx.save();
        ctx.lineJoin = "round";
        ctx.beginPath();
        pts.forEach(([x, y], i) => (i ? ctx.lineTo(x + side * -14, y) : ctx.moveTo(x + side * -14, y)));
        ctx.strokeStyle = tapeDark; ctx.lineWidth = 30; ctx.stroke();
        ctx.strokeStyle = tape; ctx.lineWidth = 24; ctx.stroke();
        ctx.setLineDash([4, 4]); ctx.strokeStyle = "rgba(255,255,255,0.35)"; ctx.lineWidth = 1;
        ctx.beginPath();
        pts.forEach(([x, y], i) => (i ? ctx.lineTo(x + side * -24, y) : ctx.moveTo(x + side * -24, y)));
        ctx.stroke();
        ctx.restore();
      }
      // teeth
      const n = Math.ceil(H / SPACING) + 1;
      for (let i = 0; i < n; i++) {
        const y = i * SPACING;
        const side = i % 2 === 0 ? -1 : 1;
        const g = gap(y, sY);
        const ang = y < sY ? Math.atan2(gap(y - 4, sY) - gap(y + 4, sY), 8) * -side : 0;
        const x = cx + side * g;
        ctx.save();
        ctx.translate(x, y);
        ctx.rotate(ang);
        ctx.scale(-side, 1);
        // tooth points toward center (left teeth face right)
        ctx.drawImage(tooth, -18, -5, 24, 10);
        ctx.restore();
      }
      drawSlider(cx, sY);
      ctx.globalAlpha = 1;
    };

    const gold = (x0: number, x1: number) => {
      const g = ctx.createLinearGradient(x0, 0, x1, 0);
      g.addColorStop(0, "#6b4a0c"); g.addColorStop(0.2, "#e8c25a"); g.addColorStop(0.45, "#fff3c2");
      g.addColorStop(0.6, "#d9a930"); g.addColorStop(0.85, "#8a5f10"); g.addColorStop(1, "#4a3005");
      return g;
    };
    const drawSlider = (cx: number, y: number) => {
      ctx.save();
      ctx.shadowColor = "rgba(0,0,0,0.6)"; ctx.shadowBlur = 14; ctx.shadowOffsetY = 6;
      // body
      ctx.fillStyle = gold(cx - 26, cx + 26);
      ctx.beginPath();
      ctx.moveTo(cx - 26, y - 26); ctx.lineTo(cx + 26, y - 26);
      ctx.lineTo(cx + 18, y + 22); ctx.quadraticCurveTo(cx, y + 30, cx - 18, y + 22);
      ctx.closePath(); ctx.fill();
      ctx.shadowColor = "transparent";
      ctx.strokeStyle = "rgba(60,35,0,0.8)"; ctx.lineWidth = 1.2; ctx.stroke();
      ctx.fillStyle = "rgba(255,255,255,0.35)";
      ctx.fillRect(cx - 20, y - 23, 40, 3);
      // tab
      ctx.fillStyle = gold(cx - 9, cx + 9);
      ctx.beginPath(); ctx.roundRect(cx - 9, y + 4, 18, 44, 8); ctx.fill(); ctx.stroke();
      ctx.fillStyle = "rgba(40,20,0,0.6)";
      ctx.beginPath(); ctx.roundRect(cx - 3, y + 14, 6, 26, 3); ctx.fill();
      // ring
      ctx.shadowColor = "rgba(0,0,0,0.6)"; ctx.shadowBlur = 12; ctx.shadowOffsetY = 5;
      ctx.beginPath(); ctx.arc(cx, y + 72, 22, 0, Math.PI * 2);
      ctx.strokeStyle = gold(cx - 28, cx + 28); ctx.lineWidth = 10; ctx.stroke();
      ctx.shadowColor = "transparent";
      ctx.beginPath(); ctx.arc(cx, y + 72, 22, Math.PI * 1.1, Math.PI * 1.6);
      ctx.strokeStyle = "rgba(255,250,220,0.85)"; ctx.lineWidth = 2.5; ctx.stroke();
      ctx.restore();
    };

    raf = requestAnimationFrame(frame);
    return () => {
      cancelAnimationFrame(raf);
      window.removeEventListener("resize", resize);
      cv.removeEventListener("pointerdown", down);
      cv.removeEventListener("pointermove", move);
      cv.removeEventListener("pointerup", up);
      cv.removeEventListener("pointercancel", up);
    };
  }, []);

  const relock = () => {
    const s = state.current;
    Object.assign(s, { p: 0, v: 0, extra: 0, mode: "idle" });
    setProgress(0);
    setUnlocked(false);
  };

  const onFile = (f?: File) => {
    if (!f) return;
    if (custom) URL.revokeObjectURL(custom);
    setCustom(URL.createObjectURL(f));
    setWallIdx(WALLS.length);
    setShowPicker(false);
  };

  const info = Math.min(1, Math.max(0, (progress - 0.08) * 3));
  const time = now ? now.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" }).replace(/\s?[AP]M/i, "") : "";
  const date = now ? now.toLocaleDateString([], { weekday: "long", month: "long", day: "numeric" }) : "";

  const apps = [Phone, MessageCircle, Camera, Music, Map, Mail, Calendar, ImageIcon, Globe, Cloud, Clock, Settings];

  return (
    <div className="fixed inset-0 overflow-hidden bg-background select-none touch-none">
      <img src={wall.src} alt="" className="absolute inset-0 h-full w-full object-cover" />

      {/* lock info */}
      {!unlocked && (
        <div className="pointer-events-none absolute inset-x-0 top-0 flex flex-col items-center px-6 pt-[max(env(safe-area-inset-top),2.5rem)] text-foreground transition-opacity" style={{ opacity: info }}>
          <div className="flex w-full max-w-sm items-center gap-3 rounded-full bg-glass px-4 py-3 backdrop-blur-md">
            <Search className="h-5 w-5 text-muted-foreground" />
            <span className="flex-1 text-sm text-muted-foreground">Search</span>
            <Mic className="h-5 w-5 text-muted-foreground" />
          </div>
          <div className="mt-8 font-display text-7xl font-bold tracking-tight drop-shadow-lg">{time}</div>
          <div className="mt-1 text-base font-medium drop-shadow">{date}</div>
        </div>
      )}

      {/* home screen */}
      {unlocked && (
        <div className="absolute inset-0 flex flex-col animate-in fade-in zoom-in-95 duration-500 bg-scrim px-6 pt-[max(env(safe-area-inset-top),2rem)] pb-8 text-foreground">
          <div className="flex items-center justify-between text-sm font-semibold">
            <span>{time}</span>
            <button onClick={relock} className="flex items-center gap-1 rounded-full bg-glass px-3 py-1.5 backdrop-blur-md">
              <Lock className="h-4 w-4" /> Lock
            </button>
          </div>
          <div className="mt-6 flex items-center gap-3 rounded-full bg-glass px-4 py-3 backdrop-blur-md">
            <Search className="h-5 w-5 text-muted-foreground" />
            <span className="flex-1 text-sm text-muted-foreground">Search</span>
            <Mic className="h-5 w-5 text-muted-foreground" />
          </div>
          <div className="mt-10 grid grid-cols-4 gap-y-7 gap-x-4">
            {apps.map((Icon, i) => (
              <div key={i} className="flex flex-col items-center gap-1.5 animate-in fade-in slide-in-from-bottom-4" style={{ animationDelay: `${i * 30}ms`, animationFillMode: "both" }}>
                <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-glass backdrop-blur-md shadow-lg">
                  <Icon className="h-7 w-7" />
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      <canvas ref={canvasRef} className={`absolute inset-0 ${unlocked ? "pointer-events-none" : ""}`} />

      {!unlocked && (
        <button aria-label="Change wallpaper" onClick={() => setShowPicker(true)} className="absolute right-4 bottom-[max(env(safe-area-inset-bottom),1.25rem)] flex h-11 w-11 items-center justify-center rounded-full bg-glass text-foreground backdrop-blur-md">
          <Palette className="h-5 w-5" />
        </button>
      )}

      {showPicker && (
        <div className="absolute inset-0 z-10 flex items-end bg-scrim" onClick={() => setShowPicker(false)}>
          <div className="w-full rounded-t-3xl bg-card p-5 pb-8 text-card-foreground animate-in slide-in-from-bottom" onClick={(e) => e.stopPropagation()}>
            <h2 className="font-display text-lg font-bold">Wallpaper</h2>
            <div className="mt-4 grid grid-cols-3 gap-3">
              {WALLS.map((w, i) => (
                <button key={w.id} onClick={() => { setWallIdx(i); setShowPicker(false); }} className={`overflow-hidden rounded-xl border-2 ${wallIdx === i ? "border-primary" : "border-transparent"}`}>
                  <img src={w.src} alt={w.name} className="aspect-[9/16] w-full object-cover" />
                  <div className="py-1 text-xs">{w.name}</div>
                </button>
              ))}
              <label className={`flex cursor-pointer flex-col overflow-hidden rounded-xl border-2 ${wallIdx === WALLS.length ? "border-primary" : "border-dashed border-border"}`}>
                {custom ? <img src={custom} alt="Custom" className="aspect-[9/16] w-full object-cover" /> : (
                  <div className="flex aspect-[9/16] w-full flex-col items-center justify-center gap-2 text-muted-foreground"><Upload className="h-6 w-6" /><span className="text-xs">Upload</span></div>
                )}
                <div className="py-1 text-center text-xs">Custom</div>
                <input type="file" accept="image/*" className="hidden" onChange={(e) => onFile(e.target.files?.[0])} />
              </label>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
