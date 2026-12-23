export type RequestErrorKind = 'abort' | 'offline' | 'http';

interface ErrorLike {
  name?: unknown;
  status?: unknown;
  isAbort?: unknown;
  originalError?: unknown;
}

function errorName(err: unknown): string {
  return typeof err === 'object' && err !== null && typeof (err as ErrorLike).name === 'string'
    ? ((err as ErrorLike).name as string)
    : '';
}

/**
 * Cancelled requests are never "offline"; only genuine connectivity failures (no network, DNS,
 * refused/reset connections, timeouts) are. Any HTTP response — even an error — proves we're online.
 */
export function classifyRequestError(
  err: unknown,
  online: boolean = typeof navigator === 'undefined' ? true : navigator.onLine
): RequestErrorKind {
  if (typeof err === 'object' && err !== null) {
    const e = err as ErrorLike;
    if (typeof e.status === 'number' && e.status > 0) return 'http';
    if (e.isAbort === true) return errorName(e.originalError) === 'TimeoutError' ? 'offline' : 'abort';
    const name = errorName(err);
    if (name === 'AbortError') return 'abort';
    if (name === 'TimeoutError') return 'offline';
    if (typeof e.status === 'number' && e.status === 0) return 'offline';
  }
  if (err instanceof TypeError) return 'offline';
  return online ? 'http' : 'offline';
}

const RETRY_BASE_MS = 5000;
const RETRY_MAX_MS = 60_000;

/** 5 s → 10 s → 20 s → 40 s → 60 s (cap). */
export function retryDelayMs(attempt: number): number {
  const n = Math.max(0, Math.floor(attempt));
  return Math.min(RETRY_MAX_MS, RETRY_BASE_MS * 2 ** Math.min(n, 10));
}
