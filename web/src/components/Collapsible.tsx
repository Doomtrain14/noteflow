import { useEffect, useRef, useState, type ReactNode } from 'react';

interface CollapsibleProps {
  open: boolean;
  /** Adds a slight upward slide while closing (collapsing header rows). */
  slide?: boolean;
  id?: string;
  children: ReactNode;
}

/** Height-animated container (grid rows 0fr ↔ 1fr) that only clips its content while moving or closed. */
export function Collapsible({ open, slide = false, id, children }: CollapsibleProps) {
  const [animating, setAnimating] = useState(false);
  const prevOpen = useRef(open);

  useEffect(() => {
    if (prevOpen.current === open) return;
    prevOpen.current = open;
    setAnimating(true);
    const t = window.setTimeout(() => setAnimating(false), 450);
    return () => window.clearTimeout(t);
  }, [open]);

  return (
    <div
      id={id}
      className="nf-collapse"
      data-open={open}
      data-animating={animating}
      data-slide={slide}
      aria-hidden={!open}
      onTransitionEnd={e => {
        if (e.target === e.currentTarget && e.propertyName === 'grid-template-rows') setAnimating(false);
      }}
    >
      <div className="nf-collapse-inner">{children}</div>
    </div>
  );
}
