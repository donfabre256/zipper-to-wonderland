export const ZIPPER_TOP = 46;
export const ZIPPER_BOTTOM_CLEARANCE = 150;
export const UNLOCK_THRESHOLD = 0.8;

export function progressAtPointer(pointerY: number, grabOffset: number, height: number) {
  const range = Math.max(1, height - ZIPPER_TOP - ZIPPER_BOTTOM_CLEARANCE);
  return Math.min(1, Math.max(0, (pointerY - grabOffset - ZIPPER_TOP) / range));
}

export function releaseMode(progress: number, cancelled = false) {
  return !cancelled && progress >= UNLOCK_THRESHOLD ? "open" : "spring";
}