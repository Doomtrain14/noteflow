import { useEffect, useState } from 'react';
import { Delete, Lock, ShieldCheck, X } from 'lucide-react';

interface PinModalProps {
  mode: 'unlock' | 'setup';
  expectedLength?: number | null;
  title?: string;
  subtitle?: string;
  onSubmit: (pin: string) => Promise<boolean>;
  onClose: () => void;
}

export function PinModal({
  mode,
  expectedLength = 4,
  title,
  subtitle,
  onSubmit,
  onClose,
}: PinModalProps) {
  const [targetLen, setTargetLen] = useState<number>(expectedLength === 6 ? 6 : 4);
  const [pin, setPin] = useState('');
  const [firstPin, setFirstPin] = useState<string | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const activeLen = mode === 'unlock' ? (expectedLength === 6 ? 6 : 4) : targetLen;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
      if (/^[0-9]$/.test(e.key)) handleDigit(e.key);
      if (e.key === 'Backspace') setPin(p => p.slice(0, -1));
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  });

  async function handleDigit(d: string) {
    if (busy || pin.length >= activeLen) return;
    const next = pin + d;
    setPin(next);
    setError('');
    if (next.length === activeLen) {
      if (mode === 'setup' && firstPin === null) {
        setFirstPin(next);
        setPin('');
        return;
      }
      if (mode === 'setup' && firstPin !== null && next !== firstPin) {
        setError('PINs do not match. Try again.');
        setFirstPin(null);
        setPin('');
        return;
      }
      setBusy(true);
      try {
        const ok = await onSubmit(next);
        if (!ok) {
          setError('Incorrect PIN. Please try again.');
          setPin('');
        } else {
          onClose();
        }
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to verify PIN.');
        setPin('');
      } finally {
        setBusy(false);
      }
    }
  }

  const heading =
    title ??
    (mode === 'setup'
      ? firstPin === null
        ? 'Create Vault PIN'
        : 'Confirm Vault PIN'
      : 'Unlock Protected Notes');

  const sub =
    subtitle ??
    (mode === 'setup'
      ? firstPin === null
        ? 'Protect private notes with a 4 or 6-digit PIN synced across devices.'
        : 'Re-enter your PIN to confirm.'
      : `Enter your ${activeLen}-digit PIN to view locked notes.`);

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4 backdrop-blur-sm">
      <div className="nf-glass relative w-full max-w-[360px] rounded-[24px] p-6 text-center">
        <button
          type="button"
          onClick={onClose}
          aria-label="Close"
          className="absolute right-4 top-4 flex h-9 w-9 items-center justify-center rounded-full bg-elevated text-muted hover:text-ink"
        >
          <X className="h-4 w-4" />
        </button>

        <div className="mx-auto mb-3 flex h-12 w-12 items-center justify-center rounded-[16px] text-white shadow-sm bg-accent">
          {mode === 'setup' ? <ShieldCheck className="h-6 w-6" /> : <Lock className="h-6 w-6" />}
        </div>

        <h2 className="text-lg font-bold tracking-[-0.02em] text-ink">{heading}</h2>
        <p className="mt-1 text-[13px] text-muted">{sub}</p>

        {mode === 'setup' && firstPin === null && (
          <div className="mt-3 inline-flex rounded-full bg-elevated p-1 text-xs font-semibold">
            {[4, 6].map(len => (
              <button
                key={len}
                type="button"
                onClick={() => {
                  setTargetLen(len);
                  setPin('');
                }}
                className={`rounded-full px-3.5 py-1 transition-colors ${
                  targetLen === len ? 'bg-accent text-white' : 'text-muted hover:text-ink'
                }`}
              >
                {len}-digit
              </button>
            ))}
          </div>
        )}

        <div className="my-5 flex justify-center gap-3">
          {Array.from({ length: activeLen }).map((_, i) => (
            <span
              key={i}
              className="h-3.5 w-3.5 rounded-full transition-all duration-150"
              style={{
                backgroundColor: i < pin.length ? 'var(--accent)' : 'var(--bg-elevated)',
                border: `1.5px solid ${i < pin.length ? 'var(--accent)' : 'var(--border-strong)'}`,
                transform: i < pin.length ? 'scale(1.15)' : 'scale(1)',
              }}
            />
          ))}
        </div>

        {error && <p className="mb-3 text-xs font-semibold text-[#EA4335]">{error}</p>}

        <div className="grid grid-cols-3 gap-2.5">
          {['1', '2', '3', '4', '5', '6', '7', '8', '9'].map(d => (
            <button
              key={d}
              type="button"
              disabled={busy}
              onClick={() => void handleDigit(d)}
              className="flex h-13 items-center justify-center rounded-[14px] bg-elevated py-3 text-lg font-semibold text-ink transition-transform active:scale-95 hover:brightness-95"
            >
              {d}
            </button>
          ))}
          <div />
          <button
            type="button"
            disabled={busy}
            onClick={() => void handleDigit('0')}
            className="flex h-13 items-center justify-center rounded-[14px] bg-elevated py-3 text-lg font-semibold text-ink transition-transform active:scale-95 hover:brightness-95"
          >
            0
          </button>
          <button
            type="button"
            disabled={busy || pin.length === 0}
            onClick={() => setPin(p => p.slice(0, -1))}
            aria-label="Backspace"
            className="flex h-13 items-center justify-center rounded-[14px] bg-elevated py-3 text-muted transition-transform active:scale-95 disabled:opacity-40"
          >
            <Delete className="h-5 w-5" />
          </button>
        </div>
      </div>
    </div>
  );
}
