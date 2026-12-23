import { NfMotion, prefersReducedMotion } from './motion';

/**
 * Leaves a static copy of `el` on top of the page and fades it out, so the live element can switch to new
 * content (and animate in) immediately — an outgoing cross-fade without keeping the old React tree mounted.
 */
export function fadeOutSnapshot(el: HTMLElement, durationMs: number = NfMotion.tabOutMs): void {
  if (prefersReducedMotion() || typeof el.animate !== 'function') return;
  const rect = el.getBoundingClientRect();
  if (rect.width === 0 || rect.height === 0) return;
  const clone = el.cloneNode(true) as HTMLElement;
  clone.removeAttribute('id');
  clone.querySelectorAll('[id]').forEach(n => n.removeAttribute('id'));
  clone.style.width = '100%';
  clone.style.height = '100%';
  const holder = document.createElement('div');
  holder.setAttribute('aria-hidden', 'true');
  holder.inert = true;
  Object.assign(holder.style, {
    position: 'fixed',
    left: `${rect.left}px`,
    top: `${rect.top}px`,
    width: `${rect.width}px`,
    height: `${rect.height}px`,
    overflow: 'hidden',
    pointerEvents: 'none',
    zIndex: '35',
  });
  holder.appendChild(clone);
  document.body.appendChild(holder);
  // Scroll offsets are not part of a clone; restore them so the copy matches what was on screen.
  const sources = el.querySelectorAll<HTMLElement>('[data-nf-scroll]');
  const targets = clone.querySelectorAll<HTMLElement>('[data-nf-scroll]');
  sources.forEach((src, i) => {
    if (targets[i]) targets[i].scrollTop = src.scrollTop;
  });
  const anim = holder.animate([{ opacity: 1 }, { opacity: 0 }], { duration: durationMs, easing: NfMotion.easeOut, fill: 'forwards' });
  const remove = () => holder.remove();
  anim.finished.then(remove, remove);
}

export function isWideLayout(): boolean {
  return typeof window !== 'undefined' && window.matchMedia('(min-width: 768px)').matches;
}
