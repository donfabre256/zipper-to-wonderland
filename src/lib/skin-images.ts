type CoverSource = { cover: string; coverSm?: string };

export function skinCoverSource(skin: CoverSource, width: number, pixelRatio: number) {
  return width * Math.min(Math.max(pixelRatio, 1), 2) <= 1100 && skin.coverSm
    ? skin.coverSm : skin.cover;
}

export function createCoverCache<T>(capacity: number, load: (url: string) => Promise<T>) {
  const entries = new Map<string, Promise<T>>();
  return (url: string): Promise<T> => {
    const existing = entries.get(url);
    if (existing) {
      entries.delete(url);
      entries.set(url, existing);
      return existing;
    }
    const pending = load(url).catch((error: unknown) => {
      if (entries.get(url) === pending) entries.delete(url);
      throw error;
    });
    entries.set(url, pending);
    if (entries.size > capacity) {
      const oldest = entries.keys().next().value;
      if (oldest !== undefined) entries.delete(oldest);
    }
    return pending;
  };
}

/** Darker skins get a stronger lift; light skins stay close to their original look. */
export function coverBrightness(averageLuma: number) {
  const l = averageLuma;
  if (l >= 0.35) return Math.max(1.08, 1.62 - 0.85 * l); // lighter skins: unchanged
  if (l >= 0.2) return 1.3225 + ((0.35 - l) / 0.15) * 0.0775; // dark: slightly gentler
  return Math.min(1.72, 1.4 + (0.2 - l) * 2); // darkest: extra lift
}

/** Boosted dark skins get softer contrast so highlights and texture are not clipped. */
export function coverContrast(brightness: number) {
  return brightness <= 1.3225 ? 1.12 : Math.max(1.02, 1.12 - (brightness - 1.3225) * 0.25);
}

function averageLuma(img: HTMLImageElement) {
  const probe = document.createElement("canvas");
  probe.width = probe.height = 24;
  const context = probe.getContext("2d", { willReadFrequently: true });
  if (!context) return 0.35;
  context.drawImage(img, 0, 0, 24, 24);
  const data = context.getImageData(0, 0, 24, 24).data;
  let total = 0;
  for (let i = 0; i < data.length; i += 4) total += 0.2126 * (data[i] ?? 0) + 0.7152 * (data[i + 1] ?? 0) + 0.0722 * (data[i + 2] ?? 0);
  return total / (data.length / 4) / 255;
}

// Keep just three processed covers, rather than retaining the entire pack on Android.
export const loadSkinCover = createCoverCache<HTMLCanvasElement | HTMLImageElement>(3, async (url) => {
  const img = new Image();
  img.decoding = "async";
  img.src = url;
  await img.decode();
  const scale = Math.min(1, 1600 / Math.max(img.width, img.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(img.width * scale);
  canvas.height = Math.round(img.height * scale);
  const context = canvas.getContext("2d");
  if (!context) return img;
  let brightness = 1.32;
  try { brightness = coverBrightness(averageLuma(img)); } catch { /* Fall back to the standard lift. */ }
  context.filter = `brightness(${brightness.toFixed(3)}) contrast(${coverContrast(brightness).toFixed(3)}) saturate(1.2)`;
  context.drawImage(img, 0, 0, canvas.width, canvas.height);
  return canvas;
});