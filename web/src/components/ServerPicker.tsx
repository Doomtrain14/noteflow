import { useEffect, useRef, useState, type FormEvent } from 'react';
import { CheckCircle2, Cloud, Loader2, Server, XCircle } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { checkServerHealth } from '../lib/pocketbase';
import {
  CLOUD_LABEL,
  SELF_HOSTED_PLACEHOLDER,
  customServerConfig,
  effectiveServerUrl,
  serverDisplayLabel,
  type ServerMode,
} from '../lib/serverConfig';
import { Select } from './Controls';
import { Collapsible } from './Collapsible';

export interface ServerDraft {
  choice: ServerMode;
  url: string;
}

interface ServerPickerProps {
  /** Asked before switching away from the current server (e.g. pending offline changes); return false to cancel. */
  confirmSwitch?: () => boolean | Promise<boolean>;
  onDraftChange?: (draft: ServerDraft) => void;
}

/** "NoteFlow Cloud" vs self-hosted dropdown with an animated URL field + health-checked Connect. */
export function ServerPicker({ confirmSwitch, onDraftChange }: ServerPickerProps) {
  const { serverConfig, applyServerConfig } = useAuth();
  const [choice, setChoice] = useState<ServerMode>(serverConfig.mode);
  const [draft, setDraft] = useState(serverConfig.customUrl);
  const [status, setStatus] = useState<{ ok: boolean; message: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);
  const onDraftChangeRef = useRef(onDraftChange);
  onDraftChangeRef.current = onDraftChange;

  useEffect(() => {
    onDraftChangeRef.current?.({ choice, url: draft });
  }, [choice, draft]);

  async function choose(next: ServerMode) {
    setStatus(null);
    if (next === 'custom') {
      setChoice('custom');
      window.setTimeout(() => inputRef.current?.focus(), 120);
      return;
    }
    if (serverConfig.mode !== 'cloud' && confirmSwitch && !(await confirmSwitch())) return;
    setChoice('cloud');
    if (serverConfig.mode !== 'cloud') applyServerConfig({ mode: 'cloud', customUrl: serverConfig.customUrl });
  }

  async function connect(e: FormEvent) {
    e.preventDefault();
    if (!draft.trim()) {
      setStatus({ ok: false, message: 'Enter the address of your NoteFlow server.' });
      return;
    }
    const next = customServerConfig(draft);
    setBusy(true);
    const result = await checkServerHealth(effectiveServerUrl(next), serverDisplayLabel(next));
    setBusy(false);
    setStatus(result);
    if (!result.ok) return;
    const changed = effectiveServerUrl(next) !== effectiveServerUrl(serverConfig);
    if (changed && confirmSwitch && !(await confirmSwitch())) return;
    const saved = applyServerConfig(next);
    if (saved.mode === 'cloud') {
      setChoice('cloud');
      setDraft('');
    } else {
      setDraft(saved.customUrl);
    }
  }

  return (
    <div>
      <Select<ServerMode>
        ariaLabel="Server"
        size="lg"
        fullWidth
        value={choice}
        onChange={v => void choose(v)}
        options={[
          { value: 'cloud', label: CLOUD_LABEL, icon: <Cloud className="h-4 w-4 text-accent" /> },
          { value: 'custom', label: 'Use self-hosted', icon: <Server className="h-4 w-4 text-accent" /> },
        ]}
      />
      <Collapsible open={choice === 'custom'} slide>
        <form onSubmit={e => void connect(e)} className="flex gap-2 pt-2">
          <input
            ref={inputRef}
            type="text"
            inputMode="url"
            autoCapitalize="none"
            autoCorrect="off"
            spellCheck={false}
            aria-label="Self-hosted server URL"
            value={draft}
            onChange={e => {
              setDraft(e.target.value);
              setStatus(null);
            }}
            placeholder={SELF_HOSTED_PLACEHOLDER}
            className="nf-input h-11 min-w-0 flex-1 px-3 text-sm"
          />
          <button type="submit" disabled={busy} className="nf-btn nf-btn-secondary shrink-0">
            {busy && <Loader2 className="h-4 w-4 animate-spin" />}
            Connect
          </button>
        </form>
      </Collapsible>
      {status && (
        <p
          role="status"
          className="nf-view-in mt-2 flex items-center gap-1.5 text-xs font-semibold"
          style={{ color: status.ok ? 'var(--success)' : 'var(--danger)' }}
        >
          {status.ok ? <CheckCircle2 className="h-3.5 w-3.5 shrink-0" /> : <XCircle className="h-3.5 w-3.5 shrink-0" />}
          {status.message}
        </p>
      )}
    </div>
  );
}
