import { createContext, useContext, useEffect, useLayoutEffect, useState, type ReactNode } from 'react';
import { flushSync } from 'react-dom';
import type { ThemeMode } from '../types';
import { prefersReducedMotion } from '../utils/motion';
import { DEFAULT_ACCENT } from '../utils/theme';

interface ThemeCtx {
  themeMode: ThemeMode;
  resolvedDark: boolean;
  accentHex: string;
  setThemeMode: (mode: ThemeMode) => void;
  setAccentHex: (hex: string) => void;
}

const ThemeContext = createContext<ThemeCtx | null>(null);
const THEME_KEY = 'nf_theme_mode';
const ACCENT_KEY = 'nf_accent_hex';

function readThemeMode(): ThemeMode {
  try {
    const v = localStorage.getItem(THEME_KEY);
    if (v === 'light' || v === 'dark' || v === 'system') return v;
  } catch {
    // ignore
  }
  return 'light'; // Fresh-install default matches Sanka
}

function readAccentHex(): string {
  try {
    const v = localStorage.getItem(ACCENT_KEY);
    if (v && /^#[0-9a-fA-F]{6}$/.test(v)) return v;
  } catch {
    // ignore
  }
  return DEFAULT_ACCENT;
}

type ViewTransitionDocument = Document & { startViewTransition?: (update: () => void) => unknown };

/** Theme / accent switches cross-fade (~200 ms) instead of snapping. */
function fadeColors(update: () => void) {
  if (typeof document === 'undefined' || prefersReducedMotion()) {
    update();
    return;
  }
  const doc = document as ViewTransitionDocument;
  if (typeof doc.startViewTransition === 'function') {
    doc.startViewTransition(() => flushSync(update));
    return;
  }
  const root = document.documentElement;
  root.classList.add('nf-color-fade');
  update();
  window.setTimeout(() => root.classList.remove('nf-color-fade'), 260);
}

export function ThemeProvider({ children }: { children: ReactNode }) {
  const [themeMode, setThemeModeState] = useState<ThemeMode>(readThemeMode);
  const [accentHex, setAccentHexState] = useState<string>(readAccentHex);
  const [systemDark, setSystemDark] = useState<boolean>(
    () => typeof window !== 'undefined' && window.matchMedia('(prefers-color-scheme: dark)').matches
  );

  useEffect(() => {
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const handler = (e: MediaQueryListEvent) => setSystemDark(e.matches);
    mq.addEventListener('change', handler);
    return () => mq.removeEventListener('change', handler);
  }, []);

  const resolvedDark = themeMode === 'dark' || (themeMode === 'system' && systemDark);

  useLayoutEffect(() => {
    document.documentElement.setAttribute('data-theme', resolvedDark ? 'dark' : 'light');
    document.documentElement.style.setProperty('--accent', accentHex);
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', resolvedDark ? '#282C34' : '#F6F7F9');
  }, [resolvedDark, accentHex]);

  function setThemeMode(mode: ThemeMode) {
    if (mode !== themeMode) fadeColors(() => setThemeModeState(mode));
    try {
      localStorage.setItem(THEME_KEY, mode);
    } catch {
      // ignore
    }
  }

  function setAccentHex(hex: string) {
    if (hex !== accentHex) fadeColors(() => setAccentHexState(hex));
    try {
      localStorage.setItem(ACCENT_KEY, hex);
    } catch {
      // ignore
    }
  }

  return (
    <ThemeContext.Provider value={{ themeMode, resolvedDark, accentHex, setThemeMode, setAccentHex }}>
      {children}
    </ThemeContext.Provider>
  );
}

export function useTheme() {
  const ctx = useContext(ThemeContext);
  if (!ctx) throw new Error('useTheme must be inside ThemeProvider');
  return ctx;
}
