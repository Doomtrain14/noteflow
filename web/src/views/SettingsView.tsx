import { useState, type FormEvent } from 'react';
import {
  Check,
  Cloud,
  KeyRound,
  Lock,
  LogOut,
  Monitor,
  Moon,
  RefreshCw,
  Server,
  Sun,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useNotes } from '../context/NotesContext';
import { useTheme } from '../context/ThemeContext';
import type { ImageCompression, ThemeMode } from '../types';
import { ACCENT_PRESETS } from '../utils/theme';

interface SettingsViewProps {
  onRequestPinSetup: () => void;
}

export function SettingsView({ onRequestPinSetup }: SettingsViewProps) {
  const {
    user,
    serverUrl,
    setServerUrl,
    hasPinCode,
    removePinCode,
    autoRelock,
    setAutoRelock,
    imageCompression,
    setImageCompression,
    logout,
  } = useAuth();
  const { pendingOpsCount, isOffline, syncNow } = useNotes();
  const { themeMode, setThemeMode, accentHex, setAccentHex } = useTheme();

  const [serverDraft, setServerDraft] = useState(serverUrl);
  const [serverMsg, setServerMsg] = useState<{ ok: boolean; text: string } | null>(null);
  const [syncMsg, setSyncMsg] = useState('');
  const [syncing, setSyncing] = useState(false);

  async function handleServerSave(e: FormEvent) {
    e.preventDefault();
    const res = await setServerUrl(serverDraft);
    setServerMsg({ ok: res.ok, text: res.message });
  }

  async function handleSync() {
    setSyncing(true);
    const res = await syncNow();
    setSyncMsg(res.message);
    setSyncing(false);
    setTimeout(() => setSyncMsg(''), 3000);
  }

  const themeOptions: { id: ThemeMode; label: string; Icon: typeof Sun }[] = [
    { id: 'light', label: 'Light', Icon: Sun },
    { id: 'dark', label: 'Dark', Icon: Moon },
    { id: 'system', label: 'System', Icon: Monitor },
  ];

  const compressionOptions: { value: ImageCompression; label: string }[] = [
    { value: 'none', label: 'Original' },
    { value: '90', label: 'High (90%)' },
    { value: '80', label: 'Balanced (80%)' },
    { value: '70', label: 'Compact (70%)' },
  ];

  return (
    <div className="mx-auto max-w-[640px] space-y-4 pb-8">
      {/* Account Profile Card */}
      <div className="nf-card flex items-center justify-between gap-3 p-4">
        <div className="flex items-center gap-3 min-w-0">
          <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-full bg-accent text-base font-bold text-white">
            {(user?.username || user?.email || 'U').slice(0, 2).toUpperCase()}
          </div>
          <div className="min-w-0">
            <p className="truncate text-base font-bold text-ink">{user?.username || 'Account'}</p>
            <p className="truncate text-xs text-muted">{user?.email}</p>
          </div>
        </div>
        <button
          type="button"
          onClick={logout}
          className="nf-btn-secondary inline-flex items-center gap-1.5 rounded-[12px] px-3.5 py-2 text-xs font-semibold text-[#EA4335]"
        >
          <LogOut className="h-3.5 w-3.5" /> Sign Out
        </button>
      </div>

      {/* Appearance: Sanka Theme + 9 Accent Presets */}
      <section className="nf-card space-y-4 p-4">
        <div>
          <h3 className="text-sm font-bold text-ink">Appearance</h3>
          <p className="text-xs text-muted">Gallery Daylight &amp; One Dark Pro with 9 Sanka accents.</p>
        </div>

        <div className="grid grid-cols-3 gap-2 rounded-[12px] bg-elevated p-1">
          {themeOptions.map(({ id, label, Icon }) => {
            const active = themeMode === id;
            return (
              <button
                key={id}
                type="button"
                onClick={() => setThemeMode(id)}
                className={`flex items-center justify-center gap-1.5 rounded-[9px] py-2 text-xs font-semibold transition-colors ${
                  active ? 'bg-surface text-ink shadow-sm' : 'text-muted hover:text-ink'
                }`}
              >
                <Icon className="h-3.5 w-3.5" />
                {label}
              </button>
            );
          })}
        </div>

        <div>
          <p className="mb-2 text-xs font-semibold text-muted">Accent Color</p>
          <div className="grid grid-cols-9 gap-2">
            {ACCENT_PRESETS.map(preset => {
              const selected = accentHex.toLowerCase() === preset.hex.toLowerCase();
              return (
                <button
                  key={preset.hex}
                  type="button"
                  onClick={() => setAccentHex(preset.hex)}
                  title={preset.name}
                  aria-label={preset.name}
                  className="flex aspect-square items-center justify-center rounded-full transition-transform hover:scale-110"
                  style={{
                    backgroundColor: preset.hex,
                    boxShadow: selected ? `0 0 0 2px var(--bg-surface), 0 0 0 4px ${preset.hex}` : undefined,
                  }}
                >
                  {selected && <Check className="h-3.5 w-3.5 text-white" strokeWidth={3} />}
                </button>
              );
            })}
          </div>
        </div>
      </section>

      {/* Vault & Security */}
      <section className="nf-card space-y-3 p-4">
        <div className="flex items-center gap-2">
          <Lock className="h-4 w-4 text-[#7C3AED]" />
          <h3 className="text-sm font-bold text-ink">Note Lock &amp; Vault PIN</h3>
        </div>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <p className="text-xs text-muted">
            {hasPinCode ? 'Your Vault PIN is active and synced across all devices.' : 'No Vault PIN configured yet.'}
          </p>
          <div className="flex gap-2">
            <button
              type="button"
              onClick={onRequestPinSetup}
              className="nf-btn-secondary inline-flex items-center gap-1.5 rounded-[10px] px-3 py-1.5 text-xs font-semibold"
            >
              <KeyRound className="h-3.5 w-3.5" /> {hasPinCode ? 'Change PIN' : 'Set PIN'}
            </button>
            {hasPinCode && (
              <button
                type="button"
                onClick={() => void removePinCode()}
                className="rounded-[10px] bg-[#EA4335]/12 px-3 py-1.5 text-xs font-semibold text-[#EA4335]"
              >
                Remove
              </button>
            )}
          </div>
        </div>
        <label className="flex items-center justify-between border-t pt-3 text-xs font-medium text-ink" style={{ borderColor: 'var(--border-subtle)' }}>
          <span>Auto-relock vault when leaving app</span>
          <input
            type="checkbox"
            checked={autoRelock}
            onChange={e => setAutoRelock(e.target.checked)}
            className="h-4 w-4 accent-[var(--accent)]"
          />
        </label>
      </section>

      {/* Media Compression */}
      <section className="nf-card space-y-2.5 p-4">
        <h3 className="text-sm font-bold text-ink">Photo Upload Quality</h3>
        <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
          {compressionOptions.map(opt => (
            <button
              key={opt.value}
              type="button"
              onClick={() => setImageCompression(opt.value)}
              className="rounded-[10px] border px-2.5 py-2 text-xs font-semibold transition-colors"
              style={{
                borderColor: imageCompression === opt.value ? 'var(--accent)' : 'var(--border-subtle)',
                backgroundColor: imageCompression === opt.value ? 'var(--accent-soft)' : 'var(--bg-elevated)',
                color: imageCompression === opt.value ? 'var(--accent)' : 'var(--ink)',
              }}
            >
              {opt.label}
            </button>
          ))}
        </div>
      </section>

      {/* Server & Offline Sync */}
      <section className="nf-card space-y-3 p-4">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Server className="h-4 w-4 text-accent" />
            <h3 className="text-sm font-bold text-ink">Server &amp; Offline Sync</h3>
          </div>
          <span
            className="inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-[11px] font-semibold"
            style={{
              backgroundColor: isOffline ? 'rgba(245,158,11,0.14)' : 'rgba(16,185,129,0.14)',
              color: isOffline ? '#F59E0B' : '#10B981',
            }}
          >
            <Cloud className="h-3 w-3" /> {isOffline ? 'Offline' : 'Connected'}
          </span>
        </div>

        <form onSubmit={e => void handleServerSave(e)} className="flex gap-2">
          <input
            type="text"
            value={serverDraft}
            onChange={e => setServerDraft(e.target.value)}
            placeholder="/ or https://notes.yourdomain.com"
            className="nf-input h-10 flex-1 px-3 text-xs"
          />
          <button type="submit" className="nf-btn-secondary rounded-[10px] px-3.5 text-xs font-semibold">
            Update
          </button>
        </form>
        {serverMsg && (
          <p className={`text-xs font-medium ${serverMsg.ok ? 'text-[#10B981]' : 'text-[#EA4335]'}`}>{serverMsg.text}</p>
        )}

        <div className="flex items-center justify-between border-t pt-3" style={{ borderColor: 'var(--border-subtle)' }}>
          <div className="text-xs text-muted">
            {pendingOpsCount > 0 ? `${pendingOpsCount} offline change(s) queued` : 'All changes synced'}
            {syncMsg ? ` · ${syncMsg}` : ''}
          </div>
          <button
            type="button"
            disabled={syncing}
            onClick={() => void handleSync()}
            className="nf-btn-primary inline-flex items-center gap-1.5 rounded-[10px] px-3.5 py-1.5 text-xs font-semibold"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${syncing ? 'animate-spin' : ''}`} />
            Sync Now
          </button>
        </div>
      </section>

      <p className="text-center text-xs text-muted">NoteFlow v{__APP_VERSION__}</p>
    </div>
  );
}
