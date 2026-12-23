export type ServerMode = 'cloud' | 'custom';

export interface ServerConfig {
  mode: ServerMode;
  /** Remembered self-hosted URL (kept while in cloud mode so switching back is quick). */
  customUrl: string;
}

export const DEFAULT_CLOUD_URL = 'https://notes.doomtrain.org';
// Old builds stored the cloud server (or the same-origin "/") explicitly; those all mean NoteFlow Cloud now.
const LEGACY_CLOUD_URLS = ['https://notes.doomtrain.org', 'https://noteflow.doomtrain.org'];

export const CLOUD_LABEL = 'NoteFlow Cloud';
export const SELF_HOSTED_PLACEHOLDER = 'https://noteflow.example.com';

export function getCloudUrl(): string {
  const env = (import.meta.env?.VITE_CLOUD_URL as string | undefined)?.trim();
  return normalizeServerUrl(env || DEFAULT_CLOUD_URL);
}

export function normalizeServerUrl(input: string): string {
  const trimmed = input.trim();
  if (!trimmed || trimmed === '/') return '/';
  const withScheme = /^https?:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
  return withScheme.replace(/\/+$/, '');
}

export function isCloudUrl(url: string, cloudUrl: string = getCloudUrl()): boolean {
  if (!url.trim()) return false;
  const normalized = normalizeServerUrl(url).toLowerCase();
  if (normalized === '/') return cloudUrl === '/';
  return normalized === cloudUrl.toLowerCase() || LEGACY_CLOUD_URLS.includes(normalized);
}

/** Maps the pre-0.1.6 single `nf_server_url` value onto the new mode + custom URL pair. */
export function migrateLegacyServerUrl(raw: string | null | undefined, cloudUrl: string = getCloudUrl()): ServerConfig {
  const value = (raw ?? '').trim();
  if (!value || value === '/' || isCloudUrl(value, cloudUrl)) return { mode: 'cloud', customUrl: '' };
  return { mode: 'custom', customUrl: normalizeServerUrl(value) };
}

export interface StoredServerValues {
  mode?: string | null;
  customUrl?: string | null;
  legacyUrl?: string | null;
}

export function resolveServerConfig(stored: StoredServerValues, cloudUrl: string = getCloudUrl()): ServerConfig {
  const custom = stored.customUrl?.trim() ? normalizeServerUrl(stored.customUrl) : '';
  const rememberedCustom = custom && !isCloudUrl(custom, cloudUrl) ? custom : '';
  if (stored.mode === 'cloud') return { mode: 'cloud', customUrl: rememberedCustom };
  if (stored.mode === 'custom') {
    return rememberedCustom ? { mode: 'custom', customUrl: rememberedCustom } : { mode: 'cloud', customUrl: '' };
  }
  return migrateLegacyServerUrl(stored.legacyUrl, cloudUrl);
}

/** Builds the config for a user-entered self-hosted URL; entering the cloud address simply selects cloud mode. */
export function customServerConfig(url: string, cloudUrl: string = getCloudUrl()): ServerConfig {
  const normalized = normalizeServerUrl(url);
  if (isCloudUrl(normalized, cloudUrl)) return { mode: 'cloud', customUrl: '' };
  return { mode: 'custom', customUrl: normalized };
}

export function effectiveServerUrl(config: ServerConfig, cloudUrl: string = getCloudUrl()): string {
  return config.mode === 'custom' && config.customUrl ? config.customUrl : cloudUrl;
}

export function hostLabel(url: string): string {
  const normalized = normalizeServerUrl(url);
  if (normalized === '/') return 'this web server';
  try {
    return new URL(normalized).host || normalized;
  } catch {
    return normalized.replace(/^https?:\/\//i, '');
  }
}

/** What the UI shows for the active server; the cloud address itself is never displayed. */
export function serverDisplayLabel(config: ServerConfig): string {
  return config.mode === 'custom' && config.customUrl ? hostLabel(config.customUrl) : CLOUD_LABEL;
}
