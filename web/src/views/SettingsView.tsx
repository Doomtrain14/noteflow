import { useState, type FormEvent, type ReactNode } from 'react';
import { Check, Cloud, CloudOff, KeyRound, Lock, LogOut, Monitor, Moon, Palette, RefreshCw, Server, Sun, Image as ImageIcon } from 'lucide-react';
import { Segmented, Switch } from '../components/Controls';
import { useAuth } from '../context/AuthContext';
import { useNotes } from '../context/NotesContext';
import { useTheme } from '../context/ThemeContext';
import type { ImageCompression, ThemeMode } from '../types';
import { ACCENT_PRESETS } from '../utils/theme';

interface SettingsViewProps {
  onRequestPinSetup: () => void;
}

function Section({ icon, title, subtitle, children }: { icon: ReactNode; title: string; subtitle?: string; children: ReactNode }) {
  return (
    <section className="nf-card nf-view-in space-y-3.5 p-4">
      <div className="flex items-center gap-2.5">
        <span className="nf-tile h-8 w-8">{icon}</span>
        <div>
          <h3 className="text-sm font-bold text-ink">{title}</h3>
          {subtitle && <p className="text-xs text-muted">{subtitle}</p>}
        </div>
      </div>
      {children}
    </section>
  );
}

export function SettingsView({ onRequestPinSetup }: SettingsViewProps) {
  const { user, serverUrl, setServerUrl, hasPinCode, removePinCode, autoRelock, setAutoRelock, imageCompression, setImageCompression, logout } =
    useAuth();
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
    window.setTimeout(() => setSyncMsg(''), 3000);
  }

  return (
    <div className="mx-auto max-w-[640px] space-y-3 pb-8">
      <div className="nf-card nf-view-in flex items-center justify-between gap-3 p-4">
        <div className="flex min-w-0 items-center gap-3">
          <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-lg bg-accent text-base font-bold text-white">
            {(user?.username || user?.email || 'U').slice(0, 2).toUpperCase()}
          </div>
          <div className="min-w-0">
            <p className="truncate text-base font-bold text-ink">{user?.username || 'Account'}</p>
            <p className="truncate text-xs text-muted">{user?.email}</p>
          </div>
        </div>
        <button type="button" onClick={logout} className="nf-btn nf-btn-danger h-9 px-3 text-xs">
          <LogOut className="h-3.5 w-3.5" /> Sign out
        </button>
      </div>

      <Section icon={<Palette className="h-4 w-4" />} title="Appearance" subtitle="Gallery Daylight and One Dark Pro with 9 accents.">
        <Segmented<ThemeMode>
          ariaLabel="Theme"
          value={themeMode}
          onChange={setThemeMode}
          options={[
            { value: 'light', label: 'Light', icon: <Sun className="h-3.5 w-3.5" /> },
            { value: 'dark', label: 'Dark', icon: <Moon className="h-3.5 w-3.5" /> },
            { value: 'system', label: 'System', icon: <Monitor className="h-3.5 w-3.5" /> },
          ]}
        />
        <div>
          <p className="mb-2 text-xs font-semibold text-muted">Accent color</p>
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
                  aria-pressed={selected}
                  className="flex aspect-square items-center justify-center rounded-md transition-transform duration-200 hover:scale-110 active:scale-95"
                  style={{
                    backgroundColor: preset.hex,
                    boxShadow: selected ? `0 0 0 2px var(--bg-surface), 0 0 0 4px ${preset.hex}` : 'inset 0 0 0 1px rgba(0,0,0,0.08)',
                  }}
                >
                  {selected && <Check className="nf-rise-in h-3.5 w-3.5 text-white" strokeWidth={3} />}
                </button>
              );
            })}
          </div>
        </div>
      </Section>

      <Section
        icon={<Lock className="h-4 w-4" />}
        title="Note lock & vault PIN"
        subtitle={hasPinCode ? 'Your vault PIN is active and synced across devices.' : 'No vault PIN configured yet.'}
      >
        <div className="flex gap-2">
          <button type="button" onClick={onRequestPinSetup} className="nf-btn nf-btn-secondary h-9 px-3 text-xs">
            <KeyRound className="h-3.5 w-3.5" /> {hasPinCode ? 'Change PIN' : 'Set PIN'}
          </button>
          {hasPinCode && (
            <button type="button" onClick={() => void removePinCode()} className="nf-btn nf-btn-danger h-9 px-3 text-xs">
              Remove PIN
            </button>
          )}
        </div>
        <div className="border-t pt-3" style={{ borderColor: 'var(--border-subtle)' }}>
          <Switch label="Auto-relock vault" description="Lock protected notes when you leave the app." checked={autoRelock} onChange={setAutoRelock} />
        </div>
      </Section>

      <Section icon={<ImageIcon className="h-4 w-4" />} title="Photo upload quality">
        <Segmented<ImageCompression>
          ariaLabel="Photo upload quality"
          value={imageCompression}
          onChange={setImageCompression}
          options={[
            { value: 'none', label: 'Original' },
            { value: '90', label: 'High' },
            { value: '80', label: 'Balanced' },
            { value: '70', label: 'Compact' },
          ]}
        />
      </Section>

      <Section icon={<Server className="h-4 w-4" />} title="Server & offline sync">
        <div className="flex items-center justify-between">
          <span
            className="nf-chip"
            style={{
              background: isOffline ? 'color-mix(in srgb, var(--warning) 14%, transparent)' : 'color-mix(in srgb, var(--success) 14%, transparent)',
              color: isOffline ? 'var(--warning)' : 'var(--success)',
            }}
          >
            {isOffline ? <CloudOff className="h-3 w-3" /> : <Cloud className="h-3 w-3" />}
            {isOffline ? 'Offline' : 'Connected'}
          </span>
          <span className="text-xs text-muted">
            {pendingOpsCount > 0 ? `${pendingOpsCount} change(s) queued` : 'All changes synced'}
            {syncMsg ? ` · ${syncMsg}` : ''}
          </span>
        </div>
        <form onSubmit={e => void handleServerSave(e)} className="flex gap-2">
          <input
            type="text"
            value={serverDraft}
            onChange={e => setServerDraft(e.target.value)}
            placeholder="/ or https://notes.yourdomain.com"
            className="nf-input h-9 flex-1 px-3 text-xs"
          />
          <button type="submit" className="nf-btn nf-btn-secondary h-9 px-3.5 text-xs">
            Update
          </button>
        </form>
        {serverMsg && (
          <p className="text-xs font-medium" style={{ color: serverMsg.ok ? 'var(--success)' : 'var(--danger)' }}>
            {serverMsg.text}
          </p>
        )}
        <button type="button" disabled={syncing} onClick={() => void handleSync()} className="nf-btn nf-btn-primary h-9 w-full text-xs">
          <RefreshCw className={`h-3.5 w-3.5 ${syncing ? 'animate-spin' : ''}`} />
          Sync now
        </button>
      </Section>

      <p className="text-center text-xs text-muted">NoteFlow v{__APP_VERSION__}</p>
    </div>
  );
}
