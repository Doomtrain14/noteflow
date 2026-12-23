import {
  createContext,
  createElement,
  useContext,
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  type HTMLAttributes,
  type ReactNode,
  type RefObject,
} from 'react';
import { NF_SPRINGS, NfMotion, REVEAL, assignStaggerRanks, prefersReducedMotion, revealDelayMs, springEase } from '../utils/motion';

/**
 * Port of Piks' `piksBubbleReveal`: cards grow from 0.62 with a bouncy spring and fade in, staggered by
 * 24 ms per visible position. Elements first revealed while scrolling into view (or when their group expands)
 * use the fast variant. Each element plays once per `(itemKey, revealKey)`; remounts under the same
 * revealKey stay still.
 */

export type RevealVariant = 'bubble' | 'header' | 'subtle';

interface Entry {
  el: HTMLElement;
  order: number;
  variant: RevealVariant;
  state: 'pending' | 'deferred' | 'done';
  anims: Animation[];
}

const noop = () => {};

function motionAvailable(el: HTMLElement): boolean {
  return typeof el.animate === 'function' && typeof IntersectionObserver !== 'undefined' && !prefersReducedMotion();
}

function startReveal(el: HTMLElement, variant: RevealVariant, fast: boolean): Animation[] {
  const alpha = el.animate([{ opacity: fast ? REVEAL.fastFromAlpha : 0 }, { opacity: 1 }], {
    duration: fast ? REVEAL.fastAlphaMs : REVEAL.alphaMs,
    easing: NfMotion.fastOutSlowIn,
    fill: 'backwards',
  });
  const spring = fast ? 'fast' : variant === 'header' ? 'snappy' : 'bouncy';
  const timing: KeyframeAnimationOptions = { duration: NF_SPRINGS[spring].durationMs, easing: springEase(spring), fill: 'backwards' };
  if (variant === 'header') {
    const dy = fast ? REVEAL.headerOffsetPx / 2 : REVEAL.headerOffsetPx;
    return [alpha, el.animate([{ translate: `0px ${dy}px` }, { translate: '0px 0px' }], timing)];
  }
  const from = variant === 'subtle' ? (fast ? 0.98 : REVEAL.subtleFromScale) : fast ? REVEAL.fastFromScale : REVEAL.fromScale;
  return [alpha, el.animate([{ scale: String(from) }, { scale: '1' }], timing)];
}

export class RevealController {
  private io: IntersectionObserver | null = null;
  private entries = new Map<Element, Entry>();
  private seen = new Map<string, string>();

  register(el: HTMLElement, itemKey: string, order: number, variant: RevealVariant, revealKey: string): () => void {
    if (!motionAvailable(el) || this.seen.get(itemKey) === revealKey) return noop;
    this.seen.set(itemKey, revealKey);
    // Hold the start frame (paused) until the observer reports whether the element is on screen.
    const anims = startReveal(el, variant, false);
    anims.forEach(a => a.pause());
    const entry: Entry = { el, order, variant, state: 'pending', anims };
    this.entries.set(el, entry);
    this.observer().observe(el);
    return () => {
      this.io?.unobserve(el);
      if (this.entries.get(el) === entry) this.entries.delete(el);
      entry.anims.forEach(a => a.cancel());
      if (entry.state !== 'done' && this.seen.get(itemKey) === revealKey) this.seen.delete(itemKey);
    };
  }

  dispose() {
    this.io?.disconnect();
    this.io = null;
    this.entries.clear();
  }

  private observer(): IntersectionObserver {
    if (!this.io) this.io = new IntersectionObserver(list => this.onIntersect(list), { threshold: [0, 0.01] });
    return this.io;
  }

  private onIntersect(list: IntersectionObserverEntry[]) {
    const batch: Entry[] = [];
    for (const e of list) {
      const entry = this.entries.get(e.target);
      if (!entry || entry.state === 'done') continue;
      const visible = e.isIntersecting && e.intersectionRect.width > 0 && e.intersectionRect.height > 0;
      if (entry.state === 'pending') {
        if (visible) batch.push(entry);
        else entry.state = 'deferred';
      } else if (visible) {
        this.finish(entry);
        entry.anims.forEach(a => a.cancel());
        entry.anims = startReveal(entry.el, entry.variant, true);
      }
    }
    if (batch.length === 0) return;
    const ranks = assignStaggerRanks(batch.map(b => b.order));
    batch.forEach((entry, i) => {
      this.finish(entry);
      const delay = revealDelayMs(ranks[i]);
      for (const a of entry.anims) {
        a.effect?.updateTiming({ delay });
        a.play();
      }
    });
  }

  private finish(entry: Entry) {
    entry.state = 'done';
    this.io?.unobserve(entry.el);
  }
}

interface RevealScopeValue {
  controller: RevealController;
  revealKey: string;
}

const RevealContext = createContext<RevealScopeValue | null>(null);

/** Everything rendered inside shares one reveal generation; change `revealKey` to replay. */
export function RevealScope({ revealKey, children }: { revealKey: string; children: ReactNode }) {
  const controller = useMemo(() => new RevealController(), []);
  useEffect(() => () => controller.dispose(), [controller]);
  const value = useMemo(() => ({ controller, revealKey }), [controller, revealKey]);
  return <RevealContext.Provider value={value}>{children}</RevealContext.Provider>;
}

export function useRevealKey(): string | null {
  return useContext(RevealContext)?.revealKey ?? null;
}

export function useBubbleReveal<T extends HTMLElement>(itemKey: string, order: number, variant: RevealVariant = 'bubble'): RefObject<T> {
  const scope = useContext(RevealContext);
  const ref = useRef<T>(null);
  const orderRef = useRef(order);
  orderRef.current = order;
  const controller = scope?.controller;
  const revealKey = scope?.revealKey;
  useLayoutEffect(() => {
    const el = ref.current;
    if (!controller || revealKey === undefined || !el) return undefined;
    return controller.register(el, itemKey, orderRef.current, variant, revealKey);
  }, [controller, revealKey, itemKey, variant]);
  return ref;
}

interface RevealProps extends HTMLAttributes<HTMLElement> {
  itemKey: string;
  /** Position in the list (reading order); sets the stagger among items revealed together. */
  order: number;
  variant?: RevealVariant;
  as?: 'div' | 'section';
  /** `animateExit([exitKey])` shrinks every element carrying this key. */
  exitKey?: string;
  /** Elements with a flip key slide to their new place when the list reorders (see `useFlip`). */
  flipKey?: string;
  children?: ReactNode;
}

export function Reveal({ itemKey, order, variant = 'bubble', as = 'div', exitKey, flipKey, children, ...rest }: RevealProps) {
  const ref = useBubbleReveal<HTMLElement>(itemKey, order, variant);
  return createElement(as, { ...rest, ref, 'data-nf-exit': exitKey, 'data-nf-flip': flipKey }, children);
}

function onScreen(el: HTMLElement): boolean {
  const r = el.getBoundingClientRect();
  return r.width > 0 && r.height > 0 && r.bottom > 0 && r.right > 0 && r.top < window.innerHeight && r.left < window.innerWidth;
}

/**
 * Piks delete exit: shrink to 0.42 and fade out (~210 ms, ease-in). Resolve, then remove the item; the list
 * closes the gap through `useFlip`.
 */
export function animateExit(exitKeys: string[]): Promise<void> {
  if (exitKeys.length === 0 || typeof document === 'undefined' || prefersReducedMotion()) return Promise.resolve();
  const els = exitKeys.flatMap(k => Array.from(document.querySelectorAll<HTMLElement>(`[data-nf-exit="${CSS.escape(k)}"]`)));
  const visible = els.filter(el => typeof el.animate === 'function' && onScreen(el));
  if (visible.length === 0) return Promise.resolve();
  const anims = visible.flatMap(el => [
    el.animate([{ scale: String(REVEAL.exitScale) }], { duration: REVEAL.exitMs, easing: NfMotion.easeIn, fill: 'forwards' }),
    el.animate([{ opacity: 0 }], { duration: REVEAL.exitAlphaMs, easing: NfMotion.easeIn, fill: 'forwards' }),
  ]);
  const done = Promise.all(anims.map(a => a.finished.catch(() => a)));
  const timeout = new Promise(resolve => window.setTimeout(resolve, REVEAL.exitMs + 120));
  return Promise.race([done, timeout]).then(() => {
    // Items that survive the action (e.g. a failed delete) must not stay invisible.
    window.setTimeout(() => anims.forEach(a => a.cancel()), 900);
  });
}

function measureFlip(container: HTMLElement): Map<string, DOMRect> {
  const rects = new Map<string, DOMRect>();
  container.querySelectorAll<HTMLElement>('[data-nf-flip]').forEach(node => {
    const key = node.dataset.nfFlip;
    if (key) rects.set(key, node.getBoundingClientRect());
  });
  return rects;
}

/**
 * FLIP placement animation for `[data-nf-flip]` children of `containerRef` whenever `signature` (their order
 * and placement) changes without a reveal replay. The "before" rects are read during render, while the DOM
 * still shows the previous layout.
 */
export function useFlip(containerRef: RefObject<HTMLElement>, signature: string, revealKey: string | null, enabled = true) {
  const committed = useRef<{ signature: string; revealKey: string | null } | null>(null);
  const snapshot = useRef<{ signature: string; rects: Map<string, DOMRect> } | null>(null);

  const container = containerRef.current;
  if (
    enabled &&
    container &&
    committed.current &&
    committed.current.signature !== signature &&
    committed.current.revealKey === revealKey &&
    snapshot.current?.signature !== signature &&
    !prefersReducedMotion()
  ) {
    snapshot.current = { signature, rects: measureFlip(container) };
  }

  useLayoutEffect(() => {
    const snap = snapshot.current;
    const prev = committed.current;
    snapshot.current = null;
    committed.current = { signature, revealKey };
    const el = containerRef.current;
    if (!snap || !el || !prev || snap.signature !== signature || prev.revealKey !== revealKey) return;
    const vh = window.innerHeight;
    const offscreen = (r: DOMRect) => r.bottom < 0 || r.top > vh;
    el.querySelectorAll<HTMLElement>('[data-nf-flip]').forEach(node => {
      const before = snap.rects.get(node.dataset.nfFlip ?? '');
      if (!before || before.width === 0 || typeof node.animate !== 'function') return;
      const after = node.getBoundingClientRect();
      if (after.width === 0 || (offscreen(before) && offscreen(after))) return;
      const dx = before.left + before.width / 2 - (after.left + after.width / 2);
      const dy = before.top + before.height / 2 - (after.top + after.height / 2);
      if (Math.abs(dx) < 1 && Math.abs(dy) < 1) return;
      node.animate([{ translate: `${dx}px ${dy}px` }, { translate: '0px 0px' }], {
        duration: NF_SPRINGS.snappy.durationMs + 40,
        easing: springEase('snappy'),
      });
    });
  }, [signature, revealKey, containerRef]);
}
