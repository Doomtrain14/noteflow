import PocketBase from 'pocketbase';

const SERVER_URL_KEY = 'nf_server_url';

export function getDefaultServerUrl(): string {
  const envUrl = (import.meta.env.VITE_PB_URL as string | undefined)?.trim();
  if (envUrl) return envUrl;
  return '/';
}

export function normalizeServerUrl(input: string): string {
  const trimmed = input.trim();
  if (!trimmed || trimmed === '/') return '/';
  const withScheme = /^https?:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
  return withScheme.replace(/\/+$/, '');
}

export function getSavedServerUrl(): string {
  try {
    const saved = localStorage.getItem(SERVER_URL_KEY);
    if (saved && saved.trim()) return normalizeServerUrl(saved);
  } catch {
    // ignore storage errors
  }
  return getDefaultServerUrl();
}

export function saveServerUrl(url: string): string {
  const normalized = normalizeServerUrl(url);
  try {
    localStorage.setItem(SERVER_URL_KEY, normalized);
  } catch {
    // ignore
  }
  pb.baseURL = normalized;
  return normalized;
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

export async function checkServerHealth(url: string): Promise<{ ok: boolean; message: string }> {
  const normalized = normalizeServerUrl(url);
  const target = normalized === '/' ? '/api/health' : `${normalized}/api/health`;
  try {
    const res = await fetch(target, { method: 'GET' });
    if (res.ok) return { ok: true, message: 'Connected to NoteFlow server' };
    return { ok: false, message: `Server returned HTTP ${res.status}` };
  } catch {
    return { ok: false, message: 'Could not reach NoteFlow server' };
  }
}

export const pb = new PocketBase(getSavedServerUrl());
pb.autoCancellation(false);
