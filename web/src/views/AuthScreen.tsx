import { useRef, useState, type FormEvent } from 'react';
import { Eye, EyeOff, Info, Loader2, Moon, Sun } from 'lucide-react';
import { AuthBackground } from '../components/AuthBackground';
import { ChoiceChips } from '../components/Controls';
import { ServerPicker, type ServerDraft } from '../components/ServerPicker';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { customServerConfig, effectiveServerUrl } from '../lib/serverConfig';

export function AuthScreen() {
  const { serverConfig, applyServerConfig, authNotice, clearAuthNotice, login, register } = useAuth();
  const { resolvedDark, setThemeMode } = useTheme();

  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [identifier, setIdentifier] = useState('');
  const [username, setUsername] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPass, setShowPass] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const serverDraft = useRef<ServerDraft>({ choice: serverConfig.mode, url: serverConfig.customUrl });

  /** Signing in straight from the self-hosted field uses that address even without pressing Connect. */
  function ensureServerApplied(): boolean {
    const { choice, url } = serverDraft.current;
    if (choice === 'cloud') {
      if (serverConfig.mode !== 'cloud') applyServerConfig({ mode: 'cloud', customUrl: serverConfig.customUrl });
      return true;
    }
    if (!url.trim()) {
      setError('Enter your self-hosted server address, or choose NoteFlow Cloud.');
      return false;
    }
    const next = customServerConfig(url);
    if (effectiveServerUrl(next) !== effectiveServerUrl(serverConfig)) applyServerConfig(next);
    return true;
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError('');
    clearAuthNotice();
    if (!ensureServerApplied()) return;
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
    <div className="relative flex min-h-[100dvh] flex-col items-center justify-center overflow-x-hidden bg-canvas px-4 py-10">
      <AuthBackground />

      <button
        type="button"
        onClick={() => setThemeMode(resolvedDark ? 'light' : 'dark')}
        aria-label="Toggle theme"
        className="nf-square-btn fixed right-4 top-[max(16px,env(safe-area-inset-top))] z-10"
      >
        {resolvedDark ? <Sun className="h-[18px] w-[18px]" /> : <Moon className="h-[18px] w-[18px]" />}
      </button>

      <div className="nf-glass nf-rise-in relative z-10 w-full max-w-[400px] rounded-[20px] p-6 sm:p-7">
        <div className="flex flex-col items-center text-center">
          <div className="nf-logo-float">
            <img
              src="/noteflow-icon.svg"
              alt="NoteFlow"
              className="h-[88px] w-[88px] rounded-[22px]"
              style={{ boxShadow: resolvedDark ? 'none' : '0 6px 18px -6px rgba(15, 19, 26, 0.22)' }}
            />
          </div>
          <h1 className="mt-4 text-[26px] font-bold tracking-[-0.03em] text-ink">NoteFlow</h1>
          <p className="mt-1 text-sm text-muted">Fast, private notes synced across iOS, Android &amp; Web.</p>
        </div>

        <div className="mt-5">
          <p className="mb-1.5 text-xs font-semibold text-muted">Server</p>
          <ServerPicker
            onDraftChange={draft => {
              serverDraft.current = draft;
            }}
          />
        </div>

        {authNotice && (
          <p
            role="status"
            className="nf-view-in mt-4 flex items-start gap-2 rounded-[10px] px-3 py-2 text-xs font-semibold"
            style={{ background: 'var(--accent-soft)', color: 'var(--accent)' }}
          >
            <Info className="mt-px h-3.5 w-3.5 shrink-0" />
            {authNotice}
          </p>
        )}

        <ChoiceChips
          ariaLabel="Authentication mode"
          className="mt-5"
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

        <form key={mode} onSubmit={e => void handleSubmit(e)} className="nf-view-in mt-4 space-y-3.5">
          {mode === 'login' ? (
            <div>
              <label htmlFor="nf-identifier" className="mb-1 block text-xs font-semibold text-muted">
                Email or username
              </label>
              <input
                id="nf-identifier"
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
                <label htmlFor="nf-username" className="mb-1 block text-xs font-semibold text-muted">
                  Username
                </label>
                <input
                  id="nf-username"
                  type="text"
                  required
                  value={username}
                  onChange={e => setUsername(e.target.value)}
                  placeholder="yourname"
                  className="nf-input h-11 w-full px-3.5 text-sm"
                />
              </div>
              <div>
                <label htmlFor="nf-email" className="mb-1 block text-xs font-semibold text-muted">
                  Email
                </label>
                <input
                  id="nf-email"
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
            <label htmlFor="nf-password" className="mb-1 block text-xs font-semibold text-muted">
              Password
            </label>
            <div className="relative">
              <input
                id="nf-password"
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
                className="nf-icon-btn absolute right-1 top-1/2 -translate-y-1/2"
              >
                {showPass ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>
          </div>

          {error && (
            <p
              role="alert"
              className="nf-view-in rounded-[10px] px-3 py-2 text-xs font-semibold"
              style={{ background: 'color-mix(in srgb, var(--danger) 12%, transparent)', color: 'var(--danger)' }}
            >
              {error}
            </p>
          )}

          <button type="submit" disabled={busy} className="nf-btn nf-btn-primary mt-1 w-full">
            {busy && <Loader2 className="h-4 w-4 animate-spin" />}
            {mode === 'login' ? 'Sign in' : 'Create account'}
          </button>
        </form>

        <p className="mt-5 text-center text-[11.5px] text-muted">NoteFlow v{__APP_VERSION__}</p>
      </div>
    </div>
  );
}
