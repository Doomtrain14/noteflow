// PocketBase returns "2026-12-23 07:13:34.381Z"; ISO-8601 uses a "T" separator. Both are accepted.
const TIMESTAMP_RE =
  /^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2})(?::(\d{2})(?:\.(\d{1,9}))?)?)?\s*(Z|[+-]\d{2}:?\d{2})?$/i;

const MONTHS_SHORT = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const MONTHS_LONG = [
  'January',
  'February',
  'March',
  'April',
  'May',
  'June',
  'July',
  'August',
  'September',
  'October',
  'November',
  'December',
];
const WEEKDAYS_SHORT = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

export const CONFLICT_TOLERANCE_MS = 2000;

/** Parses PocketBase / ISO-8601 timestamps (UTC unless an offset is given). Returns null when missing or invalid. */
export function parseTimestamp(value: string | null | undefined): Date | null {
  if (typeof value !== 'string') return null;
  const m = TIMESTAMP_RE.exec(value.trim());
  if (!m) return null;
  const [, y, mo, d, h = '0', mi = '0', s = '0', frac = '', tz] = m;
  const month = Number(mo);
  const day = Number(d);
  const hour = Number(h);
  const minute = Number(mi);
  const second = Number(s);
  if (month < 1 || month > 12 || day < 1 || day > 31 || hour > 23 || minute > 59 || second > 60) return null;
  const ms = frac ? Math.round(Number(`0.${frac}`) * 1000) : 0;
  let time = Date.UTC(Number(y), month - 1, day, hour, minute, second, ms);
  if (tz && tz.toUpperCase() !== 'Z') {
    const sign = tz.startsWith('-') ? -1 : 1;
    const digits = tz.slice(1).replace(':', '');
    time -= sign * (Number(digits.slice(0, 2)) * 60 + Number(digits.slice(2, 4))) * 60_000;
  }
  return Number.isNaN(time) ? null : new Date(time);
}

export function timestampMs(value: string | null | undefined): number | null {
  const d = parseTimestamp(value);
  return d ? d.getTime() : null;
}

/** Normalizes any accepted timestamp to ISO-8601, or '' when missing/invalid. */
export function toIsoTimestamp(value: string | null | undefined): string {
  const d = parseTimestamp(value);
  return d ? d.toISOString() : '';
}

/** True when the server copy changed after the last acknowledged version (beyond clock-rounding tolerance). */
export function isRemoteNewer(
  remoteUpdated: string | null | undefined,
  baseUpdatedAt: string | null | undefined,
  toleranceMs = CONFLICT_TOLERANCE_MS
): boolean {
  const remote = timestampMs(remoteUpdated);
  const base = timestampMs(baseUpdatedAt);
  if (remote === null || base === null) return false;
  return remote > base + toleranceMs;
}

function pad2(n: number): string {
  return n < 10 ? `0${n}` : String(n);
}

export function localDayKey(date: Date): string {
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
}

export function localMonthKey(date: Date): string {
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}`;
}

export function monthLabel(date: Date): string {
  return `${MONTHS_LONG[date.getMonth()]} ${date.getFullYear()}`;
}

function shortDate(date: Date, now: Date): string {
  const base = `${MONTHS_SHORT[date.getMonth()]} ${date.getDate()}`;
  return date.getFullYear() === now.getFullYear() ? base : `${base}, ${date.getFullYear()}`;
}

function dayOffset(date: Date, now: Date): number {
  const a = Date.UTC(date.getFullYear(), date.getMonth(), date.getDate());
  const b = Date.UTC(now.getFullYear(), now.getMonth(), now.getDate());
  return Math.round((b - a) / 86_400_000);
}

export function formatClock(date: Date): string {
  const h = date.getHours();
  return `${h % 12 || 12}:${pad2(date.getMinutes())} ${h < 12 ? 'AM' : 'PM'}`;
}

/** "Just now", "5m ago", "3h ago", "2d ago", "Dec 3", "Dec 3, 2025"; '' when missing/unparseable. */
export function formatRelativeTime(value: string | null | undefined, now: Date = new Date()): string {
  const date = parseTimestamp(value);
  if (!date) return '';
  const diffSec = Math.max(0, Math.floor((now.getTime() - date.getTime()) / 1000));
  if (diffSec < 45) return 'Just now';
  if (diffSec < 3600) return `${Math.max(1, Math.floor(diffSec / 60))}m ago`;
  if (diffSec < 86_400) return `${Math.floor(diffSec / 3600)}h ago`;
  if (diffSec < 86_400 * 7) return `${Math.floor(diffSec / 86_400)}d ago`;
  return shortDate(date, now);
}

/** Timeline caption: "Today · 2:14 PM", "Yesterday · 9:03 AM", "Dec 3 · 4:20 PM". */
export function formatTimelineCaption(value: string | null | undefined, now: Date = new Date()): string {
  const date = parseTimestamp(value);
  if (!date) return '';
  const offset = dayOffset(date, now);
  const day = offset === 0 ? 'Today' : offset === 1 ? 'Yesterday' : shortDate(date, now);
  return `${day} · ${formatClock(date)}`;
}

/** Timeline day separator: "Today", "Yesterday", "Mon, Dec 21" (+ year when not the current one). */
export function daySeparatorLabel(date: Date, now: Date = new Date()): string {
  const offset = dayOffset(date, now);
  if (offset === 0) return 'Today';
  if (offset === 1) return 'Yesterday';
  return `${WEEKDAYS_SHORT[date.getDay()]}, ${shortDate(date, now)}`;
}
