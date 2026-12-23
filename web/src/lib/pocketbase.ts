import PocketBase from 'pocketbase';
import {
  effectiveServerUrl,
  getCloudUrl,
  normalizeServerUrl,
  resolveServerConfig,
  type ServerConfig,
} from './serverConfig';

export { normalizeServerUrl } from './serverConfig';

const MODE_KEY = 'nf_server_mode';
const CUSTOM_URL_KEY = 'nf_custom_server_url';
const LEGACY_URL_KEY = 'nf_server_url';

function readStorage(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

export function loadServerConfig(): ServerConfig {
  return resolveServerConfig({
    mode: readStorage(MODE_KEY),
    customUrl: readStorage(CUSTOM_URL_KEY),
    legacyUrl: readStorage(LEGACY_URL_KEY),
  });
}

export function saveServerConfig(config: ServerConfig): ServerConfig {
  const next = resolveServerConfig({ mode: config.mode, customUrl: config.customUrl });
  try {
    localStorage.setItem(MODE_KEY, next.mode);
    if (next.customUrl) localStorage.setItem(CUSTOM_URL_KEY, next.customUrl);
    else localStorage.removeItem(CUSTOM_URL_KEY);
    localStorage.removeItem(LEGACY_URL_KEY);
  } catch {
    // ignore storage errors
  }
  pb.baseURL = effectiveServerUrl(next);
  return next;
}

export function resolveFileUrl(url: string | undefined | null): string {
  if (!url) return '';
  if (/^https?:\/\//i.test(url) || url.startsWith('blob:') || url.startsWith('data:')) {
    return url;
  }
  const base = pb.baseURL === '/' ? '' : pb.baseURL.replace(/\/+$/, '');
  const path = url.startsWith('/') ? url : `/${url}`;
  return `${base}${path}`;
}

/** Pings `{url}/api/health`. Messages never include the URL itself (the cloud address stays hidden). */
export async function checkServerHealth(url: string, label: string): Promise<{ ok: boolean; message: string }> {
  const normalized = normalizeServerUrl(url);
  const target = normalized === '/' ? '/api/health' : `${normalized}/api/health`;
  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), 10_000);
  try {
    const res = await fetch(target, { method: 'GET', signal: controller.signal, cache: 'no-store' });
    if (res.ok) return { ok: true, message: `Connected to ${label}` };
    return { ok: false, message: `${label} responded with HTTP ${res.status}` };
  } catch {
    return { ok: false, message: `Couldn't reach ${label}` };
  } finally {
    window.clearTimeout(timer);
  }
}

export const pb = new PocketBase(effectiveServerUrl(loadServerConfig(), getCloudUrl()));
pb.autoCancellation(false);
