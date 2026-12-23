import { useEffect, useRef, useState } from 'react';
import { Delete, Lock, ShieldCheck, X } from 'lucide-react';
import { ChoiceChips } from './Controls';
import { prefersReducedMotion } from '../utils/motion';

interface PinModalProps {
  mode: 'unlock' | 'setup';
  expectedLength?: number | null;
  title?: string;
  subtitle?: string;
  onSubmit: (pin: string) => Promise<boolean>;
  onClose: () => void;
}

export function PinModal({ mode, expectedLength = 4, title, subtitle, onSubmit, onClose }: PinModalProps) {
  const [targetLen, setTargetLen] = useState<'4' | '6'>(expectedLength === 6 ? '6' : '4');
  const [pin, setPin] = useState('');
  const [firstPin, setFirstPin] = useState<string | null>(null);
  const [error, setError] = useState('');
  const [shake, setShake] = useState(0);
  const [busy, setBusy] = useState(false);
  const [closing, setClosing] = useState(false);
  const closingRef = useRef(false);

  const activeLen = mode === 'unlock' ? (expectedLength === 6 ? 6 : 4) : Number(targetLen);

  /** Scrim fades and the dialog scales back to 0.94 before the parent unmounts it. */
  function requestClose() {
    if (closingRef.current) return;
    closingRef.current = true;
    if (prefersReducedMotion()) {
      onClose();
      return;
    }
    setClosing(true);
    window.setTimeout(onClose, 160);
  }

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') requestClose();
      if (/^[0-9]$/.test(e.key)) void handleDigit(e.key);
      if (e.key === 'Backspace') setPin(p => p.slice(0, -1));
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  });

  function fail(message: string) {
    setError(message);
    setShake(s => s + 1);
    setPin('');
  }

  async function handleDigit(d: string) {
    if (busy || pin.length >= activeLen) return;
    const next = pin + d;
    setPin(next);
    setError('');
    if (next.length !== activeLen) return;
    if (mode === 'setup' && firstPin === null) {
      setFirstPin(next);
      setPin('');
      return;
    }
    if (mode === 'setup' && firstPin !== next) {
      setFirstPin(null);
      fail('PINs do not match. Try again.');
      return;
    }
    setBusy(true);
    try {
      const ok = await onSubmit(next);
      if (ok) requestClose();
      else fail('Incorrect PIN. Please try again.');
    } catch (err) {
      fail(err instanceof Error ? err.message : 'Failed to verify PIN.');
    } finally {
      setBusy(false);
    }
  }

  const heading =
    title ?? (mode === 'setup' ? (firstPin === null ? 'Create Vault PIN' : 'Confirm Vault PIN') : 'Unlock Protected Notes');
  const sub =
    subtitle ??
    (mode === 'setup'
      ? firstPin === null
        ? 'Protect private notes with a PIN synced across devices.'
        : 'Re-enter your PIN to confirm.'
      : `Enter your ${activeLen}-digit PIN to view locked notes.`);

  return (
    <div
      className={`fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4 backdrop-blur-[3px] ${closing ? 'nf-scrim-out pointer-events-none' : 'nf-scrim-in'}`}
      onMouseDown={e => {
        if (e.target === e.currentTarget) requestClose();
      }}
    >
      <div className={`nf-dialog w-full max-w-[340px] rounded-[20px] p-6 text-center ${closing ? 'nf-dialog-out' : 'nf-dialog-in'}`}>
        <button type="button" onClick={requestClose} aria-label="Close" className="nf-icon-btn absolute right-3 top-3">
          <X className="h-4 w-4" />
        </button>

        <div className="nf-tile mx-auto mb-3 h-12 w-12 rounded-lg" style={{ background: 'var(--vault)', color: '#fff' }}>
          {mode === 'setup' ? <ShieldCheck className="h-6 w-6" /> : <Lock className="h-6 w-6" />}
        </div>

        <h2 className="text-lg font-bold tracking-[-0.02em] text-ink">{heading}</h2>
        <p className="mt-1 text-[13px] text-muted">{sub}</p>

        {mode === 'setup' && firstPin === null && (
          <ChoiceChips
            ariaLabel="PIN length"
            className="mt-4 justify-center"
            value={targetLen}
            onChange={v => {
              setTargetLen(v);
              setPin('');
            }}
            options={[
              { value: '4', label: '4-digit' },
              { value: '6', label: '6-digit' },
            ]}
          />
        )}

        <div
          key={shake}
          className="my-5 flex justify-center gap-3"
          style={shake ? { animation: 'nf-shake 380ms var(--ease-out)' } : undefined}
        >
          {Array.from({ length: activeLen }).map((_, i) => {
            const filled = i < pin.length;
            return (
              <span
                key={i}
                className="h-3.5 w-3.5 rounded-xs transition-all duration-200"
                style={{
                  backgroundColor: filled ? 'var(--accent)' : 'var(--bg-elevated)',
                  border: `1.5px solid ${filled ? 'var(--accent)' : 'var(--border-strong)'}`,
                  transform: filled ? 'scale(1.15) rotate(45deg)' : 'scale(1)',
                }}
              />
            );
          })}
        </div>

        <p className="mb-3 h-4 text-xs font-semibold" style={{ color: 'var(--danger)' }}>
          {error}
        </p>

        <div className="grid grid-cols-3 gap-2">
          {['1', '2', '3', '4', '5', '6', '7', '8', '9'].map(d => (
            <button
              key={d}
              type="button"
              disabled={busy}
              onClick={() => void handleDigit(d)}
              className="nf-btn nf-btn-secondary h-12 text-lg font-semibold"
            >
              {d}
            </button>
          ))}
          <div />
          <button
            type="button"
            disabled={busy}
            onClick={() => void handleDigit('0')}
            className="nf-btn nf-btn-secondary h-12 text-lg font-semibold"
          >
            0
          </button>
          <button
            type="button"
            disabled={busy || pin.length === 0}
            onClick={() => setPin(p => p.slice(0, -1))}
            aria-label="Backspace"
            className="nf-btn nf-btn-secondary h-12 text-muted"
          >
            <Delete className="h-5 w-5" />
          </button>
        </div>
      </div>
      <style>{`@keyframes nf-shake{0%,100%{transform:translateX(0)}20%{transform:translateX(-8px)}40%{transform:translateX(7px)}60%{transform:translateX(-5px)}80%{transform:translateX(3px)}}`}</style>
    </div>
  );
}
