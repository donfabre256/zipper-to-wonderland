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

export type PhotoHardware = { pull: string; tooth: string };

export const PHOTO_SKINS = [
  { id: "frost", name: "Arctic Frost", cover: frostFabric, preview: frostPreview.url, hardware: { pull: frostPull.url, tooth: frostTooth.url }, tape: "--zip-frost-tape", tapeDark: "--zip-frost-shadow", glow: "--zip-frost-glow", emblem: "" },
  { id: "lava", name: "Molten Lava", cover: lavaFabric, preview: lavaPreview.url, hardware: { pull: lavaPull.url, tooth: lavaTooth.url }, tape: "--zip-lava-tape", tapeDark: "--zip-lava-shadow", glow: "--zip-lava-glow", emblem: "" },
  { id: "diamond", name: "Diamond Luxe", cover: diamondFabric, preview: diamondPreview.url, hardware: { pull: diamondPull.url, tooth: diamondTooth.url }, tape: "--zip-diamond-tape", tapeDark: "--zip-diamond-shadow", glow: "--zip-diamond-glow", emblem: "" },
];