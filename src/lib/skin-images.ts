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
  context.filter = "brightness(1.32) contrast(1.12) saturate(1.2)";
  context.drawImage(img, 0, 0, canvas.width, canvas.height);
  return canvas;
});