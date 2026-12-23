import { describe, expect, it } from 'vitest';
import type { Block } from '../types';
import {
  NF_SPRINGS,
  assignStaggerRanks,
  nextRevealKey,
  revealDelayMs,
  revealSignature,
  springEasing,
  springValue,
  type RevealKeyParts,
} from '../utils/motion';
import {
  clampPan,
  clampZoom,
  dismissVisuals,
  doubleTapZoom,
  extractViewerPhotos,
  filmStripScrollLeft,
  fitContain,
  pageAfterSwipe,
  shouldDismiss,
  zoomAround,
} from '../utils/photoViewer';

describe('photo viewer items', () => {
  it('collects photo blocks with a non-blank url in block order and resolves relative urls', () => {
    const blocks: Block[] = [
      { id: 't', type: 'text', content: 'Walk' },
      { id: 'p1', type: 'photo', url: '/api/files/note_photos/a/one.jpg', storagePath: 'a', caption: ' Harbour ' },
      { id: 'p2', type: 'photo', url: '   ', storagePath: 'b', caption: 'blank' },
      { id: 'f', type: 'file', url: '/api/files/x', storagePath: 'x', filename: 'a.pdf', mimeType: 'application/pdf', size: 1 },
      { id: 'p3', type: 'photo', url: 'https://cdn.example.com/two.jpg', storagePath: 'c', caption: '' },
    ];
    const photos = extractViewerPhotos(blocks, url => (url.startsWith('/') ? `http://127.0.0.1:8090${url}` : url));
    expect(photos).toEqual([
      { id: 'p1', url: 'http://127.0.0.1:8090/api/files/note_photos/a/one.jpg', caption: 'Harbour' },
      { id: 'p3', url: 'https://cdn.example.com/two.jpg', caption: '' },
    ]);
  });
});

describe('zoom and pan math', () => {
  const viewport = { width: 400, height: 800 };
  const content = fitContain({ width: 1600, height: 1200 }, viewport); // 400 × 300

  it('aspect-fits and clamps the zoom to 1×–4×', () => {
    expect(content).toEqual({ width: 400, height: 300 });
    expect(clampZoom(0.4)).toBe(1);
    expect(clampZoom(9)).toBe(4);
    expect(clampZoom(Number.NaN)).toBe(1);
  });

  it('never lets an image edge enter the viewport while zoomed', () => {
    // 2× → 800 × 600: 200 px of horizontal travel each way, none vertically (image shorter than viewport).
    expect(clampPan({ x: 500, y: 90 }, 2, content, viewport)).toEqual({ x: 200, y: 0 });
    expect(clampPan({ x: -500, y: -90 }, 2, content, viewport)).toEqual({ x: -200, y: 0 });
    // 4× → 1600 × 1200: 400 vertical travel.
    expect(clampPan({ x: 0, y: -999 }, 4, content, viewport)).toEqual({ x: 0, y: -200 });
    expect(clampPan({ x: 30, y: 30 }, 1, content, viewport)).toEqual({ x: 0, y: 0 });
  });

  it('keeps the anchor point fixed while zooming', () => {
    const anchor = { x: 100, y: -50 };
    const offset = zoomAround(anchor, 1, { x: 0, y: 0 }, 2);
    expect(offset).toEqual({ x: -100, y: 50 });
    // The content point under the anchor maps back to the anchor.
    expect((anchor.x - offset.x) / 2).toBeCloseTo(anchor.x - 0);
  });

  it('double tap toggles 1× ↔ 2.5× around the tap point', () => {
    const zoomed = doubleTapZoom({ scale: 1, offset: { x: 0, y: 0 } }, { x: 60, y: 0 }, content, viewport);
    expect(zoomed.scale).toBe(2.5);
    expect(zoomed.offset.x).toBeCloseTo(-90);
    expect(zoomed.offset.y).toBe(0);
    expect(doubleTapZoom(zoomed, { x: 0, y: 0 }, content, viewport)).toEqual({ scale: 1, offset: { x: 0, y: 0 } });
    // At 2.5× the image is still shorter than the viewport, so a tap below it stays vertically centred.
    expect(doubleTapZoom({ scale: 1, offset: { x: 0, y: 0 } }, { x: 0, y: 300 }, content, viewport).offset.y).toBe(0);
    // Wide content: a tap near the right edge pans as far as the image edge allows.
    const wide = { width: 400, height: 800 };
    expect(doubleTapZoom({ scale: 1, offset: { x: 0, y: 0 } }, { x: 199, y: 399 }, wide, viewport).offset).toEqual({ x: -298.5, y: -598.5 });
    expect(doubleTapZoom({ scale: 1, offset: { x: 0, y: 0 } }, { x: 260, y: 0 }, wide, viewport).offset.x).toBe(-300);
  });
});

describe('dismiss and paging gestures', () => {
  it('follows the Piks swipe-down curve', () => {
    expect(dismissVisuals(0)).toEqual({ fraction: 0, backdropAlpha: 1, contentScale: 1, chromeAlpha: 1 });
    const half = dismissVisuals(224);
    expect(half.backdropAlpha).toBeCloseTo(0.61);
    expect(half.contentScale).toBeCloseTo(0.93);
    expect(half.chromeAlpha).toBe(0);
    const far = dismissVisuals(2000);
    expect(far.backdropAlpha).toBeCloseTo(0.22);
    expect(far.contentScale).toBeCloseTo(0.86);
  });

  it('closes past 120 px or on a fast downward fling', () => {
    expect(shouldDismiss(121, 0)).toBe(true);
    expect(shouldDismiss(119, 0)).toBe(false);
    expect(shouldDismiss(60, 1.2)).toBe(true);
    expect(shouldDismiss(10, 1.2)).toBe(false);
  });

  it('settles swipes on the neighbouring page and clamps at the ends', () => {
    expect(pageAfterSwipe(1, 4, -120, 0, 400)).toBe(2);
    expect(pageAfterSwipe(1, 4, -20, -0.8, 400)).toBe(2);
    expect(pageAfterSwipe(1, 4, -20, 0.8, 400)).toBe(1);
    expect(pageAfterSwipe(1, 4, 150, 0, 400)).toBe(0);
    expect(pageAfterSwipe(3, 4, -300, -2, 400)).toBe(3);
    expect(pageAfterSwipe(0, 4, 300, 2, 400)).toBe(0);
  });

  it('centres the active film strip tile within the scroll range', () => {
    // 10 tiles: content = 16 + 50 + 9 × 43 = 453.
    expect(filmStripScrollLeft(0, 10, 200)).toBe(0);
    expect(filmStripScrollLeft(5, 10, 200)).toBe(8 + 5 * 43 + 25 - 100);
    expect(filmStripScrollLeft(9, 10, 200)).toBe(453 - 200);
    expect(filmStripScrollLeft(2, 3, 400)).toBe(0);
  });
});

describe('motion tokens', () => {
  it('samples springs into linear() easings that start at 0, end at 1 and overshoot when bouncy', () => {
    const bouncy = springEasing(NF_SPRINGS.bouncy, 40);
    const values = bouncy.slice('linear('.length, -1).split(', ').map(Number);
    expect(values).toHaveLength(41);
    expect(values[0]).toBe(0);
    expect(values[40]).toBe(1);
    expect(Math.max(...values)).toBeGreaterThan(1.03);
    // Settled by the end of its duration.
    expect(Math.abs(springValue(NF_SPRINGS.bouncy.durationMs / 1000, 0.64, 340) - 1)).toBeLessThan(0.015);
    expect(Math.abs(springValue(NF_SPRINGS.snappy.durationMs / 1000, 0.82, 500) - 1)).toBeLessThan(0.015);
  });

  it('staggers reveals by 24 ms for indexes 1…14 only', () => {
    expect(revealDelayMs(0)).toBe(0);
    expect(revealDelayMs(1)).toBe(24);
    expect(revealDelayMs(14)).toBe(336);
    expect(revealDelayMs(15)).toBe(0);
  });

  it('ranks a reveal batch by list position, sharing ranks for a header and its first card', () => {
    expect(assignStaggerRanks([7, 5, 5, 9, 6])).toEqual([2, 0, 0, 3, 1]);
    expect(assignStaggerRanks([])).toEqual([]);
  });

  it('bumps the reveal key for list-shaping changes only', () => {
    const base: RevealKeyParts = {
      tab: 'notes',
      layout: 'list',
      groupBy: 'none',
      sortOrder: 'updatedAt',
      quickFilter: 'all',
      sectionId: null,
      tag: null,
      search: '',
      userId: 'u1',
    };
    let key = nextRevealKey(null, revealSignature(base));
    expect(key.generation).toBe(0);
    key = nextRevealKey(key, revealSignature({ ...base }));
    expect(key.generation).toBe(0);
    key = nextRevealKey(key, revealSignature({ ...base, layout: 'grid2' }));
    expect(key.generation).toBe(1);
    // Switching back still replays (A → B → A).
    key = nextRevealKey(key, revealSignature(base));
    expect(key.generation).toBe(2);
    key = nextRevealKey(key, revealSignature({ ...base, search: '  Walk ' }));
    expect(key.generation).toBe(3);
    key = nextRevealKey(key, revealSignature({ ...base, search: 'walk' }));
    expect(key.generation).toBe(3);
  });
});
