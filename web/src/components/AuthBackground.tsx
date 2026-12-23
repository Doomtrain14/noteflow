import type { CSSProperties } from 'react';

// Half-periods (alternate direction) so each axis completes a full swing in 18–30 s.
const BLOBS = [
  { color: '#448AFF', left: '-22vmax', top: '-26vmax', x: 12, y: 9, delay: -4 },
  { color: '#0D9488', left: '42vw', top: '30vh', x: 15, y: 11, delay: -9 },
  { color: '#F43F5E', left: '-14vmax', top: '58vh', x: 10, y: 13.5, delay: -2 },
];

const SILHOUETTES = [
  { left: 6, rise: 34, offset: 0.1, sway: 5.2, lines: [100, 78, 52], staticY: 72 },
  { left: 19, rise: 28, offset: 0.62, sway: 4.4, lines: [100, 60], staticY: 18 },
  { left: 33, rise: 38, offset: 0.35, sway: 6.1, lines: [100, 84, 46], staticY: 86 },
  { left: 52, rise: 31, offset: 0.82, sway: 4.8, lines: [100, 70], staticY: 8 },
  { left: 66, rise: 26, offset: 0.48, sway: 5.6, lines: [100, 88, 58], staticY: 60 },
  { left: 79, rise: 36, offset: 0.2, sway: 4.2, lines: [100, 64], staticY: 32 },
  { left: 91, rise: 30, offset: 0.7, sway: 5.9, lines: [100, 80, 40], staticY: 80 },
];

/** Ambient sign-in backdrop: drifting aurora blobs + note silhouettes floating upward. Static under reduced motion. */
export function AuthBackground() {
  return (
    <div aria-hidden="true" className="nf-aurora">
      {BLOBS.map((b, i) => (
        <div
          key={i}
          className="nf-aurora-x"
          style={
            {
              left: b.left,
              top: b.top,
              '--period-x': `${b.x}s`,
              animationDelay: `${b.delay}s`,
            } as CSSProperties
          }
        >
          <div className="nf-aurora-y" style={{ '--period-y': `${b.y}s`, animationDelay: `${b.delay * 1.7}s` } as CSSProperties}>
            <div className="nf-aurora-blob" style={{ background: `radial-gradient(circle at center, ${b.color} 0%, transparent 66%)` }} />
          </div>
        </div>
      ))}
      {SILHOUETTES.map((s, i) => (
        <div
          key={i}
          className="nf-silhouette"
          style={
            {
              left: `calc(${s.left}% - 22px)`,
              transform: `translateY(${s.staticY}vh)`,
              '--rise': `${s.rise}s`,
              animationDelay: `${-s.offset * s.rise}s`,
            } as CSSProperties
          }
        >
          <div style={{ '--sway': `${s.sway}s`, animationDelay: `${-i * 0.9}s` } as CSSProperties}>
            {s.lines.map((w, li) => (
              <span key={li} style={{ width: `${w}%` }} />
            ))}
          </div>
        </div>
      ))}
    </div>
  );
}
