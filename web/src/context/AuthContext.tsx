import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { ClientResponseError, type RecordModel } from 'pocketbase';
import { pb, loadServerConfig, saveServerConfig, resolveFileUrl } from '../lib/pocketbase';
import { effectiveServerUrl, serverDisplayLabel, type ServerConfig } from '../lib/serverConfig';
import type { ImageCompression, User } from '../types';
import { createPinRecord, pinLength, verifyPin } from '../utils/pin';

interface AuthCtx {
  user: User | null;
  serverConfig: ServerConfig;
  /** "NoteFlow Cloud" or the self-hosted host name. */
  serverLabel: string;
  /** Shown on the sign-in screen, e.g. after switching servers signed the user out. */
  authNotice: string | null;
  clearAuthNotice: () => void;
  hasPinCode: boolean;
  pinCodeLength: number | null;
  pinUnlocked: boolean;
  autoRelock: boolean;
  imageCompression: ImageCompression;
  /** Persists the server choice; switching to a different server while signed in signs out. */
  applyServerConfig: (config: ServerConfig) => ServerConfig;
  login: (identifier: string, password: string) => Promise<void>;
  register: (username: string, email: string, password: string) => Promise<void>;
  logout: () => void;
  setPinCode: (pin: string) => Promise<void>;
  removePinCode: () => Promise<void>;
  unlockWithPin: (pin: string) => Promise<boolean>;
  verifyPinOnly: (pin: string) => Promise<boolean>;
  lockNotes: () => void;
  setAutoRelock: (v: boolean) => void;
  setImageCompression: (v: ImageCompression) => void;
  updatePassword: (oldPassword: string, newPassword: string) => Promise<void>;
}

const AuthContext = createContext<AuthCtx | null>(null);

function toUser(m: RecordModel): User {
  const avatarFile = m.avatar as string | undefined;
  const email = (m.email as string | undefined) ?? '';
  return {
    id: m.id,
    email,
    username: (m.username as string | undefined) || (email ? email.split('@')[0] : m.id),
    avatar: avatarFile ? resolveFileUrl(pb.files.getURL(m, avatarFile, { thumb: '100x100' })) : undefined,
  };
}

function readPinRecord(model: RecordModel | null | undefined): string | null {
  if (!model) return null;
  const v = model.notes_pin as string | undefined;
  return v && /^[46]:[0-9a-f]{64}$/.test(v) ? v : null;
}

function extractPbError(err: ClientResponseError): string {
  const fieldMsg = Object.entries((err.data?.data ?? err.data ?? {}) as Record<string, { message?: string }>)
    .map(([, v]) => v?.message)
    .filter(Boolean)
    .join(' ');
  return fieldMsg || err.message || 'Authentication failed.';
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [serverConfig, setServerConfigState] = useState<ServerConfig>(loadServerConfig);
  const [authNotice, setAuthNotice] = useState<string | null>(null);
  const [user, setUser] = useState<User | null>(
    pb.authStore.isValid && pb.authStore.record ? toUser(pb.authStore.record) : null
  );
  const [notesPinRecord, setNotesPinRecord] = useState<string | null>(() => readPinRecord(pb.authStore.record));
  const [pinUnlocked, setPinUnlocked] = useState(false);
  const [autoRelock, setAutoRelockState] = useState<boolean>(() => Boolean(pb.authStore.record?.auto_relock));
  const [imageCompression, setImageCompressionState] = useState<ImageCompression>(() => {
    const ic = pb.authStore.record?.image_compression as string | undefined;
    return ic === 'none' || ic === '90' || ic === '80' || ic === '70' ? ic : '80';
  });

  useEffect(() => {
    const unsub = pb.authStore.onChange((_, record) => {
      setUser(record ? toUser(record) : null);
      setNotesPinRecord(readPinRecord(record));
      if (!record) {
        setPinUnlocked(false);
      } else {
        setAuthNotice(null);
        setAutoRelockState(Boolean(record.auto_relock));
        const ic = record.image_compression as string | undefined;
        if (ic === 'none' || ic === '90' || ic === '80' || ic === '70') setImageCompressionState(ic);
      }
    });
    return unsub;
  }, []);

  useEffect(() => {
    if (pb.authStore.isValid) {
      pb.collection('users').authRefresh().catch(() => {});
    }
  }, []);

  // Auto-relock protected notes when switching away from the tab/app
  useEffect(() => {
    if (!autoRelock || !pinUnlocked) return;
    const onHide = () => {
      if (document.hidden) setPinUnlocked(false);
    };
    document.addEventListener('visibilitychange', onHide);
    return () => document.removeEventListener('visibilitychange', onHide);
  }, [autoRelock, pinUnlocked]);

  function applyServerConfig(config: ServerConfig): ServerConfig {
    const before = effectiveServerUrl(serverConfig);
    const saved = saveServerConfig(config);
    setServerConfigState(saved);
    if (pb.authStore.isValid && effectiveServerUrl(saved) !== before) {
      pb.authStore.clear();
      setAuthNotice(`Switched to ${serverDisplayLabel(saved)}. Sign in to continue.`);
    }
    return saved;
  }

  async function login(identifier: string, password: string) {
    const clean = identifier.trim();
    try {
      await pb.collection('users').authWithPassword(clean, password);
      return;
    } catch (err) {
      if (clean.includes('@')) {
        if (err instanceof ClientResponseError) throw new Error(extractPbError(err));
        throw err;
      }
    }

    try {
      const escaped = clean.replace(/'/g, "\\'");
      const result = await pb.collection('users').getList(1, 1, {
        filter: `username = '${escaped}'`,
      });
      if (result.items.length === 0) throw new Error('No account found with that username.');
      const foundEmail = (result.items[0].email as string | undefined) ?? '';
      if (!foundEmail) throw new Error('Unable to sign in with username. Please use your email.');
      await pb.collection('users').authWithPassword(foundEmail, password);
    } catch (err) {
      if (err instanceof ClientResponseError) throw new Error(extractPbError(err));
      throw err;
    }
  }

  async function register(username: string, email: string, password: string) {
    try {
      await pb.collection('users').create({
        username: username.trim(),
        email: email.trim(),
        password,
        passwordConfirm: password,
        emailVisibility: true,
      });
      await pb.collection('users').authWithPassword(email.trim(), password);
    } catch (err) {
      if (err instanceof ClientResponseError) throw new Error(extractPbError(err));
      throw err;
    }
  }

  async function setPinCode(pin: string) {
    if (!user) return;
    const record = await createPinRecord(pin, user.id);
    await pb.collection('users').update(user.id, { notes_pin: record });
    await pb.collection('users').authRefresh();
    setNotesPinRecord(record);
    setPinUnlocked(true);
  }

  async function removePinCode() {
    if (!user) return;
    await pb.collection('users').update(user.id, { notes_pin: '' });
    await pb.collection('users').authRefresh();
    setNotesPinRecord(null);
    setPinUnlocked(false);
  }

  async function unlockWithPin(pin: string): Promise<boolean> {
    if (!notesPinRecord || !user) return false;
    const ok = await verifyPin(pin, notesPinRecord, user.id);
    if (ok) setPinUnlocked(true);
    return ok;
  }

  async function verifyPinOnly(pin: string): Promise<boolean> {
    if (!notesPinRecord || !user) return false;
    return verifyPin(pin, notesPinRecord, user.id);
  }

  function lockNotes() {
    setPinUnlocked(false);
  }

  function setAutoRelock(v: boolean) {
    setAutoRelockState(v);
    if (user) pb.collection('users').update(user.id, { auto_relock: v }).catch(() => {});
  }

  function setImageCompression(v: ImageCompression) {
    setImageCompressionState(v);
    if (user) pb.collection('users').update(user.id, { image_compression: v }).catch(() => {});
  }

  async function updatePassword(oldPassword: string, newPassword: string) {
    if (!user) return;
    try {
      await pb.collection('users').update(user.id, {
        oldPassword,
        password: newPassword,
        passwordConfirm: newPassword,
      });
      await pb.collection('users').authWithPassword(user.email || user.username, newPassword);
    } catch (err) {
      if (err instanceof ClientResponseError) throw new Error(extractPbError(err));
      throw err;
    }
  }

  function logout() {
    pb.authStore.clear();
  }

  return (
    <AuthContext.Provider
      value={{
        user,
        serverConfig,
        serverLabel: serverDisplayLabel(serverConfig),
        authNotice,
        clearAuthNotice: () => setAuthNotice(null),
        hasPinCode: notesPinRecord !== null,
        pinCodeLength: notesPinRecord ? pinLength(notesPinRecord) : null,
        pinUnlocked,
        autoRelock,
        imageCompression,
        applyServerConfig,
        login,
        register,
        logout,
        setPinCode,
        removePinCode,
        unlockWithPin,
        verifyPinOnly,
        lockNotes,
        setAutoRelock,
        setImageCompression,
        updatePassword,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be inside AuthProvider');
  return ctx;
}
