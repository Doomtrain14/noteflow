import { useState, type FormEvent } from 'react';
import { CheckCircle2, ChevronDown, Eye, EyeOff, Loader2, Moon, Server, Sun } from 'lucide-react';
import { Segmented } from '../components/Controls';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';

export function AuthScreen() {
  const { serverUrl, setServerUrl, login, register } = useAuth();
  const { resolvedDark, setThemeMode } = useTheme();

  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [identifier, setIdentifier] = useState('');
  const [username, setUsername] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPass, setShowPass] = useState(false);
  const [editingServer, setEditingServer] = useState(false);
  const [serverDraft, setServerDraft] = useState(serverUrl);
  const [serverStatus, setServerStatus] = useState<{ ok: boolean; message: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function handleSaveServer(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      const res = await setServerUrl(serverDraft);
      setServerStatus(res);
      if (res.ok) setEditingServer(false);
    } finally {
      setBusy(false);
    }
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      if (mode === 'login') await login(identifier, password);
      else await register(username, email, password);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Authentication failed.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="relative flex min-h-screen flex-col items-center justify-center overflow-hidden bg-canvas px-4 py-10">
      <div
        aria-hidden="true"
        className="pointer-events-none fixed inset-0"
        style={{
          background:
            'radial-gradient(circle at 18% 14%, color-mix(in srgb, var(--accent) 20%, transparent), transparent 42%), radial-gradient(circle at 84% 82%, rgba(20, 184, 166, 0.16), transparent 46%)',
        }}
      />

      <button
        type="button"
        onClick={() => setThemeMode(resolvedDark ? 'light' : 'dark')}
        aria-label="Toggle theme"
        className="nf-glass nf-icon-btn fixed right-4 top-4 z-10 h-10 w-10 rounded-lg text-ink"
      >
        {resolvedDark ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
      </button>

      <div className="nf-glass nf-sheen nf-rise-in relative z-10 w-full max-w-[400px] rounded-xl p-7">
        <div className="flex flex-col items-center text-center">
          <img src="/noteflow-icon.svg" alt="NoteFlow" className="h-[76px] w-[76px] drop-shadow-md" />
          <h1 className="mt-4 text-[26px] font-bold tracking-[-0.03em] text-ink">NoteFlow</h1>
          <p className="mt-1 text-sm text-muted">Fast, private notes synced across iOS, Android &amp; Web.</p>

          <button
            type="button"
            onClick={() => {
              setServerDraft(serverUrl);
              setEditingServer(s => !s);
            }}
            className="nf-chip mt-4 h-7 px-2.5 text-xs transition-colors hover:text-ink"
          >
            <Server className="h-3.5 w-3.5 text-accent" />
            <span className="max-w-[220px] truncate">{serverUrl === '/' ? 'This server (default)' : serverUrl}</span>
            <ChevronDown className="h-3.5 w-3.5 transition-transform" style={{ transform: editingServer ? 'rotate(180deg)' : 'none' }} />
          </button>
        </div>

        {editingServer && (
          <form onSubmit={e => void handleSaveServer(e)} className="nf-view-in mt-4 space-y-2 rounded-lg bg-elevated p-3">
            <label className="block text-xs font-semibold text-muted">PocketBase server URL</label>
            <div className="flex gap-2">
              <input
                type="text"
                value={serverDraft}
                onChange={e => setServerDraft(e.target.value)}
                placeholder="https://notes.yourdomain.com or /"
                className="nf-input h-9 flex-1 bg-surface px-3 text-xs"
              />
              <button type="submit" disabled={busy} className="nf-btn nf-btn-primary h-9 px-3.5 text-xs">
                Save
              </button>
            </div>
            {serverStatus && (
              <p className="flex items-center gap-1 text-xs font-medium" style={{ color: serverStatus.ok ? 'var(--success)' : 'var(--danger)' }}>
                {serverStatus.ok && <CheckCircle2 className="h-3.5 w-3.5" />}
                {serverStatus.message}
              </p>
            )}
          </form>
        )}

        <Segmented
          ariaLabel="Authentication mode"
          className="mt-6"
          value={mode}
          onChange={v => {
            setMode(v);
            setError('');
          }}
          options={[
            { value: 'login', label: 'Sign in' },
            { value: 'register', label: 'Create account' },
          ]}
        />

        <form key={mode} onSubmit={e => void handleSubmit(e)} className="nf-view-in mt-5 space-y-3.5">
          {mode === 'login' ? (
            <div>
              <label className="mb-1 block text-xs font-semibold text-muted">Email or username</label>
              <input
                type="text"
                required
                autoComplete="username"
                value={identifier}
                onChange={e => setIdentifier(e.target.value)}
                placeholder="you@example.com or username"
                className="nf-input h-11 w-full px-3.5 text-sm"
              />
            </div>
          ) : (
            <>
              <div>
                <label className="mb-1 block text-xs font-semibold text-muted">Username</label>
                <input
                  type="text"
                  required
                  value={username}
                  onChange={e => setUsername(e.target.value)}
                  placeholder="yourname"
                  className="nf-input h-11 w-full px-3.5 text-sm"
                />
              </div>
              <div>
                <label className="mb-1 block text-xs font-semibold text-muted">Email</label>
                <input
                  type="email"
                  required
                  autoComplete="email"
                  value={email}
                  onChange={e => setEmail(e.target.value)}
                  placeholder="you@example.com"
                  className="nf-input h-11 w-full px-3.5 text-sm"
                />
              </div>
            </>
          )}

          <div>
            <label className="mb-1 block text-xs font-semibold text-muted">Password</label>
            <div className="relative">
              <input
                type={showPass ? 'text' : 'password'}
                required
                minLength={8}
                autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
                value={password}
                onChange={e => setPassword(e.target.value)}
                placeholder="••••••••"
                className="nf-input h-11 w-full pl-3.5 pr-11 text-sm"
              />
              <button
                type="button"
                onClick={() => setShowPass(s => !s)}
                aria-label={showPass ? 'Hide password' : 'Show password'}
                className="nf-icon-btn absolute right-1.5 top-1/2 h-8 w-8 -translate-y-1/2"
              >
                {showPass ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>
          </div>

          {error && (
            <p
              className="nf-view-in rounded-md px-3 py-2 text-xs font-semibold"
              style={{ background: 'color-mix(in srgb, var(--danger) 12%, transparent)', color: 'var(--danger)' }}
            >
              {error}
            </p>
          )}

          <button type="submit" disabled={busy} className="nf-btn nf-btn-primary mt-1 h-11 w-full text-sm">
            {busy && <Loader2 className="h-4 w-4 animate-spin" />}
            {mode === 'login' ? 'Sign in' : 'Create account'}
          </button>
        </form>

        <p className="mt-5 text-center text-[11.5px] text-muted">NoteFlow v{__APP_VERSION__}</p>
      </div>
    </div>
  );
}
