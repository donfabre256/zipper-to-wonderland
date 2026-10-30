import frostFabric from "@/assets/skin-frost-fabric.jpg";
import lavaFabric from "@/assets/skin-lava-clean.jpg";
import diamondFabric from "@/assets/skin-diamond-fabric.jpg";
import frostPull from "@/assets/frost-pull.png.asset.json";
import frostTooth from "@/assets/frost-tooth.png.asset.json";
import frostPreview from "@/assets/frost-preview.png.asset.json";
import lavaPull from "@/assets/lava-pull.png.asset.json";
import lavaTooth from "@/assets/lava-tooth.png.asset.json";
import lavaPreview from "@/assets/lava-preview.png.asset.json";
import diamondPull from "@/assets/diamond-pull.png.asset.json";
import diamondTooth from "@/assets/diamond-tooth.png.asset.json";
import diamondPreview from "@/assets/diamond-preview.png.asset.json";
import pearlSilk from "@/assets/skin-pearl-silk.jpg.asset.json";
import velvetGold from "@/assets/skin-velvet-gold.jpg.asset.json";
import roseGold from "@/assets/skin-rose-gold.jpg.asset.json";
import leatherSilver from "@/assets/skin-leather-silver.jpg.asset.json";
import emerald from "@/assets/skin-emerald.jpg.asset.json";
import sapphire from "@/assets/skin-sapphire.jpg.asset.json";
import ruby from "@/assets/skin-ruby.jpg.asset.json";
import amethyst from "@/assets/skin-amethyst.jpg.asset.json";
import onyx from "@/assets/skin-onyx.jpg.asset.json";
import pearlWhite from "@/assets/skin-pearl-white.jpg.asset.json";
import candy from "@/assets/skin-candy.jpg.asset.json";
import fireDragon from "@/assets/skin-fire-dragon.jpg.asset.json";
import iceDragon from "@/assets/skin-ice-dragon.jpg.asset.json";
import lightning from "@/assets/skin-lightning.jpg.asset.json";
import bloodDrip from "@/assets/skin-blood-drip.jpg.asset.json";
import toxicSlime from "@/assets/skin-toxic-slime.jpg.asset.json";
import goldBar from "@/assets/skin-gold-bar.jpg.asset.json";
import silverBullet from "@/assets/skin-silver-bullet.jpg.asset.json";
import monogram from "@/assets/skin-monogram.jpg.asset.json";
import streetwear from "@/assets/skin-streetwear.jpg.asset.json";

export type PhotoHardware = { pull: string; tooth: string };

export type PhotoSkin = {
  id: string;
  name: string;
  cover: string;
  preview?: string;
  hardware?: PhotoHardware;
  tape: string;
  tapeDark: string;
  glow: string;
  emblem: string;
};

export const PHOTO_SKINS: PhotoSkin[] = [
  { id: "frost", name: "Arctic Frost", cover: frostFabric, preview: frostPreview.url, hardware: { pull: frostPull.url, tooth: frostTooth.url }, tape: "--zip-frost-tape", tapeDark: "--zip-frost-shadow", glow: "--zip-frost-glow", emblem: "" },
  { id: "lava", name: "Molten Lava", cover: lavaFabric, preview: lavaPreview.url, hardware: { pull: lavaPull.url, tooth: lavaTooth.url }, tape: "--zip-lava-tape", tapeDark: "--zip-lava-shadow", glow: "--zip-lava-glow", emblem: "" },
  { id: "diamond", name: "Diamond Luxe", cover: diamondFabric, preview: diamondPreview.url, hardware: { pull: diamondPull.url, tooth: diamondTooth.url }, tape: "--zip-diamond-tape", tapeDark: "--zip-diamond-shadow", glow: "--zip-diamond-glow", emblem: "" },
  { id: "pearl-silk", name: "Pearl Silk", cover: pearlSilk.url, tape: "#e8e4f0", tapeDark: "#b8b0c8", glow: "#ffffff", emblem: "🤍" },
  { id: "velvet-gold", name: "Velvet Gold", cover: velvetGold.url, tape: "#1a1a1a", tapeDark: "#000000", glow: "#f1c75b", emblem: "👑" },
  { id: "rose-gold", name: "Rose Gold Silk", cover: roseGold.url, tape: "#e8a8b8", tapeDark: "#a86078", glow: "#ffd0dc", emblem: "🌸" },
  { id: "leather-silver", name: "Leather Silver", cover: leatherSilver.url, tape: "#222226", tapeDark: "#000000", glow: "#c0c0c0", emblem: "🖤" },
  { id: "emerald", name: "Emerald Shine", cover: emerald.url, tape: "#0a3a28", tapeDark: "#041a10", glow: "#2ee88a", emblem: "💚" },
  { id: "sapphire", name: "Sapphire Blue", cover: sapphire.url, tape: "#0a2a5a", tapeDark: "#04122a", glow: "#3a8aff", emblem: "💙" },
  { id: "ruby", name: "Ruby Red", cover: ruby.url, tape: "#5a0a12", tapeDark: "#2a0408", glow: "#ff3a4a", emblem: "❤️" },
  { id: "amethyst", name: "Amethyst Purple", cover: amethyst.url, tape: "#3a1a5a", tapeDark: "#1a0a2a", glow: "#a86aff", emblem: "💜" },
  { id: "onyx", name: "Onyx Diamond", cover: onyx.url, tape: "#151518", tapeDark: "#000000", glow: "#e8e8ff", emblem: "💎" },
  { id: "pearl-white", name: "White Pearl", cover: pearlWhite.url, tape: "#f0ece4", tapeDark: "#c8c0b0", glow: "#ffffff", emblem: "🦪" },
  { id: "candy", name: "Candy Gloss", cover: candy.url, tape: "#ff6ad5", tapeDark: "#a03080", glow: "#ffe66a", emblem: "🍭" },
  { id: "fire-dragon", name: "Fire Dragon", cover: fireDragon.url, tape: "#6a1008", tapeDark: "#2a0502", glow: "#ff5a1a", emblem: "🐉" },
  { id: "ice-dragon", name: "Ice Dragon", cover: iceDragon.url, tape: "#4a7a9a", tapeDark: "#1a3a4a", glow: "#9adfff", emblem: "🧊" },
  { id: "lightning", name: "Lightning Energy", cover: lightning.url, tape: "#0a1a3a", tapeDark: "#040a1a", glow: "#4adfff", emblem: "⚡" },
  { id: "blood-drip", name: "Blood Drip", cover: bloodDrip.url, tape: "#3a0508", tapeDark: "#180204", glow: "#ff1a2a", emblem: "🩸" },
  { id: "toxic-slime", name: "Toxic Slime", cover: toxicSlime.url, tape: "#1a4a08", tapeDark: "#0a2204", glow: "#6aff1a", emblem: "☢️" },
  { id: "gold-bar", name: "Solid Gold", cover: goldBar.url, tape: "#8a6a1a", tapeDark: "#3a2a08", glow: "#ffd75a", emblem: "🥇" },
  { id: "silver-bullet", name: "Silver Bullet", cover: silverBullet.url, tape: "#4a4a52", tapeDark: "#1a1a20", glow: "#d0d0e0", emblem: "🔩" },
  { id: "monogram", name: "Designer Monogram", cover: monogram.url, tape: "#6a5a3a", tapeDark: "#2a2210", glow: "#d4b88a", emblem: "👜" },
  { id: "streetwear", name: "Streetwear Red", cover: streetwear.url, tape: "#a01020", tapeDark: "#500810", glow: "#ffffff", emblem: "🔥" },
];
