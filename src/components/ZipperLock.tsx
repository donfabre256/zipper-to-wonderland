import { Fragment, useEffect, useRef, useState } from "react";
import { Search, Mic, Palette, Upload, Lock, Phone, MessageCircle, Camera, Music, Map, Settings, Mail, Calendar, Image as ImageIcon, Globe, Cloud, Clock, SlidersHorizontal } from "lucide-react";
import jjk from "@/assets/wall-jjk.jpg";
import fire from "@/assets/wall-fire.jpg";
import coverClash from "@/assets/cover-clash.webp";
import coverInferno from "@/assets/cover-inferno.webp";
import coverCursed from "@/assets/cover-cursed.webp";
import clashSmall from "@/assets/cover-clash-sm.webp";
import infernoSmall from "@/assets/cover-inferno-sm.webp";
import cursedSmall from "@/assets/cover-cursed-sm.webp";
import clashPreview from "@/assets/cover-clash-preview.webp";
import infernoPreview from "@/assets/cover-inferno-preview.webp";
import cursedPreview from "@/assets/cover-cursed-preview.webp";
import { loadSkinCover, skinCoverSource } from "@/lib/skin-images";
import { Button } from "@/components/ui/button";
import { PHOTO_SKINS, type PhotoHardware } from "@/lib/photo-skins";
import { progressAtPointer, releaseMode, ZIPPER_TOP } from "@/lib/zipper-motion";
import { useSkinAccess } from "@/hooks/use-skin-access";
import { canUseSkin, countdown, FREE_SKIN_COUNT } from "@/lib/skin-access";
import { DEFAULT_SETTINGS, SETTINGS_KEY, formatClock, idleBounce, parseSettings, type LockSettings } from "@/lib/lock-settings";
import { StatusBar } from "@/components/StatusBar";
import { Switch } from "@/components/ui/switch";
import { SkinAd } from "@/components/SkinAds";
import { RewardedSkinAd } from "@/components/RewardedSkinAd";

type Wall = { id: string; name: string; src: string; cover: string; coverSm?: string; preview?: string; hardware?: PhotoHardware; tape: string; tapeDark: string; emblem: string; glow: string };
const WALLS: [Wall, ...Wall[]] = [
  { id: "cursed", name: "Cursed Clash", cover: coverCursed, coverSm: cursedSmall, preview: cursedPreview, src: jjk, tape: "#2a3fd1", tapeDark: "#0d1660", emblem: "⚡", glow: "#4f7bff" },
  { id: "inferno", name: "Inferno Moon", cover: coverInferno, coverSm: infernoSmall, preview: infernoPreview, src: fire, tape: "#1f6be0", tapeDark: "#0a2a70", emblem: "🔥", glow: "#ff7a1a" },
  { id: "clash", name: "Blade Rivals", cover: coverClash, coverSm: clashSmall, preview: clashPreview, src: jjk, tape: "#1a1a1a", tapeDark: "#000000", emblem: "⚡", glow: "#ff3b3b" },
  ...PHOTO_SKINS.map((skin) => ({ ...skin, src: skin.cover })),
];

const SPACING = 12;
const TOP = ZIPPER_TOP;

function makeTooth(dpr: number) {
  const w = 22, h = 11;
  const c = document.createElement("canvas");
  c.width = w * dpr; c.height = h * dpr;
  const g = c.getContext("2d");
  if (!g) return c;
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
  // bevel: lit top edge, shaded underside, crisp specular glint
  g.beginPath(); g.moveTo(1, 2.4); g.lineTo(12, 1.9); g.bezierCurveTo(18, 1.2, 20, 3, 20.5, 4.5);
  g.strokeStyle = "rgba(255,255,235,0.9)"; g.lineWidth = 0.9; g.stroke();
  g.beginPath(); g.moveTo(1, h - 2.4); g.lineTo(12, h - 1.9); g.bezierCurveTo(18, h - 1.2, 20, h - 3, 20.5, h - 4.5);
  g.strokeStyle = "rgba(30,15,0,0.85)"; g.lineWidth = 1.1; g.stroke();
  g.fillStyle = "rgba(255,255,255,0.95)"; g.beginPath(); g.ellipse(16, 3.6, 2.2, 0.8, -0.2, 0, Math.PI * 2); g.fill();
  return c;
}

// Dark silhouette of a sprite, used as the tooth's extruded side so teeth read as thick metal.
function silhouette(src: CanvasImageSource, w: number, h: number) {
  const c = document.createElement("canvas");
  c.width = w; c.height = h;
  const g = c.getContext("2d");
  if (!g) return c;
  g.drawImage(src, 0, 0, w, h);
  g.globalCompositeOperation = "source-in";
  g.fillStyle = "rgb(18,12,4)"; g.fillRect(0, 0, w, h);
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
  const [coverSource, setCoverSource] = useState(WALLS[0].cover);
  const access = useSkinAccess();
  const [settings, setSettings] = useState<LockSettings>(DEFAULT_SETTINGS);
  const [showSettings, setShowSettings] = useState(false);
  const settingsRef = useRef(settings);
  settingsRef.current = settings;
  useEffect(() => { try { setSettings(parseSettings(localStorage.getItem(SETTINGS_KEY))); } catch { /* defaults */ } }, []);
  const updateSetting = (k: keyof LockSettings, v: boolean) => setSettings(prev => {
    const next = { ...prev, [k]: v };
    try { localStorage.setItem(SETTINGS_KEY, JSON.stringify(next)); } catch { /* session only */ }
    return next;
  });
  const [rewardIndex, setRewardIndex] = useState<number | null>(null);
  const state = useRef({ p: 0, v: 0, extra: 0, mode: "idle" as "idle" | "drag" | "spring" | "open" | "done", bob: 0, off: 0, lastTooth: 0, lastClick: 0, sw: 0, swv: 0, prevP: 0, prevDp: 0 });
  const audio = useRef<{ ctx: AudioContext; buf: AudioBuffer } | null>(null);
  const tapeRef = useRef<Wall>(WALLS[0]);
  const coverImg = useRef<HTMLImageElement | HTMLCanvasElement | null>(null);
  const hardwareImgs = useRef<{ id: string; pull: HTMLImageElement; tooth: HTMLImageElement; side: HTMLCanvasElement; tw: number; th: number } | null>(null);
  const needsDraw = useRef(true);

  const wall: Wall = wallIdx < WALLS.length ? WALLS[wallIdx] ?? WALLS[0] : { id: "custom", name: "Custom", src: jjk, cover: custom ?? coverCursed, tape: "#2a2a2a", tapeDark: "#000", emblem: "★", glow: "#f1c75b" };
  tapeRef.current = wall;

  useEffect(() => {
    if (!access.ready || canUseSkin(wallIdx, wall.id, access.grants, access.clock)) return;
    Object.assign(state.current, { p: 0, v: 0, extra: 0, mode: "idle" });
    needsDraw.current = true;
    setProgress(0); setUnlocked(false); setWallIdx(0);
  }, [access.ready, access.clock, access.grants, wallIdx, wall.id]);

  useEffect(() => {
    let active = true;
    needsDraw.current = true;
    coverImg.current = null;
    hardwareImgs.current = null;
    const source = skinCoverSource(wall, window.innerWidth, window.devicePixelRatio || 1);
    setCoverSource(source);
    void loadSkinCover(source).then((image) => {
      if (!active) return;
      coverImg.current = image;
      needsDraw.current = true;
    }).catch(() => { /* Keep the unfiltered wallpaper visible if loading fails. */ });
    if (wall.hardware) {
      const pull = new Image(), tooth = new Image();
      const ready = () => {
        if (active && pull.complete && pull.naturalWidth && tooth.complete && tooth.naturalWidth) {
          // keep each photo tooth's real proportions so teeth interlock instead of stretching
          const tw = 30, th = Math.min(30, Math.max(14, tw * tooth.naturalHeight / tooth.naturalWidth));
          hardwareImgs.current = { id: wall.id, pull, tooth, side: silhouette(tooth, 68, Math.round(68 * th / tw)), tw, th };
          needsDraw.current = true;
        }
      };
      pull.decoding = "async"; tooth.decoding = "async";
      pull.onload = ready; tooth.onload = ready;
      pull.src = wall.hardware.pull; tooth.src = wall.hardware.tooth;
    }
    return () => { active = false; };
  }, [wall.cover, wall.id, wall.hardware]);

  useEffect(() => {
    setNow(new Date());
    const t = setInterval(() => setNow(new Date()), 1000);
    return () => clearInterval(t);
  }, []);

  useEffect(() => {
    const cv = canvasRef.current;
    if (!cv) return;
    const ctx = cv.getContext("2d");
    if (!ctx) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    let W = 0, H = 0;
    const resize = () => {
      const bounds = cv.parentElement?.getBoundingClientRect();
      W = bounds?.width ?? window.innerWidth; H = bounds?.height ?? window.innerHeight;
      cv.width = W * dpr; cv.height = H * dpr;
      cv.style.width = W + "px"; cv.style.height = H + "px";
      needsDraw.current = true;
    };
    resize();
    window.addEventListener("resize", resize);
    const tooth = makeTooth(dpr);
    const toothSide = silhouette(tooth, tooth.width, tooth.height);
    const tokens = getComputedStyle(document.documentElement);
    const color = (value: string) => value.startsWith("--") ? tokens.getPropertyValue(value).trim() : value;
    const s = state.current;
    const range = () => Math.max(1, H - TOP - 150);
    const sliderY = () => TOP + s.p * range();

    const gap = (y: number, sY: number) => {
      if (y >= sY) return 0;
      const t = (sY - y) / Math.max(sY, 1);
      const open = Math.min(1, Math.max(0, s.p) * 1.25);
      return (W * 0.5 * open) * Math.pow(t, 0.85) + s.extra * W * 0.7 * t + s.extra * W * 0.2;
    };

    const click = () => {
      const a = audio.current; if (!a || !settingsRef.current.sound) return;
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
      const idx = Math.floor(sliderY() / (tapeRef.current.hardware ? 11 : SPACING));
      if (idx !== s.lastTooth) {
        click();
        if (idx % 2 === 0 && settingsRef.current.haptics && navigator.vibrate) navigator.vibrate(4);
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

    let activePointer: number | null = null;
    const down = (e: PointerEvent) => {
      if (!e.isPrimary || activePointer !== null) return;
      if (s.mode === "open" || s.mode === "done") return;
      const sY = sliderY();
      const bounds = cv.getBoundingClientRect();
      const localY = e.clientY - bounds.top;
      const dx = e.clientX - bounds.left - W / 2, dy = localY - (sY + 50);
      if (Math.hypot(dx, dy) > 75) return;
      ensureAudio();
      e.preventDefault();
      activePointer = e.pointerId;
      s.mode = "drag"; s.v = 0; s.off = localY - sY;
      cv.setPointerCapture(e.pointerId);
    };
    const move = (e: PointerEvent) => {
      if (s.mode !== "drag" || e.pointerId !== activePointer) return;
      e.preventDefault();
      s.p = progressAtPointer(e.clientY - cv.getBoundingClientRect().top, s.off, H);
      needsDraw.current = true;
      toothTick();
    };
    const up = (e: PointerEvent) => {
      if (s.mode !== "drag" || e.pointerId !== activePointer) return;
      if (e.type === "pointerup") move(e);
      s.mode = releaseMode(s.p, e.type !== "pointerup");
      activePointer = null;
      if (cv.hasPointerCapture(e.pointerId)) cv.releasePointerCapture(e.pointerId);
      if (s.mode === "open" && settingsRef.current.haptics && navigator.vibrate) navigator.vibrate([10, 30, 20]);
    };
    cv.addEventListener("pointerdown", down);
    cv.addEventListener("pointermove", move);
    cv.addEventListener("pointerup", up);
    cv.addEventListener("pointercancel", up);
    cv.addEventListener("lostpointercapture", up);

    let raf = 0, last = performance.now(), lastP = -1;
    const frame = (t: number) => {
      const dt = Math.min(0.033, (t - last) / 1000); last = t;
      {
        // Pendulum swing for the pull: driven by the slider's acceleration, damped spring back to rest.
        const dp = (s.p - s.prevP) / Math.max(dt, 0.001); s.prevP = s.p;
        const acc = (dp - s.prevDp) / Math.max(dt, 0.001); s.prevDp = dp;
        s.swv += (-90 * s.sw - 3.2 * s.swv - acc * 0.004 - dp * 0.05) * dt;
        s.sw = Math.max(-0.6, Math.min(0.6, s.sw + s.swv * dt));
        if (Math.abs(s.sw) > 0.0008 || Math.abs(s.swv) > 0.002) needsDraw.current = true;
      }
      if (s.mode === "spring") {
        const a = -260 * s.p - 14 * s.v;
        s.v += a * dt; s.p += s.v * dt;
        toothTick();
        if (Math.abs(s.p) < 0.0015 && Math.abs(s.v) < 0.02) { s.p = 0; s.v = 0; s.mode = "idle"; }
      } else if (s.mode === "open") {
        if (s.p < 0.999) { s.p += (1 - s.p) * Math.min(1, dt * 14); toothTick(); }
        else { s.p = 1; s.extra = Math.min(1, s.extra + dt * 2.2); if (s.extra >= 1) { s.mode = "done"; setUnlocked(true); } }
      }
      const bob = s.mode === "idle" ? idleBounce(t) : 0;
      if (bob !== s.bob) { s.bob = bob; needsDraw.current = true; }
      if (Math.abs(s.p - lastP) > 0.002) { lastP = s.p; setProgress(s.p); }
      if (needsDraw.current || s.mode === "drag" || s.mode === "spring" || s.mode === "open") {
        draw(); needsDraw.current = false;
      }
      raf = requestAnimationFrame(frame);
    };

    const draw = () => {
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, W, H);
      if (s.mode === "done") return;
      const cx = W / 2;
      const sY = sliderY();
      const skin = tapeRef.current;
      const tape = color(skin.tape), tapeDark = color(skin.tapeDark), glow = color(skin.glow);
      const { emblem } = skin;
      const hardware = hardwareImgs.current?.id === skin.id ? hardwareImgs.current : null;
      ctx.globalAlpha = 1 - s.extra * 0.9;
      const img = coverImg.current;

      const step = 6;
      const edge = (side: -1 | 1) => {
        const pts: [number, number][] = [];
        for (let y = -10; y <= sY; y += step) pts.push([cx + side * gap(Math.max(0, y), sY), y]);
        pts.push([cx, sY]);
        pts.push([cx, H + 10]);
        return pts;
      };
      for (const side of [-1, 1] as const) {
        const pts = edge(side);
        const shift = side * Math.max(0, s.p) * 14 + side * s.extra * W * 0.5;
        ctx.save();
        ctx.beginPath();
        ctx.moveTo(side < 0 ? -10 : W + 10, -10);
        for (const [x, y] of pts) ctx.lineTo(x, y);
        ctx.lineTo(side < 0 ? -10 : W + 10, H + 10);
        ctx.closePath();
        ctx.save();
        ctx.shadowColor = "rgba(0,0,0,0.85)"; ctx.shadowBlur = 30; ctx.shadowOffsetX = side * -8;
        ctx.fillStyle = "#08080c"; ctx.fill();
        ctx.restore();
        ctx.clip();
        if (img) {
          const sc = Math.max(W / img.width, H / img.height);
          const iw = img.width * sc, ih = img.height * sc;
          ctx.drawImage(img, (W - iw) / 2 + shift, (H - ih) / 2, iw, ih);
        }
        // fold shading near the seam for depth
        const sh = ctx.createLinearGradient(cx, 0, cx + side * -110, 0);
        sh.addColorStop(0, "rgba(0,0,0,0.6)"); sh.addColorStop(0.3, "rgba(0,0,0,0.18)"); sh.addColorStop(1, "rgba(0,0,0,0)");
        ctx.fillStyle = sh; ctx.fillRect(0, 0, W, H);
        ctx.restore();
        // tape with woven texture
        ctx.save();
        ctx.lineJoin = "round"; ctx.lineCap = "butt";
        const tp = (off: number) => { ctx.beginPath(); pts.forEach(([x, y], i) => (i ? ctx.lineTo(x + side * off, y) : ctx.moveTo(x + side * off, y))); };
        // whole zipper band casts a wide shadow onto the fabric (layered, blur-free)
        for (const [o, a, w] of [[10, 0.18, 56], [6, 0.25, 44], [3, 0.35, 34]] as const) {
          ctx.save(); ctx.translate(side * o * 0.5, o);
          tp(16); ctx.strokeStyle = `rgba(0,0,0,${a})`; ctx.lineWidth = w; ctx.stroke(); ctx.restore();
        }
        tp(skin.hardware ? 16 : 12); ctx.strokeStyle = tapeDark; ctx.lineWidth = skin.hardware ? 28 : 26; ctx.stroke();
        tp(skin.hardware ? 16 : 12); ctx.strokeStyle = tape; ctx.lineWidth = skin.hardware ? 22 : 20;
        if (skin.hardware) ctx.globalAlpha *= 0.35;
        ctx.stroke();
        if (skin.hardware) ctx.globalAlpha /= 0.35;
        tp(4); ctx.strokeStyle = "rgba(0,0,0,0.35)"; ctx.lineWidth = 6; ctx.stroke();
        // seam depth: recessed groove beside the teeth and a raised lit edge on the fabric
        tp(1); ctx.strokeStyle = "rgba(0,0,0,0.55)"; ctx.lineWidth = 3; ctx.stroke();
        tp(30); ctx.strokeStyle = "rgba(0,0,0,0.45)"; ctx.lineWidth = 4; ctx.stroke();
        tp(32.5); ctx.strokeStyle = "rgba(255,255,255,0.18)"; ctx.lineWidth = 1.2; ctx.stroke();
        tp(19); ctx.setLineDash([3, 3]); ctx.strokeStyle = "rgba(255,255,255,0.4)"; ctx.lineWidth = 1; ctx.stroke();
        ctx.restore();
      }
      // brass teeth
      // photo teeth alternate sides, each side stepping one tooth height, so they mesh like a real chain
      const spacing = hardware ? hardware.th * 0.5 : SPACING;
      const n = Math.ceil(H / spacing) + 1;
      for (let i = 0; i < n; i++) {
        const y = i * spacing;
        const side = i % 2 === 0 ? -1 : 1;
        const g = gap(y, sY);
        const ang = y < sY ? Math.atan2(gap(y - 4, sY) - gap(y + 4, sY), 8) * -side : 0;
        const x = cx + side * (g + (g > 0 ? 2 : 0));
        ctx.save();
        ctx.translate(x, y);
        ctx.rotate(ang);
        ctx.scale(-side, 1);
        ctx.shadowColor = "rgba(0,0,0,0.45)"; ctx.shadowBlur = 0; ctx.shadowOffsetY = 2.5; ctx.shadowOffsetX = side * 1.5;
        ctx.shadowColor = "transparent";
        // extruded thickness + cast shadow (cheap: offset silhouettes, no blur)
        const sideImg = hardware ? hardware.side : !skin.hardware ? toothSide : null;
        if (sideImg) {
          const [sx, sy, sw, shh] = hardware ? [-hardware.tw + 6, -hardware.th / 2, hardware.tw, hardware.th] : [-16, -5.5, 22, 11];
          ctx.globalAlpha *= 0.5; ctx.drawImage(sideImg, sx - side * 5, sy + 9, sw, shh); ctx.globalAlpha /= 0.5;
          for (let k = 5; k >= 1; k--) ctx.drawImage(sideImg, sx - side * k * 0.6, sy + k * 0.9, sw, shh);
        }
        if (hardware) {
          if (skin.id === "lava") { ctx.shadowColor = glow; ctx.shadowBlur = 8; ctx.shadowOffsetX = ctx.shadowOffsetY = 0; }
          ctx.drawImage(hardware.tooth, -hardware.tw + 6, -hardware.th / 2, hardware.tw, hardware.th);
        } else if (!skin.hardware) {
          ctx.drawImage(tooth, -16, -5.5, 22, 11);
        }
        if (hardware || !skin.hardware) {
          // strong bevel: bright specular ridge on top, dark rim below
          const tw = hardware ? hardware.tw - 4 : 20, tx = hardware ? -hardware.tw + 8 : -15, th = hardware ? hardware.th * 0.36 : 4.5;
          ctx.globalCompositeOperation = "lighter";
          ctx.fillStyle = "rgba(255,250,225,0.55)";
          ctx.beginPath(); ctx.ellipse(tx + tw * 0.55, -th * 0.55, tw * 0.38, 1.3, 0, 0, Math.PI * 2); ctx.fill();
          ctx.globalCompositeOperation = "source-over";
          ctx.fillStyle = "rgba(0,0,0,0.45)";
          ctx.beginPath(); ctx.ellipse(tx + tw * 0.5, th * 0.75, tw * 0.42, 1.2, 0, 0, Math.PI * 2); ctx.fill();
        }
        ctx.restore();
      }
      const pY = sY + s.bob;
      {
        const cs = ctx.createRadialGradient(cx + 10, pY + 70, 5, cx + 10, pY + 70, 90);
        cs.addColorStop(0, "rgba(0,0,0,0.7)"); cs.addColorStop(1, "rgba(0,0,0,0)");
        ctx.fillStyle = cs; ctx.fillRect(cx - 90, pY - 30, 200, 200);
      }
      if (hardware) {
        ctx.save();
        // cast shadow so the slider floats above the fabric
        ctx.shadowColor = "rgba(0,0,0,0.95)"; ctx.shadowBlur = 28; ctx.shadowOffsetY = 26; ctx.shadowOffsetX = 12;
        const height = skin.hardware?.height ?? 150, width = height * hardware.pull.naturalWidth / hardware.pull.naturalHeight;
        ctx.translate(cx, pY - 10); ctx.rotate(s.sw); ctx.translate(-cx, -(pY - 10));
        ctx.drawImage(hardware.pull, cx - width / 2, pY - 27, width, height);
        if (skin.id === "lava") {
          ctx.shadowColor = glow; ctx.shadowBlur = 22; ctx.shadowOffsetX = ctx.shadowOffsetY = 0;
          ctx.globalAlpha *= 0.5; ctx.drawImage(hardware.pull, cx - width / 2, pY - 27, width, height);
        }
        ctx.restore();
      } else if (!skin.hardware) {
        drawSlider(cx, pY, emblem, glow);
      }
      ctx.globalAlpha = 1;
    };

    const gold = (x0: number, x1: number) => {
      const g = ctx.createLinearGradient(x0, 0, x1, 0);
      g.addColorStop(0, "#5a3c06"); g.addColorStop(0.18, "#d9a83a"); g.addColorStop(0.42, "#fff1b8");
      g.addColorStop(0.58, "#e6b445"); g.addColorStop(0.82, "#8a5e0f"); g.addColorStop(1, "#3e2804");
      return g;
    };
    const drawSlider = (cx: number, y: number, emblem: string, glow: string) => {
      ctx.save();
      ctx.shadowColor = "rgba(0,0,0,0.95)"; ctx.shadowBlur = 28; ctx.shadowOffsetY = 26; ctx.shadowOffsetX = 12;
      // body (wide shoulders, tapering)
      ctx.fillStyle = gold(cx - 30, cx + 30);
      ctx.beginPath();
      ctx.moveTo(cx - 30, y - 30);
      ctx.quadraticCurveTo(cx, y - 38, cx + 30, y - 30);
      ctx.lineTo(cx + 20, y + 20);
      ctx.quadraticCurveTo(cx, y + 32, cx - 20, y + 20);
      ctx.closePath(); ctx.fill();
      ctx.shadowColor = "transparent";
      ctx.strokeStyle = "rgba(50,30,0,0.85)"; ctx.lineWidth = 1.2; ctx.stroke();
      // vertical depth shading + specular streak reflecting the light
      ctx.save(); ctx.clip();
      ctx.strokeStyle = "rgba(255,255,240,0.95)"; ctx.lineWidth = 3; ctx.stroke();
      const vd = ctx.createLinearGradient(0, y - 36, 0, y + 30);
      vd.addColorStop(0, "rgba(255,255,240,0.35)"); vd.addColorStop(0.45, "rgba(0,0,0,0)"); vd.addColorStop(1, "rgba(0,0,0,0.45)");
      ctx.fillStyle = vd; ctx.fillRect(cx - 32, y - 40, 64, 74);
      ctx.fillStyle = "rgba(255,255,255,0.55)";
      ctx.beginPath(); ctx.moveTo(cx - 18, y - 30); ctx.lineTo(cx - 10, y - 30); ctx.lineTo(cx - 16, y + 18); ctx.lineTo(cx - 20, y + 16); ctx.closePath(); ctx.fill();
      ctx.restore();
      // bevel highlight
      ctx.beginPath(); ctx.moveTo(cx - 24, y - 29); ctx.quadraticCurveTo(cx, y - 35, cx + 24, y - 29);
      ctx.strokeStyle = "rgba(255,255,230,0.85)"; ctx.lineWidth = 2; ctx.stroke();
      // center ridge
      ctx.fillStyle = gold(cx - 8, cx + 8);
      ctx.beginPath(); ctx.roundRect(cx - 8, y - 22, 16, 40, 6); ctx.fill();
      ctx.strokeStyle = "rgba(50,30,0,0.6)"; ctx.lineWidth = 1; ctx.stroke();
      // hinge
      ctx.fillStyle = gold(cx - 10, cx + 10);
      ctx.beginPath(); ctx.roundRect(cx - 10, y + 16, 20, 14, 5); ctx.fill(); ctx.stroke();
      // pull badge
      const by = y + 62, r = 26;
      ctx.shadowColor = "rgba(0,0,0,0.75)"; ctx.shadowBlur = 16; ctx.shadowOffsetY = 10; ctx.shadowOffsetX = 3;
      ctx.beginPath(); ctx.arc(cx, by, r, 0, Math.PI * 2);
      ctx.fillStyle = gold(cx - r, cx + r); ctx.fill();
      ctx.shadowOffsetX = ctx.shadowOffsetY = 0; ctx.shadowColor = glow; ctx.shadowBlur = 18; ctx.fill();
      ctx.shadowColor = "transparent";
      // ring bevel: lit upper rim, dark lower rim
      const rim = ctx.createLinearGradient(0, by - r, 0, by + r);
      rim.addColorStop(0, "rgba(255,250,220,0.9)"); rim.addColorStop(0.5, "rgba(255,255,255,0)"); rim.addColorStop(1, "rgba(40,20,0,0.8)");
      ctx.beginPath(); ctx.arc(cx, by, r - 3, 0, Math.PI * 2); ctx.strokeStyle = rim; ctx.lineWidth = 3; ctx.stroke();
      ctx.strokeStyle = "rgba(50,30,0,0.8)"; ctx.lineWidth = 1.2; ctx.stroke();
      ctx.beginPath(); ctx.arc(cx, by, r - 6, 0, Math.PI * 2);
      const inner = ctx.createRadialGradient(cx - 5, by - 6, 2, cx, by, r);
      inner.addColorStop(0, "#3a2a10"); inner.addColorStop(1, "#120b02");
      ctx.fillStyle = inner; ctx.fill();
      ctx.font = "24px system-ui, 'Apple Color Emoji', 'Segoe UI Emoji'";
      ctx.textAlign = "center"; ctx.textBaseline = "middle";
      ctx.shadowColor = glow; ctx.shadowBlur = 12;
      ctx.fillText(emblem, cx, by + 1);
      ctx.shadowColor = "transparent";
      ctx.beginPath(); ctx.arc(cx, by, r - 2, Math.PI * 1.05, Math.PI * 1.65);
      ctx.strokeStyle = "rgba(255,250,220,0.9)"; ctx.lineWidth = 2; ctx.stroke();
      ctx.fillStyle = "rgba(255,255,255,0.9)"; ctx.beginPath(); ctx.ellipse(cx - 13, by - 17, 4, 1.6, -0.6, 0, Math.PI * 2); ctx.fill();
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
      cv.removeEventListener("lostpointercapture", up);
    };
  }, []);

  const relock = () => {
    const s = state.current;
    Object.assign(s, { p: 0, v: 0, extra: 0, mode: "idle" });
    needsDraw.current = true;
    setProgress(0);
    setUnlocked(false);
  };

  const onFile = (f?: File) => {
    if (!f) return;
    if (custom) URL.revokeObjectURL(custom);
    setCustom(URL.createObjectURL(f));
    if (canUseSkin(WALLS.length, "custom", access.grants, access.clock)) {
      relock(); setWallIdx(WALLS.length); setShowPicker(false);
    } else { setRewardIndex(WALLS.length); }
  };

  const info = Math.min(1, Math.max(0, (progress - 0.08) * 3));
  const time = now ? formatClock(now, settings.clock24) : "";
  const date = now ? now.toLocaleDateString([], { weekday: "long", month: "long", day: "numeric" }) : "";

  const apps = [Phone, MessageCircle, Camera, Music, Map, Mail, Calendar, ImageIcon, Globe, Cloud, Clock, Settings];

  return (
    <div data-skin={wall.id} data-progress={progress.toFixed(3)} className="fixed inset-0 overflow-hidden bg-background select-none touch-none">
      <img src={wall.src === wall.cover ? coverSource : wall.src} alt="" decoding="async" className="absolute inset-0 h-full w-full object-cover" />

      {/* lock info */}
      {!unlocked && (
        <div className="pointer-events-none absolute inset-x-0 top-0 flex flex-col items-center px-6 pt-[calc(env(safe-area-inset-top)+3.5rem)] text-foreground transition-opacity" style={{ opacity: info }}>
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
        <div className="absolute inset-0 flex flex-col animate-in fade-in zoom-in-95 duration-500 bg-scrim px-6 pt-[calc(env(safe-area-inset-top)+2.5rem)] pb-8 text-foreground">
          <div className="flex items-center justify-between text-sm font-semibold">
            <span>{time}</span>
            <Button variant="ghost" onClick={relock} className="flex items-center gap-1 rounded-full bg-glass px-3 py-1.5 backdrop-blur-md">
              <Lock className="h-4 w-4" /> Lock
            </Button>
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

      <canvas aria-label={`${wall.name} draggable zipper`} ref={canvasRef} className={`absolute inset-0 touch-none ${unlocked ? "pointer-events-none" : "cursor-grab active:cursor-grabbing"}`} />

      <StatusBar time={time} />

      {!unlocked && progress < 0.02 && (
        <div aria-hidden className="pointer-events-none absolute inset-x-0 flex justify-center animate-pulse" style={{ top: 158 }}>
          <span className="rounded-full bg-glass px-3 py-1 text-xs font-medium text-foreground/90 backdrop-blur-md">Drag down to unzip</span>
        </div>
      )}

      {!unlocked && (
        <Button variant="ghost" size="icon" aria-label="Settings" onClick={() => setShowSettings(true)} className="absolute left-4 bottom-[max(env(safe-area-inset-bottom),1.25rem)] flex h-11 w-11 items-center justify-center rounded-full bg-glass text-foreground backdrop-blur-md">
          <SlidersHorizontal className="h-5 w-5" />
        </Button>
      )}

      {showSettings && (
        <div className="absolute inset-0 z-30 flex items-end bg-scrim" onClick={() => setShowSettings(false)}>
          <div role="dialog" aria-label="Settings" className="w-full rounded-t-3xl bg-card p-5 pb-8 text-card-foreground animate-in slide-in-from-bottom" onClick={(e) => e.stopPropagation()}>
            <h2 className="font-display text-lg font-bold">Settings</h2>
            {([["sound", "Zip sound"], ["haptics", "Vibration"], ["clock24", "24-hour clock"]] as const).map(([k, label]) => (
              <label key={k} className="mt-4 flex items-center justify-between text-sm font-medium">
                {label}
                <Switch aria-label={label} checked={settings[k]} onCheckedChange={(v) => updateSetting(k, v)} />
              </label>
            ))}
            <Button className="mt-6 w-full" onClick={() => setShowSettings(false)}>Done</Button>
          </div>
        </div>
      )}

      {!unlocked && (
        <Button variant="ghost" size="icon" aria-label="Change wallpaper" onClick={() => setShowPicker(true)} className="absolute right-4 bottom-[max(env(safe-area-inset-bottom),1.25rem)] flex h-11 w-11 items-center justify-center rounded-full bg-glass text-foreground backdrop-blur-md">
          <Palette className="h-5 w-5" />
        </Button>
      )}

      {showPicker && (
        <div className="absolute inset-0 z-10 flex items-end bg-scrim" onClick={() => setShowPicker(false)}>
          <div role="dialog" aria-label="Skins pack" className="max-h-[85dvh] w-full overflow-y-auto overscroll-contain rounded-t-3xl bg-card p-5 pb-8 text-card-foreground animate-in slide-in-from-bottom touch-pan-y" onClick={(e) => e.stopPropagation()}>
            <h2 className="font-display text-lg font-bold">Skins pack</h2>
            <SkinAd banner />
            <div className="mt-4 grid grid-cols-3 gap-3">
              {WALLS.map((w, i) => (
                <Fragment key={w.id}>
                {i > 0 && i % 4 === 0 && <SkinAd slot={i / 4 - 1} />}
                <Button variant="ghost" aria-label={w.name} aria-pressed={wallIdx === i} onClick={() => {
                  if (!canUseSkin(i, w.id, access.grants, access.clock)) { setRewardIndex(i); return; }
                  relock(); setWallIdx(i); setShowPicker(false);
                }} className={`h-auto min-w-0 flex-col gap-0 overflow-hidden rounded-lg border-2 p-0 ${wallIdx === i ? "border-primary" : "border-transparent"}`}>
                  <img src={w.preview ?? w.cover} alt="" loading="lazy" decoding="async" width={120} height={160} className="aspect-[3/4] max-h-48 w-full object-cover" />
                  <div className="w-full whitespace-normal px-1 py-2 text-center text-xs">{w.name}
                    <span className="mt-1 flex min-h-4 items-center justify-center gap-1 text-[10px] text-primary">
                      {i < FREE_SKIN_COUNT ? "Free" : canUseSkin(i, w.id, access.grants, access.clock)
                        ? <><Clock className="h-3 w-3" /><span className="tabular-nums">{countdown(access.grants[w.id] ?? 0, access.clock)}</span></>
                        : <><Lock className="h-3 w-3" />Watch ad · 24h</>}
                    </span>
                  </div>
                </Button>
                </Fragment>
              ))}
              <label className={`flex cursor-pointer flex-col overflow-hidden rounded-xl border-2 ${wallIdx === WALLS.length ? "border-primary" : "border-dashed border-border"}`}>
                {custom ? <img src={custom} alt="Custom" className="aspect-[3/4] max-h-48 w-full object-cover" /> : (
                  <div className="flex aspect-[3/4] max-h-48 w-full flex-col items-center justify-center gap-2 text-muted-foreground"><Upload className="h-6 w-6" /><span className="text-xs">Upload</span></div>
                )}
                <div className="py-1 text-center text-xs">Custom<span className="block text-[10px] text-primary">{canUseSkin(WALLS.length, "custom", access.grants, access.clock) ? countdown(access.grants["custom"] ?? 0, access.clock) : "Watch ad · 24h"}</span></div>
                <input type="file" accept="image/*" className="hidden" onChange={(e) => onFile(e.target.files?.[0])} />
              </label>
            </div>
          </div>
        </div>
      )}
      {rewardIndex !== null && <RewardedSkinAd key={rewardIndex} skinId={WALLS[rewardIndex]?.id ?? "custom"} name={WALLS[rewardIndex]?.name ?? "Custom"}
        onClose={() => setRewardIndex(null)} onClaim={() => {
          if (!access.unlock(WALLS[rewardIndex]?.id ?? "custom")) return false;
          relock(); setWallIdx(rewardIndex); setShowPicker(false); setRewardIndex(null); return true;
        }} />}
    </div>
  );
}
