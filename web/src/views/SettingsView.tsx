import { useState, type ReactNode } from 'react';
import { Check, Cloud, CloudOff, KeyRound, Lock, LogOut, Monitor, Moon, Palette, RefreshCw, Server, Sun, Image as ImageIcon } from 'lucide-react';
import { Reveal } from '../components/BubbleReveal';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { ChoiceChips, Switch } from '../components/Controls';
import { ServerPicker } from '../components/ServerPicker';
import { useAuth } from '../context/AuthContext';
import { useNotes } from '../context/NotesContext';
import { useTheme } from '../context/ThemeContext';
import type { ImageCompression, ThemeMode } from '../types';
import { ACCENT_PRESETS } from '../utils/theme';

interface SettingsViewProps {
  onRequestPinSetup: () => void;
}

interface PendingConfirm {
  title: string;
  message: string;
  confirmLabel: string;
  onConfirm: () => void | Promise<void>;
  onCancel?: () => void;
}

function Section({
  icon,
  title,
  subtitle,
  order,
  children,
}: {
  icon: ReactNode;
  title: string;
  subtitle?: string;
  order: number;
  children: ReactNode;
}) {
  return (
    <Reveal as="section" variant="subtle" itemKey={`settings:${title}`} order={order} className="nf-card space-y-4 p-4">
      <div className="flex items-center gap-2.5">
        <span className="nf-tile h-8 w-8">{icon}</span>
        <div>
          <h3 className="text-sm font-bold text-ink">{title}</h3>
          {subtitle && <p className="text-xs text-muted">{subtitle}</p>}
        </div>
      </div>
      {children}
    </Reveal>
  );
}

export function SettingsView({ onRequestPinSetup }: SettingsViewProps) {
  const { user, serverLabel, hasPinCode, removePinCode, autoRelock, setAutoRelock, imageCompression, setImageCompression, logout } = useAuth();
  const { pendingOpsCount, isOffline, syncNow } = useNotes();
  const { themeMode, setThemeMode, accentHex, setAccentHex } = useTheme();

  const [syncMsg, setSyncMsg] = useState('');
  const [syncing, setSyncing] = useState(false);
  const [pendingConfirm, setPendingConfirm] = useState<PendingConfirm | null>(null);

  async function handleSync() {
    setSyncing(true);
    const res = await syncNow();
    setSyncMsg(res.message);
    setSyncing(false);
    window.setTimeout(() => setSyncMsg(''), 3500);
  }

  function confirmServerSwitch(): Promise<boolean> {
    const pending = pendingOpsCount > 0 ? ` ${pendingOpsCount} unsynced change(s) on this device will be discarded.` : '';
    return new Promise(resolve => {
      setPendingConfirm({
        title: 'Switch server?',
        message: `Switching servers signs you out of ${serverLabel}.${pending}`,
        confirmLabel: 'Switch server',
        onConfirm: () => {
          setPendingConfirm(null);
          resolve(true);
        },
        onCancel: () => {
          setPendingConfirm(null);
          resolve(false);
        },
      });
    });
  }

  function requestSignOut() {
    setPendingConfirm({
      title: 'Sign out?',
      message: 'Are you sure you want to sign out of NoteFlow?',
      confirmLabel: 'Sign out',
      onConfirm: () => {
        setPendingConfirm(null);
        logout();
      },
    });
  }

  function requestRemovePin() {
    setPendingConfirm({
      title: 'Remove Vault PIN?',
      message: 'Locked notes will require setting a new PIN before locking again.',
      confirmLabel: 'Remove PIN',
      onConfirm: () => {
        setPendingConfirm(null);
        void removePinCode();
      },
    });
  }

  return (
    <div className="mx-auto max-w-[640px] space-y-3 pb-8">
      <Reveal variant="subtle" itemKey="settings:account" order={0} className="nf-card flex items-center justify-between gap-3 p-4">
        <div className="flex min-w-0 items-center gap-3">
          <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-full bg-accent text-base font-bold text-white">
            {(user?.username || user?.email || 'U').slice(0, 2).toUpperCase()}
          </div>
          <div className="min-w-0">
            <p className="truncate text-base font-bold text-ink">{user?.username || 'Account'}</p>
            <p className="truncate text-xs text-muted">{user?.email}</p>
          </div>
        </div>
        <button type="button" onClick={requestSignOut} className="nf-btn nf-btn-danger nf-btn-sm">
          <LogOut className="h-4 w-4" /> Sign out
        </button>
      </Reveal>

      <Section icon={<Palette className="h-4 w-4" />} order={1} title="Appearance" subtitle="Gallery Daylight and One Dark Pro with 9 accents.">
        <ChoiceChips<ThemeMode>
          ariaLabel="Theme"
          value={themeMode}
          onChange={setThemeMode}
          options={[
            { value: 'light', label: 'Light', icon: <Sun className="h-4 w-4" /> },
            { value: 'dark', label: 'Dark', icon: <Moon className="h-4 w-4" /> },
            { value: 'system', label: 'System', icon: <Monitor className="h-4 w-4" /> },
          ]}
        />
        <div>
          <p className="mb-2 text-xs font-semibold text-muted">Accent color</p>
          <div className="grid grid-cols-9 gap-2 sm:flex sm:flex-wrap sm:gap-2.5">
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
                  className="flex aspect-square items-center justify-center rounded-full transition-transform sm:h-9 sm:w-9 duration-200 hover:scale-110 active:scale-95"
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
        order={2}
        title="Note lock & vault PIN"
        subtitle={hasPinCode ? 'Your vault PIN is active and synced across devices.' : 'No vault PIN configured yet.'}
      >
        <div className="flex flex-wrap gap-2">
          <button type="button" onClick={onRequestPinSetup} className="nf-btn nf-btn-secondary nf-btn-sm">
            <KeyRound className="h-4 w-4" /> {hasPinCode ? 'Change PIN' : 'Set PIN'}
          </button>
          {hasPinCode && (
            <button type="button" onClick={requestRemovePin} className="nf-btn nf-btn-danger nf-btn-sm">
              Remove PIN
            </button>
          )}
        </div>
        <div className="border-t pt-3.5" style={{ borderColor: 'var(--border-subtle)' }}>
          <Switch label="Auto-relock vault" description="Lock protected notes when you leave the app." checked={autoRelock} onChange={setAutoRelock} />
        </div>
      </Section>

      <Section icon={<ImageIcon className="h-4 w-4" />} order={3} title="Photo upload quality">
        <ChoiceChips<ImageCompression>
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

      <Section icon={<Server className="h-4 w-4" />} order={4} title="Server & sync" subtitle={`Signed in to ${serverLabel}`}>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <span
            className="nf-chip h-7 px-2.5"
            style={{
              background: isOffline ? 'color-mix(in srgb, var(--warning) 14%, transparent)' : 'color-mix(in srgb, var(--success) 14%, transparent)',
              color: isOffline ? 'var(--warning)' : 'var(--success)',
            }}
          >
            {isOffline ? <CloudOff className="h-3.5 w-3.5" /> : <Cloud className="h-3.5 w-3.5" />}
            {isOffline ? 'Offline' : 'Connected'}
          </span>
          <span className="text-xs text-muted">{pendingOpsCount > 0 ? `${pendingOpsCount} change(s) waiting to sync` : 'All changes synced'}</span>
        </div>
        <ServerPicker confirmSwitch={confirmServerSwitch} />
        <button type="button" disabled={syncing} onClick={() => void handleSync()} className="nf-btn nf-btn-primary w-full">
          <RefreshCw className={`h-4 w-4 ${syncing ? 'animate-spin' : ''}`} />
          Sync now
        </button>
        {syncMsg && (
          <p role="status" className="nf-view-in text-center text-xs font-medium text-muted">
            {syncMsg}
          </p>
        )}
      </Section>

      <p className="text-center text-xs text-muted">NoteFlow v{__APP_VERSION__}</p>

      {pendingConfirm && (
        <ConfirmDialog
          title={pendingConfirm.title}
          message={pendingConfirm.message}
          confirmLabel={pendingConfirm.confirmLabel}
          onConfirm={pendingConfirm.onConfirm}
          onCancel={() => {
            if (pendingConfirm.onCancel) pendingConfirm.onCancel();
            else setPendingConfirm(null);
          }}
        />
      )}
    </div>
  );
}
