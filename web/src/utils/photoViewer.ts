import type { Block } from '../types';

export interface ViewerPhoto {
  id: string;
  url: string;
  caption: string;
}

export interface Size {
  width: number;
  height: number;
}

export interface Point {
  x: number;
  y: number;
}

export const ZOOM_MIN = 1;
export const ZOOM_MAX = 4;
export const DOUBLE_TAP_ZOOM = 2.5;
/** Above this the page counts as zoomed (paging off, single-finger drags pan). */
export const ZOOMED_EPSILON = 1.02;
export const DISMISS_FRACTION_DISTANCE = 448;
export const DISMISS_DISTANCE = 120;
/** px/ms; a quick downward flick closes even when it travelled less than DISMISS_DISTANCE. */
export const DISMISS_FLING_VELOCITY = 0.8;
export const PAGE_FLING_VELOCITY = 0.35;
export const PAGE_DISTANCE_FRACTION = 0.18;

export const FILM_STRIP = {
  height: 56,
  padding: 8,
  gap: 5,
  tileWidth: 38,
  tileHeight: 40,
  activeWidth: 50,
  activeHeight: 44,
} as const;

/** Viewer items: every photo block with a non-blank URL, in block order, resolved like the editor does. */
export function extractViewerPhotos(blocks: Block[], resolve: (url: string) => string): ViewerPhoto[] {
  const photos: ViewerPhoto[] = [];
  for (const b of blocks) {
    if (b.type !== 'photo') continue;
    const raw = (b.url ?? '').trim();
    if (!raw) continue;
    const url = resolve(raw);
    if (!url) continue;
    photos.push({ id: b.id, url, caption: (b.caption ?? '').trim() });
  }
  return photos;
}

export function clamp(v: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, v));
}

export function clampZoom(scale: number): number {
  if (!Number.isFinite(scale)) return ZOOM_MIN;
  return clamp(scale, ZOOM_MIN, ZOOM_MAX);
}

/** Aspect-fit `natural` inside `box`. */
export function fitContain(natural: Size, box: Size): Size {
  if (natural.width <= 0 || natural.height <= 0 || box.width <= 0 || box.height <= 0) return { width: 0, height: 0 };
  const s = Math.min(box.width / natural.width, box.height / natural.height);
  return { width: natural.width * s, height: natural.height * s };
}

/**
 * Keeps a zoomed image covering the viewport: the offset (from the centred position) may only move an
 * edge up to the viewport edge; along an axis where the image is smaller than the viewport it stays centred.
 */
export function clampPan(offset: Point, scale: number, content: Size, viewport: Size): Point {
  const maxX = Math.max(0, (content.width * scale - viewport.width) / 2);
  const maxY = Math.max(0, (content.height * scale - viewport.height) / 2);
  return { x: clamp(offset.x, -maxX, maxX) || 0, y: clamp(offset.y, -maxY, maxY) || 0 };
}

/**
 * Offset that keeps the content point under `anchor` fixed while the scale changes from `fromScale` to
 * `toScale`. `anchor` and offsets are relative to the viewport centre (the transform origin).
 */
export function zoomAround(anchor: Point, fromScale: number, fromOffset: Point, toScale: number): Point {
  const qx = (anchor.x - fromOffset.x) / fromScale;
  const qy = (anchor.y - fromOffset.y) / fromScale;
  return { x: anchor.x - toScale * qx, y: anchor.y - toScale * qy };
}

export interface ZoomState {
  scale: number;
  offset: Point;
}

/** Double-tap: zoomed → back to 1×; at 1× → 2.5× centred on the tapped point (clamped to the image bounds). */
export function doubleTapZoom(current: ZoomState, tap: Point, content: Size, viewport: Size): ZoomState {
  if (current.scale > 1.05) return { scale: 1, offset: { x: 0, y: 0 } };
  const offset = zoomAround(tap, current.scale, current.offset, DOUBLE_TAP_ZOOM);
  return { scale: DOUBLE_TAP_ZOOM, offset: clampPan(offset, DOUBLE_TAP_ZOOM, content, viewport) };
}

export interface DismissVisuals {
  fraction: number;
  backdropAlpha: number;
  contentScale: number;
  chromeAlpha: number;
}

/** Piks swipe-down visuals: f = clamp(offsetY / 448, 0, 1). */
export function dismissVisuals(offsetY: number): DismissVisuals {
  const fraction = clamp(offsetY / DISMISS_FRACTION_DISTANCE, 0, 1);
  return {
    fraction,
    backdropAlpha: Math.max(0.22, 1 - fraction * 0.78),
    contentScale: Math.max(0.86, 1 - fraction * 0.14),
    chromeAlpha: Math.max(0, 1 - fraction * 2.5),
  };
}

export function shouldDismiss(offsetY: number, velocityY: number): boolean {
  return offsetY > DISMISS_DISTANCE || (offsetY > 24 && velocityY > DISMISS_FLING_VELOCITY);
}

/** Page to settle on after a horizontal drag of `dx` px (negative = towards the next photo). */
export function pageAfterSwipe(index: number, count: number, dx: number, velocityX: number, pageWidth: number): number {
  let target = index;
  const far = Math.abs(dx) > pageWidth * PAGE_DISTANCE_FRACTION;
  const flung = Math.abs(velocityX) > PAGE_FLING_VELOCITY && Math.sign(velocityX) === Math.sign(dx);
  if (dx !== 0 && (far || flung)) target = dx < 0 ? index + 1 : index - 1;
  return clamp(target, 0, Math.max(0, count - 1));
}

/** Rubber-band resistance when dragging past the first/last photo. */
export function rubberBand(dx: number, index: number, count: number): number {
  if ((index === 0 && dx > 0) || (index === count - 1 && dx < 0)) return dx * 0.35;
  return dx;
}

/** Total width of the strip content once the active tile has finished growing. */
export function filmStripContentWidth(count: number): number {
  if (count <= 0) return 0;
  const { padding, gap, tileWidth, activeWidth } = FILM_STRIP;
  return padding * 2 + activeWidth + (count - 1) * (tileWidth + gap);
}

/** scrollLeft that centres the active tile (computed for the settled layout, clamped to the scroll range). */
export function filmStripScrollLeft(index: number, count: number, viewportWidth: number): number {
  if (count <= 0 || viewportWidth <= 0) return 0;
  const { padding, gap, tileWidth, activeWidth } = FILM_STRIP;
  const i = clamp(index, 0, count - 1);
  const center = padding + i * (tileWidth + gap) + activeWidth / 2;
  const max = Math.max(0, filmStripContentWidth(count) - viewportWidth);
  return clamp(center - viewportWidth / 2, 0, max);
}
