import { describe, expect, it } from 'vitest';
import {
  daySeparatorLabel,
  formatRelativeTime,
  formatTimelineCaption,
  isRemoteNewer,
  parseTimestamp,
  toIsoTimestamp,
} from '../utils/dates';

describe('parseTimestamp', () => {
  it('parses PocketBase timestamps with a space separator as UTC', () => {
    expect(parseTimestamp('2026-12-23 07:13:34.381Z')?.toISOString()).toBe('2026-12-23T07:13:34.381Z');
  });

  it('parses ISO-8601 with and without fractional seconds and offsets', () => {
    expect(parseTimestamp('2026-12-23T07:13:34.381Z')?.toISOString()).toBe('2026-12-23T07:13:34.381Z');
    expect(parseTimestamp('2026-12-23T07:13:34Z')?.toISOString()).toBe('2026-12-23T07:13:34.000Z');
    expect(parseTimestamp('2026-12-23 07:13:34')?.toISOString()).toBe('2026-12-23T07:13:34.000Z');
    expect(parseTimestamp('2026-12-23T15:13:34+08:00')?.toISOString()).toBe('2026-12-23T07:13:34.000Z');
  });

  it('returns null for missing or garbage input', () => {
    expect(parseTimestamp('')).toBeNull();
    expect(parseTimestamp(undefined)).toBeNull();
    expect(parseTimestamp(null)).toBeNull();
    expect(parseTimestamp('yesterday')).toBeNull();
    expect(parseTimestamp('2026-13-01 00:00:00Z')).toBeNull();
    expect(toIsoTimestamp('nope')).toBe('');
  });

  it('compares dates, not strings, across the two formats', () => {
    // As strings, "2026-12-23 08…" < "2026-12-23T07…" because ' ' < 'T'.
    expect(isRemoteNewer('2026-12-23 08:00:00.000Z', '2026-12-23T07:00:00.000Z')).toBe(true);
    expect(isRemoteNewer('2026-12-23T07:00:00.000Z', '2026-12-23 08:00:00.000Z')).toBe(false);
  });

  it('only reports a conflict beyond the 2 second tolerance', () => {
    expect(isRemoteNewer('2026-12-23 07:00:02.000Z', '2026-12-23T07:00:00.000Z')).toBe(false);
    expect(isRemoteNewer('2026-12-23 07:00:02.001Z', '2026-12-23T07:00:00.000Z')).toBe(true);
    expect(isRemoteNewer('2026-12-23 07:00:02.001Z', undefined)).toBe(false);
  });
});

describe('relative time labels', () => {
  const now = new Date(2026, 11, 23, 15, 0, 0);
  const ago = (ms: number) => new Date(now.getTime() - ms).toISOString();

  it('formats recent times relatively', () => {
    expect(formatRelativeTime(ago(10_000), now)).toBe('Just now');
    expect(formatRelativeTime(ago(5 * 60_000), now)).toBe('5m ago');
    expect(formatRelativeTime(ago(3 * 3_600_000), now)).toBe('3h ago');
    expect(formatRelativeTime(ago(2 * 86_400_000), now)).toBe('2d ago');
  });

  it('falls back to a short date, with the year when not the current one', () => {
    expect(formatRelativeTime(new Date(2026, 11, 3, 12).toISOString(), now)).toBe('Dec 3');
    expect(formatRelativeTime(new Date(2025, 10, 9, 12).toISOString(), now)).toBe('Nov 9, 2025');
  });

  it('hides the label when the timestamp is missing', () => {
    expect(formatRelativeTime('', now)).toBe('');
    expect(formatRelativeTime(undefined, now)).toBe('');
  });

  it('builds timeline captions and day separators', () => {
    expect(formatTimelineCaption(new Date(2026, 11, 23, 14, 14).toISOString(), now)).toBe('Today · 2:14 PM');
    expect(formatTimelineCaption(new Date(2026, 11, 22, 9, 3).toISOString(), now)).toBe('Yesterday · 9:03 AM');
    expect(formatTimelineCaption(new Date(2026, 11, 3, 16, 20).toISOString(), now)).toBe('Dec 3 · 4:20 PM');
    expect(formatTimelineCaption(new Date(2025, 11, 3, 0, 5).toISOString(), now)).toBe('Dec 3, 2025 · 12:05 AM');
    expect(daySeparatorLabel(new Date(2026, 11, 21, 10), now)).toBe('Mon, Dec 21');
    expect(daySeparatorLabel(new Date(2026, 11, 22, 23, 59), now)).toBe('Yesterday');
  });
});
