import { useState, type FormEvent } from 'react';
import { CheckCircle2, Eye, EyeOff, Loader2, Moon, Server, Sun } from 'lucide-react';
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
      if (mode === 'login') {
        await login(identifier, password);
      } else {
        await register(username, email, password);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Authentication failed.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="relative flex min-h-screen flex-col items-center justify-center overflow-hidden bg-canvas px-4 py-10">
      {/* Subtle Sanka-style ambient accent glow */}
      <div
        aria-hidden="true"
        className="pointer-events-none fixed inset-0 opacity-60"
        style={{
          background:
            'radial-gradient(circle at 20% 18%, color-mix(in srgb, var(--accent) 18%, transparent), transparent 45%), radial-gradient(circle at 82% 78%, rgba(13, 148, 136, 0.14), transparent 48%)',
        }}
      />

      <button
        type="button"
        onClick={() => setThemeMode(resolvedDark ? 'light' : 'dark')}
        aria-label="Toggle theme"
        className="nf-glass fixed right-4 top-4 z-10 flex h-10 w-10 items-center justify-center rounded-full text-ink"
      >
        {resolvedDark ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
      </button>

      <div className="nf-glass relative z-10 w-full max-w-[420px] rounded-[28px] p-7 sm:p-8">
        <div className="flex flex-col items-center text-center">
          <img
            src="/noteflow-icon.svg"
            alt="NoteFlow"
            className="h-[80px] w-[80px] rounded-[22px] shadow-md"
          />
          <h1 className="mt-4 text-[26px] font-bold tracking-[-0.03em] text-ink">NoteFlow</h1>
          <p className="mt-1 text-sm text-muted">Fast, private notes synced across iOS, Android &amp; Web.</p>

          {/* Interactive server pill (Sanka pattern) */}
          <button
            type="button"
            onClick={() => {
              setServerDraft(serverUrl);
              setEditingServer(s => !s);
            }}
            className="mt-3.5 inline-flex items-center gap-1.5 rounded-full bg-elevated px-3.5 py-1.5 text-xs font-semibold text-muted hover:text-ink"
          >
            <Server className="h-3.5 w-3.5 text-accent" />
            <span>{serverUrl === '/' ? 'This Server (Default)' : serverUrl}</span>
          </button>
        </div>

        {editingServer && (
          <form onSubmit={e => void handleSaveServer(e)} className="mt-4 space-y-2 rounded-[16px] bg-elevated p-3">
            <label className="block text-xs font-semibold text-muted">PocketBase Server URL</label>
            <div className="flex gap-2">
              <input
                type="text"
                value={serverDraft}
                onChange={e => setServerDraft(e.target.value)}
                placeholder="https://notes.yourdomain.com or /"
                className="nf-input h-10 flex-1 bg-surface px-3 text-xs"
              />
              <button
                type="submit"
                disabled={busy}
                className="nf-btn-primary rounded-[10px] px-3.5 text-xs font-semibold"
              >
                Save
              </button>
            </div>
            {serverStatus && (
              <p className={`flex items-center gap-1 text-xs font-medium ${serverStatus.ok ? 'text-[#10B981]' : 'text-[#EA4335]'}`}>
                {serverStatus.ok && <CheckCircle2 className="h-3.5 w-3.5" />}
                {serverStatus.message}
              </p>
            )}
          </form>
        )}

        <div className="mt-6 grid grid-cols-2 rounded-[12px] bg-elevated p-1 text-xs font-semibold">
          <button
            type="button"
            onClick={() => {
              setMode('login');
              setError('');
            }}
            className={`rounded-[9px] py-2 transition-colors ${
              mode === 'login' ? 'bg-surface text-ink shadow-sm' : 'text-muted hover:text-ink'
            }`}
          >
            Sign In
          </button>
          <button
            type="button"
            onClick={() => {
              setMode('register');
              setError('');
            }}
            className={`rounded-[9px] py-2 transition-colors ${
              mode === 'register' ? 'bg-surface text-ink shadow-sm' : 'text-muted hover:text-ink'
            }`}
          >
            Create Account
          </button>
        </div>

        <form onSubmit={e => void handleSubmit(e)} className="mt-5 space-y-3.5">
          {mode === 'login' ? (
            <div>
              <label className="mb-1 block text-xs font-semibold text-muted">Email or Username</label>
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
                className="absolute right-2 top-1/2 -translate-y-1/2 flex h-8 w-8 items-center justify-center rounded-lg text-muted hover:text-ink"
              >
                {showPass ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>
          </div>

          {error && (
            <p className="rounded-[10px] bg-[#EA4335]/12 px-3 py-2 text-xs font-semibold text-[#EA4335]">{error}</p>
          )}

          <button
            type="submit"
            disabled={busy}
            className="nf-btn-primary mt-1 flex h-11 w-full items-center justify-center gap-2 rounded-[12px] text-sm font-semibold disabled:opacity-60"
          >
            {busy && <Loader2 className="h-4 w-4 animate-spin" />}
            {mode === 'login' ? 'Sign In' : 'Create Account'}
          </button>
        </form>

        <p className="mt-5 text-center text-[11.5px] text-muted">NoteFlow v{__APP_VERSION__}</p>
      </div>
    </div>
  );
}
