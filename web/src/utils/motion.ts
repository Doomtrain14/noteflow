/**
 * NfMotion — the shared motion vocabulary (same names/values as Android `NfMotion` and iOS `NFMotion`).
 * Springs are described like Compose (`dampingRatio`, `stiffness`, mass 1) and rendered on the web as CSS
 * `linear()` easings sampled from the spring curve over a fixed duration.
 */

export interface SpringSpec {
  dampingRatio: number;
  stiffness: number;
  /** Time after which the curve is considered settled (the remainder is < ~1.5 % of the distance). */
  durationMs: number;
}

export const NF_SPRINGS = {
  /** iOS `.spring(response: 0.28, dampingFraction: 0.82)` ↔ Android `spring(0.82f, 500f)`. */
  snappy: { dampingRatio: 0.82, stiffness: 500, durationMs: 260 },
  /** iOS `.spring(response: 0.38, dampingFraction: 0.64)` ↔ Android `spring(0.64f, 340f)`; Piks bubble reveal. */
  bouncy: { dampingRatio: 0.64, stiffness: 340, durationMs: 420 },
  /** Piks fast reveal while scrolling: Android `spring(0.85f, 560f)` ↔ iOS `response 0.22, damping 0.85`. */
  fast: { dampingRatio: 0.85, stiffness: 560, durationMs: 240 },
  /** Film strip tile size: Android `spring(0.78f, 420f)` ↔ iOS `response 0.26, damping 0.78`. */
  strip: { dampingRatio: 0.78, stiffness: 420, durationMs: 260 },
  /** Drag-to-dismiss spring back: iOS `response 0.28, damping 0.85`. */
  settle: { dampingRatio: 0.85, stiffness: 504, durationMs: 280 },
  /** Viewer photo entrance: iOS `response 0.32, damping 0.86`. */
  open: { dampingRatio: 0.86, stiffness: 386, durationMs: 320 },
} as const satisfies Record<string, SpringSpec>;

export type SpringName = keyof typeof NF_SPRINGS;

/** CSS fallbacks for engines without `linear()` easing support. */
export const SPRING_FALLBACK: Record<SpringName, string> = {
  snappy: 'cubic-bezier(0.25, 1, 0.5, 1)',
  bouncy: 'cubic-bezier(0.34, 1.56, 0.64, 1)',
  fast: 'cubic-bezier(0.25, 1, 0.5, 1)',
  strip: 'cubic-bezier(0.3, 1.25, 0.5, 1)',
  settle: 'cubic-bezier(0.25, 1, 0.5, 1)',
  open: 'cubic-bezier(0.25, 1.1, 0.5, 1)',
};

export const NfMotion = {
  quickMs: 150,
  standardMs: 240,
  easeOut: 'cubic-bezier(0.22, 1, 0.36, 1)',
  /** Material FastOutSlowIn (Piks reveal alpha / exit). */
  fastOutSlowIn: 'cubic-bezier(0.4, 0, 0.2, 1)',
  easeIn: 'cubic-bezier(0.4, 0, 1, 1)',
  tabSlidePx: 24,
  tabOutMs: 120,
  pushMs: 280,
  popMs: 240,
} as const;

/** Piks bubble-grow reveal parameters (BubbleRevealModifier.kt / PiksBubbleRevealModifier). */
export const REVEAL = {
  staggerStepMs: 24,
  maxStaggerIndex: 14,
  fromScale: 0.62,
  alphaMs: 220,
  fastFromScale: 0.86,
  fastFromAlpha: 0.25,
  fastAlphaMs: 120,
  subtleFromScale: 0.96,
  headerOffsetPx: 8,
  exitScale: 0.42,
  exitAlphaMs: 190,
  exitMs: 210,
} as const;

/** Spring position (0 → 1) at `t` seconds for a unit mass released from rest. */
export function springValue(t: number, dampingRatio: number, stiffness: number): number {
  if (t <= 0) return 0;
  const w0 = Math.sqrt(stiffness);
  const z = dampingRatio;
  if (z < 1) {
    const wd = w0 * Math.sqrt(1 - z * z);
    return 1 - Math.exp(-z * w0 * t) * (Math.cos(wd * t) + ((z * w0) / wd) * Math.sin(wd * t));
  }
  if (z === 1) return 1 - Math.exp(-w0 * t) * (1 + w0 * t);
  const r1 = -w0 * (z - Math.sqrt(z * z - 1));
  const r2 = -w0 * (z + Math.sqrt(z * z - 1));
  const c2 = r1 / (r1 - r2);
  const c1 = 1 - c2;
  return 1 - c1 * Math.exp(r1 * t) - c2 * Math.exp(r2 * t);
}

/** `linear(...)` easing that traces the spring over `spec.durationMs`; always starts at 0 and ends exactly at 1. */
export function springEasing(spec: SpringSpec, samples = 40): string {
  const n = Math.max(2, Math.round(samples));
  const points: string[] = [];
  for (let i = 0; i <= n; i++) {
    const v = i === 0 ? 0 : i === n ? 1 : springValue((spec.durationMs / 1000) * (i / n), spec.dampingRatio, spec.stiffness);
    points.push(String(Math.round(v * 10000) / 10000));
  }
  return `linear(${points.join(', ')})`;
}

let linearSupport: boolean | null = null;

function supportsLinearEasing(): boolean {
  if (linearSupport === null) {
    linearSupport = typeof CSS !== 'undefined' && typeof CSS.supports === 'function' && CSS.supports('transition-timing-function', 'linear(0, 1)');
  }
  return linearSupport;
}

const easingCache = new Map<SpringName, string>();

/** Easing string for WAAPI/CSS: the sampled spring where supported, a cubic-bezier approximation otherwise. */
export function springEase(name: SpringName): string {
  const cached = easingCache.get(name);
  if (cached) return cached;
  const value = supportsLinearEasing() ? springEasing(NF_SPRINGS[name]) : SPRING_FALLBACK[name];
  easingCache.set(name, value);
  return value;
}

/** Publishes `--nf-ease-<name>` / `--nf-dur-<name>` so CSS transitions share the same springs. */
export function installMotionTokens(root: HTMLElement = document.documentElement): void {
  for (const name of Object.keys(NF_SPRINGS) as SpringName[]) {
    root.style.setProperty(`--nf-ease-${name}`, springEase(name));
    root.style.setProperty(`--nf-dur-${name}`, `${NF_SPRINGS[name].durationMs}ms`);
  }
}

export function prefersReducedMotion(): boolean {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

/** Piks stagger: `index * 24 ms` for indexes 1…14; index 0 or anything past 14 starts immediately. */
export function revealDelayMs(staggerIndex: number): number {
  return staggerIndex >= 1 && staggerIndex <= REVEAL.maxStaggerIndex ? staggerIndex * REVEAL.staggerStepMs : 0;
}

/**
 * Stagger index for each entry of a reveal batch: the rank of its list position among the entries that
 * became visible together. Entries sharing a position (a group header and its first card) share a rank.
 */
export function assignStaggerRanks(orders: number[]): number[] {
  const unique = [...new Set(orders)].sort((a, b) => a - b);
  const rank = new Map(unique.map((o, i) => [o, i]));
  return orders.map(o => rank.get(o) ?? 0);
}

export interface RevealKeyParts {
  tab: string;
  layout: string;
  groupBy: string;
  sortOrder: string;
  quickFilter: string;
  sectionId: string | null;
  tag: string | null;
  search: string;
  userId: string | null;
}

/** Everything that should replay the card reveal. Editor round-trips and sync refreshes are deliberately absent. */
export function revealSignature(p: RevealKeyParts): string {
  return [p.userId ?? '', p.tab, p.layout, p.groupBy, p.sortOrder, p.quickFilter, p.sectionId ?? '', p.tag ?? '', p.search.trim().toLowerCase()].join('\u241F');
}

export interface RevealKeyState {
  signature: string;
  generation: number;
}

/** Bumps the generation whenever the signature changes, so A → B → A still replays the reveal. */
export function nextRevealKey(prev: RevealKeyState | null, signature: string): RevealKeyState {
  if (!prev) return { signature, generation: 0 };
  if (prev.signature === signature) return prev;
  return { signature, generation: prev.generation + 1 };
}
