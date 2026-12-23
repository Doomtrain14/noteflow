import { useCallback, useEffect, useLayoutEffect, useRef, useState, type PointerEvent as ReactPointerEvent } from 'react';
import { createPortal } from 'react-dom';
import { ImageOff, Loader2, X } from 'lucide-react';
import { NF_SPRINGS, NfMotion, prefersReducedMotion, springEase } from '../utils/motion';
import {
  ZOOMED_EPSILON,
  clamp,
  clampPan,
  clampZoom,
  dismissVisuals,
  doubleTapZoom,
  filmStripScrollLeft,
  fitContain,
  pageAfterSwipe,
  rubberBand,
  shouldDismiss,
  zoomAround,
  type Point,
  type Size,
  type ViewerPhoto,
} from '../utils/photoViewer';

/**
 * Full-screen photo viewer ported from Piks' LightboxScreen: transform pager with swipe paging, pinch / wheel /
 * double-tap zoom with clamped panning, swipe-down to dismiss, tap to toggle chrome and a film strip.
 * Gesture frames are written straight to the DOM; React state only tracks the page, chrome and load states.
 */

interface PhotoViewerProps {
  photos: ViewerPhoto[];
  initialIndex: number;
  onClose: () => void;
}

type LoadState = 'loading' | 'loaded' | 'error';
type GestureMode = 'idle' | 'pending' | 'page' | 'dismiss' | 'pan' | 'pinch' | 'ignored';

interface GestureState {
  mode: GestureMode;
  startX: number;
  startY: number;
  panX: number;
  panY: number;
  multi: boolean;
  samples: { t: number; x: number; y: number }[];
  pinch: { dist: number; mid: Point; scale: number; offset: Point } | null;
}

const TAP_SLOP = 10;
const DOUBLE_TAP_MS = 280;
const FAR_JUMP = 6;

function freshGesture(): GestureState {
  return { mode: 'idle', startX: 0, startY: 0, panX: 0, panY: 0, multi: false, samples: [], pinch: null };
}

function velocityOf(samples: GestureState['samples'], releasedAt: number): Point {
  if (samples.length < 2) return { x: 0, y: 0 };
  const last = samples[samples.length - 1];
  // A finger that stopped before lifting has no fling, even though its last move events were fast.
  if (releasedAt - last.t > 60) return { x: 0, y: 0 };
  let first = samples[0];
  for (const s of samples) {
    if (last.t - s.t <= 100) {
      first = s;
      break;
    }
  }
  const dt = Math.max(1, last.t - first.t);
  return { x: (last.x - first.x) / dt, y: (last.y - first.y) / dt };
}

export function PhotoViewer({ photos, initialIndex, onClose }: PhotoViewerProps) {
  const count = photos.length;
  const [index, setIndex] = useState(() => clamp(initialIndex, 0, Math.max(0, count - 1)));
  const [chromeVisible, setChromeVisible] = useState(true);
  const [closing, setClosing] = useState(false);
  const [zoomed, setZoomed] = useState(false);
  const [viewport, setViewport] = useState<Size>(() => ({ width: window.innerWidth, height: window.innerHeight }));
  const [natural, setNatural] = useState<Record<string, Size>>({});
  const [loads, setLoads] = useState<Record<string, LoadState>>({});
  const [transit, setTransit] = useState<{ from: number; to: number } | null>(null);

  const rootRef = useRef<HTMLDivElement>(null);
  const backdropRef = useRef<HTMLDivElement>(null);
  const stageRef = useRef<HTMLDivElement>(null);
  const trackRef = useRef<HTMLDivElement>(null);
  const topRef = useRef<HTMLDivElement>(null);
  const topInnerRef = useRef<HTMLDivElement>(null);
  const bottomRef = useRef<HTMLDivElement>(null);
  const bottomInnerRef = useRef<HTMLDivElement>(null);
  const stripRef = useRef<HTMLDivElement>(null);
  const closeRef = useRef<HTMLButtonElement>(null);
  const layers = useRef(new Map<number, HTMLDivElement>());

  const indexRef = useRef(index);
  const vpRef = useRef(viewport);
  const naturalRef = useRef(natural);
  const photosRef = useRef(photos);
  const onCloseRef = useRef(onClose);
  const closingRef = useRef(false);
  const zoomedRef = useRef(false);
  const view = useRef({ dragX: 0, dragY: 0, scale: 1, x: 0, y: 0 });
  const gesture = useRef<GestureState>(freshGesture());
  const pointers = useRef(new Map<number, Point>());
  const lastTap = useRef<{ t: number; x: number; y: number } | null>(null);
  const tapTimer = useRef(0);
  const wheelCooldown = useRef(0);
  const animateTrack = useRef(false);
  const stripPlaced = useRef(false);

  indexRef.current = index;
  vpRef.current = viewport;
  naturalRef.current = natural;
  photosRef.current = photos;
  onCloseRef.current = onClose;

  const contentSize = useCallback((): Size | null => {
    const photo = photosRef.current[indexRef.current];
    const n = photo ? naturalRef.current[photo.id] : undefined;
    if (!n) return null;
    const fit = fitContain(n, vpRef.current);
    return fit.width > 0 ? fit : null;
  }, []);

  const relative = (p: Point): Point => ({ x: p.x - vpRef.current.width / 2, y: p.y - vpRef.current.height / 2 });

  const applyTrack = useCallback((animate: boolean) => {
    const el = trackRef.current;
    if (!el) return;
    const reduced = prefersReducedMotion();
    el.style.transition = animate && !reduced ? `transform ${NF_SPRINGS.snappy.durationMs + 20}ms ${springEase('snappy')}` : 'none';
    el.style.transform = `translate3d(${-indexRef.current * vpRef.current.width + view.current.dragX}px, 0, 0)`;
  }, []);

  const applyDismiss = useCallback((animate: boolean) => {
    const v = dismissVisuals(view.current.dragY);
    const transition = animate && !prefersReducedMotion() ? `${NF_SPRINGS.settle.durationMs}ms ${springEase('settle')}` : '';
    const stage = stageRef.current;
    if (stage) {
      stage.style.transition = transition ? `transform ${transition}` : 'none';
      stage.style.transform = view.current.dragY ? `translate3d(0, ${view.current.dragY}px, 0) scale(${v.contentScale})` : '';
    }
    const backdrop = backdropRef.current;
    if (backdrop) {
      backdrop.style.transition = transition ? `opacity ${NF_SPRINGS.settle.durationMs}ms ease-out` : 'none';
      backdrop.style.opacity = String(v.backdropAlpha);
    }
    for (const el of [topInnerRef.current, bottomInnerRef.current]) {
      if (!el) continue;
      el.style.transition = transition ? `opacity ${NfMotion.quickMs}ms ease-out` : 'none';
      el.style.opacity = String(v.chromeAlpha);
    }
  }, []);

  const applyZoom = useCallback((animate: boolean) => {
    const layer = layers.current.get(indexRef.current);
    const { scale, x, y } = view.current;
    if (layer?.isConnected) {
      layer.style.transition = animate && !prefersReducedMotion() ? `transform 250ms ${NfMotion.easeOut}` : 'none';
      layer.style.transform = scale === 1 && x === 0 && y === 0 ? '' : `translate3d(${x}px, ${y}px, 0) scale(${scale})`;
    }
    const isZoomed = scale > ZOOMED_EPSILON;
    if (isZoomed !== zoomedRef.current) {
      zoomedRef.current = isZoomed;
      setZoomed(isZoomed);
    }
  }, []);

  const resetZoom = useCallback(
    (animate: boolean) => {
      view.current.scale = 1;
      view.current.x = 0;
      view.current.y = 0;
      applyZoom(animate);
    },
    [applyZoom]
  );

  const goTo = useCallback(
    (target: number) => {
      const total = photosRef.current.length;
      const next = clamp(target, 0, Math.max(0, total - 1));
      const from = indexRef.current;
      view.current.dragX = 0;
      if (next === from) {
        applyTrack(true);
        return;
      }
      const leaving = layers.current.get(from);
      if (leaving) {
        leaving.style.transition = 'none';
        leaving.style.transform = '';
      }
      view.current.scale = 1;
      view.current.x = 0;
      view.current.y = 0;
      if (zoomedRef.current) {
        zoomedRef.current = false;
        setZoomed(false);
      }
      const distance = Math.abs(next - from);
      animateTrack.current = distance <= FAR_JUMP;
      setTransit(distance > 1 && distance <= FAR_JUMP ? { from, to: next } : null);
      indexRef.current = next;
      setIndex(next);
    },
    [applyTrack]
  );

  const requestClose = useCallback(() => {
    if (closingRef.current) return;
    closingRef.current = true;
    setClosing(true);
    window.clearTimeout(tapTimer.current);
    const finish = () => onCloseRef.current();
    const root = rootRef.current;
    if (!root || typeof root.animate !== 'function') {
      finish();
      return;
    }
    if (prefersReducedMotion()) {
      root.animate([{ opacity: 0 }], { duration: 120, fill: 'forwards' }).finished.then(finish, finish);
      return;
    }
    const dragged = view.current.dragY > 0;
    const anims: Animation[] = [];
    const opts: KeyframeAnimationOptions = { duration: 180, easing: NfMotion.easeIn, fill: 'forwards' };
    if (backdropRef.current) anims.push(backdropRef.current.animate([{ opacity: 0 }], opts));
    if (stageRef.current) {
      anims.push(
        stageRef.current.animate(dragged ? [{ translate: '0px 22vh', opacity: 0 }] : [{ scale: '0.92', opacity: 0 }], opts)
      );
    }
    for (const el of [topRef.current, bottomRef.current]) if (el) anims.push(el.animate([{ opacity: 0 }], { ...opts, duration: 140 }));
    Promise.all(anims.map(a => a.finished)).then(finish, finish);
  }, []);

  // Open: backdrop fades in, the photo scales 0.92 → 1, chrome slides in 12px after 60 ms.
  useLayoutEffect(() => {
    applyTrack(false);
    applyDismiss(false);
    const reduced = prefersReducedMotion();
    const backdrop = backdropRef.current;
    const stage = stageRef.current;
    if (!backdrop || !stage || typeof stage.animate !== 'function') return;
    if (reduced) {
      for (const el of [backdrop, stage, topRef.current, bottomRef.current]) el?.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 150 });
      return;
    }
    backdrop.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 200, easing: NfMotion.easeOut });
    stage.animate([{ scale: '0.92' }, { scale: '1' }], { duration: NF_SPRINGS.open.durationMs, easing: springEase('open') });
    stage.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 200, easing: NfMotion.easeOut });
    const chromeIn = (el: HTMLElement | null, dy: number) =>
      el?.animate(
        [
          { opacity: 0, translate: `0px ${dy}px` },
          { opacity: 1, translate: '0px 0px' },
        ],
        { duration: 220, delay: 60, easing: NfMotion.easeOut, fill: 'backwards' }
      );
    chromeIn(topRef.current, -12);
    chromeIn(bottomRef.current, 12);
  }, [applyTrack, applyDismiss]);

  // Page changes (swipe, keys, film strip) animate the track after the new neighbours are mounted.
  useLayoutEffect(() => {
    applyTrack(animateTrack.current);
    animateTrack.current = false;
  }, [index, viewport.width, applyTrack]);

  useEffect(() => {
    if (!transit) return;
    const t = window.setTimeout(() => setTransit(null), NF_SPRINGS.snappy.durationMs + 80);
    return () => window.clearTimeout(t);
  }, [transit]);

  // Keep the active film strip tile centred.
  useEffect(() => {
    const strip = stripRef.current;
    if (!strip) return;
    const left = filmStripScrollLeft(index, count, strip.clientWidth);
    strip.scrollTo({ left, behavior: stripPlaced.current && !prefersReducedMotion() ? 'smooth' : 'auto' });
    stripPlaced.current = true;
  }, [index, count]);

  // Photos can change underneath (sync); keep the index valid and close when nothing is left.
  useEffect(() => {
    if (count === 0) requestClose();
    else if (index > count - 1) goTo(count - 1);
  }, [count, index, goTo, requestClose]);

  useEffect(() => {
    const onResize = () => setViewport({ width: window.innerWidth, height: window.innerHeight });
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, []);

  useEffect(() => {
    const prevFocus = document.activeElement as HTMLElement | null;
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const meta = document.querySelector('meta[name="theme-color"]');
    const prevTheme = meta?.getAttribute('content') ?? null;
    meta?.setAttribute('content', '#000000');
    closeRef.current?.focus({ preventScroll: true });
    return () => {
      document.body.style.overflow = prevOverflow;
      if (meta && prevTheme !== null) meta.setAttribute('content', prevTheme);
      window.clearTimeout(tapTimer.current);
      prevFocus?.focus?.({ preventScroll: true });
    };
  }, []);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (closingRef.current) return;
      if (e.key === 'Escape') {
        e.preventDefault();
        e.stopPropagation();
        requestClose();
      } else if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
        e.preventDefault();
        e.stopPropagation();
        goTo(indexRef.current + (e.key === 'ArrowRight' ? 1 : -1));
      } else if (e.key === 'Tab') {
        const root = rootRef.current;
        if (!root) return;
        const focusables = Array.from(root.querySelectorAll<HTMLElement>('button:not([disabled])'));
        if (focusables.length === 0) return;
        const first = focusables[0];
        const last = focusables[focusables.length - 1];
        const active = document.activeElement as HTMLElement | null;
        if (!active || !root.contains(active)) {
          e.preventDefault();
          first.focus();
        } else if (e.shiftKey && active === first) {
          e.preventDefault();
          last.focus();
        } else if (!e.shiftKey && active === last) {
          e.preventDefault();
          first.focus();
        }
      }
    };
    window.addEventListener('keydown', onKey, true);
    return () => window.removeEventListener('keydown', onKey, true);
  }, [goTo, requestClose]);

  // Ctrl/⌘ + wheel (and trackpad pinch) zooms around the cursor; plain wheel pans while zoomed.
  useEffect(() => {
    const stage = stageRef.current;
    if (!stage) return;
    const onWheel = (e: WheelEvent) => {
      e.preventDefault();
      if (closingRef.current) return;
      const unit = e.deltaMode === 1 ? 16 : e.deltaMode === 2 ? vpRef.current.height : 1;
      const dx = e.deltaX * unit;
      const dy = e.deltaY * unit;
      const content = contentSize();
      const v = view.current;
      if (e.ctrlKey || e.metaKey) {
        if (!content) return;
        const nextScale = clampZoom(v.scale * Math.exp(-clamp(dy, -100, 100) * 0.0025));
        if (nextScale <= 1.001) {
          resetZoom(false);
          return;
        }
        const offset = clampPan(zoomAround(relative({ x: e.clientX, y: e.clientY }), v.scale, { x: v.x, y: v.y }, nextScale), nextScale, content, vpRef.current);
        v.scale = nextScale;
        v.x = offset.x;
        v.y = offset.y;
        applyZoom(false);
        return;
      }
      if (v.scale > ZOOMED_EPSILON && content) {
        const offset = clampPan({ x: v.x - dx, y: v.y - dy }, v.scale, content, vpRef.current);
        v.x = offset.x;
        v.y = offset.y;
        applyZoom(false);
        return;
      }
      if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > 20 && performance.now() > wheelCooldown.current) {
        wheelCooldown.current = performance.now() + 450;
        goTo(indexRef.current + (dx > 0 ? 1 : -1));
      }
    };
    stage.addEventListener('wheel', onWheel, { passive: false });
    return () => stage.removeEventListener('wheel', onWheel);
  }, [applyZoom, contentSize, goTo, resetZoom]);

  function toggleChromeLater(x: number, y: number, t: number) {
    const prev = lastTap.current;
    if (prev && t - prev.t < DOUBLE_TAP_MS && Math.hypot(x - prev.x, y - prev.y) < 40) {
      window.clearTimeout(tapTimer.current);
      lastTap.current = null;
      const content = contentSize();
      if (!content) return;
      const v = view.current;
      const next = doubleTapZoom({ scale: v.scale, offset: { x: v.x, y: v.y } }, relative({ x, y }), content, vpRef.current);
      v.scale = next.scale;
      v.x = next.offset.x;
      v.y = next.offset.y;
      applyZoom(true);
      return;
    }
    lastTap.current = { t, x, y };
    window.clearTimeout(tapTimer.current);
    tapTimer.current = window.setTimeout(() => {
      lastTap.current = null;
      setChromeVisible(visible => !visible);
    }, DOUBLE_TAP_MS);
  }

  function startPinch() {
    const [a, b] = Array.from(pointers.current.values());
    const g = gesture.current;
    g.mode = 'pinch';
    g.multi = true;
    g.pinch = {
      dist: Math.max(1, Math.hypot(a.x - b.x, a.y - b.y)),
      mid: relative({ x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 }),
      scale: view.current.scale,
      offset: { x: view.current.x, y: view.current.y },
    };
  }

  function onPointerDown(e: ReactPointerEvent<HTMLDivElement>) {
    if (closingRef.current || (e.pointerType === 'mouse' && e.button !== 0)) return;
    e.currentTarget.setPointerCapture?.(e.pointerId);
    pointers.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
    const g = gesture.current;
    if (pointers.current.size === 1) {
      gesture.current = {
        ...freshGesture(),
        mode: 'pending',
        startX: e.clientX,
        startY: e.clientY,
        samples: [{ t: e.timeStamp, x: e.clientX, y: e.clientY }],
      };
      return;
    }
    if (pointers.current.size === 2) {
      if (g.mode === 'page') {
        view.current.dragX = 0;
        applyTrack(true);
      } else if (g.mode === 'dismiss') {
        view.current.dragY = 0;
        applyDismiss(true);
      }
      if (contentSize()) startPinch();
      else {
        g.mode = 'ignored';
        g.multi = true;
      }
    }
  }

  function onPointerMove(e: ReactPointerEvent<HTMLDivElement>) {
    const p = pointers.current.get(e.pointerId);
    if (!p) return;
    p.x = e.clientX;
    p.y = e.clientY;
    const g = gesture.current;
    const v = view.current;
    if (g.mode === 'pinch' && g.pinch && pointers.current.size >= 2) {
      const content = contentSize();
      if (!content) return;
      const [a, b] = Array.from(pointers.current.values());
      const mid = relative({ x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 });
      const scale = clampZoom((g.pinch.scale * Math.hypot(a.x - b.x, a.y - b.y)) / g.pinch.dist);
      const qx = (g.pinch.mid.x - g.pinch.offset.x) / g.pinch.scale;
      const qy = (g.pinch.mid.y - g.pinch.offset.y) / g.pinch.scale;
      const offset = clampPan({ x: mid.x - scale * qx, y: mid.y - scale * qy }, scale, content, vpRef.current);
      v.scale = scale;
      v.x = offset.x;
      v.y = offset.y;
      applyZoom(false);
      return;
    }
    if (pointers.current.size !== 1) return;
    g.samples.push({ t: e.timeStamp, x: e.clientX, y: e.clientY });
    if (g.samples.length > 12) g.samples.shift();
    const dx = e.clientX - g.startX;
    const dy = e.clientY - g.startY;
    if (g.mode === 'pending') {
      if (Math.hypot(dx, dy) < TAP_SLOP) return;
      if (v.scale > ZOOMED_EPSILON) {
        g.mode = 'pan';
        g.startX = e.clientX;
        g.startY = e.clientY;
        g.panX = v.x;
        g.panY = v.y;
        return;
      }
      if (dy > 0 && dy > Math.abs(dx) * 1.35) g.mode = 'dismiss';
      else if (Math.abs(dx) >= Math.abs(dy)) g.mode = 'page';
      else g.mode = 'ignored';
    }
    if (g.mode === 'page') {
      v.dragX = rubberBand(dx, indexRef.current, photosRef.current.length);
      applyTrack(false);
    } else if (g.mode === 'dismiss') {
      v.dragY = Math.max(0, dy);
      applyDismiss(false);
    } else if (g.mode === 'pan') {
      const content = contentSize();
      if (!content) return;
      const offset = clampPan({ x: g.panX + dx, y: g.panY + dy }, v.scale, content, vpRef.current);
      v.x = offset.x;
      v.y = offset.y;
      applyZoom(false);
    }
  }

  function endPointer(e: ReactPointerEvent<HTMLDivElement>, cancelled: boolean) {
    if (!pointers.current.has(e.pointerId)) return;
    pointers.current.delete(e.pointerId);
    const g = gesture.current;
    const v = view.current;
    if (g.mode === 'pinch') {
      const rest = Array.from(pointers.current.values());
      if (rest.length === 1) {
        g.mode = v.scale > ZOOMED_EPSILON ? 'pan' : 'ignored';
        g.startX = rest[0].x;
        g.startY = rest[0].y;
        g.panX = v.x;
        g.panY = v.y;
      } else if (rest.length === 0) {
        if (v.scale < 1.05) resetZoom(true);
        g.mode = 'idle';
      }
      return;
    }
    if (pointers.current.size > 0) return;
    const vel = velocityOf(g.samples, e.timeStamp);
    if (g.mode === 'page') {
      const target = cancelled ? indexRef.current : pageAfterSwipe(indexRef.current, photosRef.current.length, v.dragX, vel.x, vpRef.current.width);
      goTo(target);
    } else if (g.mode === 'dismiss') {
      if (!cancelled && shouldDismiss(v.dragY, vel.y)) requestClose();
      else {
        v.dragY = 0;
        applyDismiss(true);
      }
    } else if (g.mode === 'pending' && !g.multi && !cancelled) {
      toggleChromeLater(e.clientX, e.clientY, e.timeStamp);
    }
    g.mode = 'idle';
  }

  function onImageLoad(id: string, img: HTMLImageElement) {
    const size = { width: img.naturalWidth, height: img.naturalHeight };
    setNatural(prev => (prev[id]?.width === size.width && prev[id]?.height === size.height ? prev : { ...prev, [id]: size }));
    setLoads(prev => (prev[id] === 'loaded' ? prev : { ...prev, [id]: 'loaded' }));
  }

  const rendered = new Set<number>();
  for (let i = index - 1; i <= index + 1; i++) if (i >= 0 && i < count) rendered.add(i);
  if (transit) {
    for (let i = Math.min(transit.from, transit.to); i <= Math.max(transit.from, transit.to); i++) if (i >= 0 && i < count) rendered.add(i);
  }

  const current = photos[index];
  const caption = current?.caption ?? '';

  return createPortal(
    <div
      ref={rootRef}
      role="dialog"
      aria-modal="true"
      aria-label="Photo viewer"
      className="nf-viewer"
      data-closing={closing}
      data-zoomed={zoomed}
    >
      <div ref={backdropRef} className="nf-viewer-backdrop" />

      <div
        ref={stageRef}
        className="nf-viewer-stage"
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={e => endPointer(e, false)}
        onPointerCancel={e => endPointer(e, true)}
        onContextMenu={e => e.preventDefault()}
      >
        <div ref={trackRef} className="nf-viewer-track">
          {[...rendered].map(i => {
            const photo = photos[i];
            const state = loads[photo.id] ?? 'loading';
            const fit = natural[photo.id] ? fitContain(natural[photo.id], viewport) : null;
            return (
              <div
                key={photo.id}
                className="nf-viewer-page"
                style={{ width: viewport.width, height: viewport.height, transform: `translate3d(${i * viewport.width}px, 0, 0)` }}
                aria-hidden={i !== index}
              >
                <div
                  ref={el => {
                    if (el) layers.current.set(i, el);
                  }}
                  className="nf-viewer-zoom"
                >
                  {state !== 'loaded' && state !== 'error' && (
                    <div className="nf-viewer-placeholder">
                      <Loader2 className="h-7 w-7 animate-spin" />
                    </div>
                  )}
                  {state === 'error' ? (
                    <div className="nf-viewer-error" role="img" aria-label="Couldn't load photo">
                      <ImageOff className="h-9 w-9" strokeWidth={1.6} />
                      <span>Couldn't load photo</span>
                    </div>
                  ) : (
                    <img
                      src={photo.url}
                      alt={photo.caption || `Photo ${i + 1} of ${count}`}
                      draggable={false}
                      decoding="async"
                      className="nf-viewer-img"
                      data-loaded={state === 'loaded' && !!fit}
                      style={fit ? { width: fit.width, height: fit.height } : undefined}
                      onLoad={e => onImageLoad(photo.id, e.currentTarget)}
                      onError={() => setLoads(prev => ({ ...prev, [photo.id]: 'error' }))}
                    />
                  )}
                </div>
              </div>
            );
          })}
        </div>
      </div>

      <div ref={topRef} className="nf-viewer-chrome nf-viewer-top" data-visible={chromeVisible}>
        <div ref={topInnerRef} className="flex items-center justify-between">
          <button ref={closeRef} type="button" onClick={requestClose} aria-label="Close photo viewer" className="nf-viewer-glass nf-viewer-close nf-viewer-hit">
            <X className="h-5 w-5" strokeWidth={2.2} />
          </button>
          {count > 1 && (
            <div className="nf-viewer-glass nf-viewer-counter" aria-live="polite">
              {index + 1} / {count}
            </div>
          )}
        </div>
      </div>

      <div ref={bottomRef} className="nf-viewer-chrome nf-viewer-bottom" data-visible={chromeVisible}>
        <div ref={bottomInnerRef} className="flex flex-col items-center gap-2.5">
          {caption && (
            <p key={current?.id} className="nf-viewer-glass nf-viewer-caption nf-viewer-hit">
              {caption}
            </p>
          )}
          {count > 1 && (
            <div className="nf-strip-frame nf-viewer-hit">
              <div ref={stripRef} className="nf-strip" role="group" aria-label="Photos in this note">
                {photos.map((p, i) => (
                  <button
                    key={p.id}
                    type="button"
                    className="nf-strip-tile"
                    data-active={i === index}
                    aria-label={`Photo ${i + 1} of ${count}`}
                    aria-current={i === index ? 'true' : undefined}
                    onClick={() => goTo(i)}
                  >
                    <img src={p.url} alt="" loading="lazy" decoding="async" draggable={false} />
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>
    </div>,
    document.body
  );
}
