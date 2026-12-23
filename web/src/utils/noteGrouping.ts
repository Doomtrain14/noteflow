import type { GroupBy, Note, Section, SortOrder } from '../types';
import { daySeparatorLabel, localDayKey, localMonthKey, monthLabel, parseTimestamp, timestampMs } from './dates';

export type GroupKind = 'all' | 'folder' | 'tag' | 'month' | 'day';

export interface NoteGroup {
  key: string;
  label: string;
  kind: GroupKind;
  notes: Note[];
}

export interface GroupOptions {
  sortOrder: SortOrder;
  sections: Section[];
  /** Tags of notes for which this returns true are ignored (e.g. locked notes while the vault is locked). */
  hideTags?: (note: Note) => boolean;
}

const MISSING_DATE = Number.NEGATIVE_INFINITY;

function titleOf(note: Note): string {
  return note.title.trim() || 'Untitled';
}

function compareText(a: string, b: string): number {
  return a.localeCompare(b, undefined, { sensitivity: 'base', numeric: true });
}

/** Date used for ordering and timeline day buckets; title sort falls back to last updated. */
export function sortDateMs(note: Note, sortOrder: SortOrder): number {
  const field = sortOrder === 'createdAt' ? note.createdAt : note.updatedAt;
  return timestampMs(field) ?? MISSING_DATE;
}

/** Pinned first, then Updated desc / Created desc / Title asc. Missing dates sort as oldest. */
export function compareNotes(a: Note, b: Note, sortOrder: SortOrder): number {
  if (a.isPinned !== b.isPinned) return a.isPinned ? -1 : 1;
  if (sortOrder === 'title') return compareText(titleOf(a), titleOf(b));
  const da = sortDateMs(a, sortOrder);
  const db = sortDateMs(b, sortOrder);
  if (da === db) return 0;
  return db > da ? 1 : -1;
}

export function sortNotes(notes: Note[], sortOrder: SortOrder): Note[] {
  return [...notes].sort((a, b) => compareNotes(a, b, sortOrder));
}

function finalize(buckets: Map<string, NoteGroup>, order: (a: NoteGroup, b: NoteGroup) => number, sortOrder: SortOrder): NoteGroup[] {
  return [...buckets.values()].sort(order).map(g => ({ ...g, notes: sortNotes(g.notes, sortOrder) }));
}

function push(buckets: Map<string, NoteGroup>, key: string, label: string, kind: GroupKind, note: Note) {
  const existing = buckets.get(key);
  if (existing) existing.notes.push(note);
  else buckets.set(key, { key, label, kind, notes: [note] });
}

export const UNFILED_KEY = 'folder:__unfiled';
export const UNTAGGED_KEY = 'tag:__untagged';
export const NO_DATE_KEY = 'month:__none';

export function groupNotes(notes: Note[], groupBy: GroupBy, opts: GroupOptions): NoteGroup[] {
  const { sortOrder } = opts;
  if (groupBy === 'none') {
    return [{ key: 'all', label: 'All notes', kind: 'all', notes: sortNotes(notes, sortOrder) }];
  }

  const buckets = new Map<string, NoteGroup>();

  if (groupBy === 'folder') {
    const names = new Map(opts.sections.map(s => [s.id, s.name]));
    for (const note of notes) {
      const name = note.sectionId ? names.get(note.sectionId) : undefined;
      if (name === undefined) push(buckets, UNFILED_KEY, 'Unfiled', 'folder', note);
      else push(buckets, `folder:${note.sectionId}`, name, 'folder', note);
    }
    return finalize(
      buckets,
      (a, b) => {
        if (a.key === UNFILED_KEY) return 1;
        if (b.key === UNFILED_KEY) return -1;
        return compareText(a.label, b.label) || compareText(a.key, b.key);
      },
      sortOrder
    );
  }

  if (groupBy === 'tag') {
    for (const note of notes) {
      const tags = opts.hideTags?.(note) ? [] : [...new Set(note.tags.map(t => t.trim()).filter(Boolean))];
      if (tags.length === 0) push(buckets, UNTAGGED_KEY, 'Untagged', 'tag', note);
      for (const tag of tags) push(buckets, `tag:${tag}`, tag, 'tag', note);
    }
    return finalize(
      buckets,
      (a, b) => {
        if (a.key === UNTAGGED_KEY) return 1;
        if (b.key === UNTAGGED_KEY) return -1;
        return compareText(a.label, b.label) || (a.label < b.label ? -1 : a.label > b.label ? 1 : 0);
      },
      sortOrder
    );
  }

  for (const note of notes) {
    const date = parseTimestamp(note.updatedAt);
    if (!date) push(buckets, NO_DATE_KEY, 'No date', 'month', note);
    else push(buckets, `month:${localMonthKey(date)}`, monthLabel(date), 'month', note);
  }
  return finalize(
    buckets,
    (a, b) => {
      if (a.key === NO_DATE_KEY) return 1;
      if (b.key === NO_DATE_KEY) return -1;
      return a.key < b.key ? 1 : a.key > b.key ? -1 : 0;
    },
    sortOrder
  );
}

/** Timeline without grouping: day separators based on the active sort date, newest day first. */
export function groupNotesByDay(notes: Note[], sortOrder: SortOrder, now: Date = new Date()): NoteGroup[] {
  const buckets = new Map<string, NoteGroup>();
  const dayStart = new Map<string, number>();
  for (const note of notes) {
    const ms = sortDateMs(note, sortOrder);
    if (ms === MISSING_DATE) {
      push(buckets, 'day:__none', 'No date', 'day', note);
      continue;
    }
    const date = new Date(ms);
    const key = `day:${localDayKey(date)}`;
    if (!dayStart.has(key)) dayStart.set(key, new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime());
    push(buckets, key, daySeparatorLabel(date, now), 'day', note);
  }
  return finalize(
    buckets,
    (a, b) => (dayStart.get(b.key) ?? MISSING_DATE) - (dayStart.get(a.key) ?? MISSING_DATE),
    sortOrder
  );
}

/** Staggered grid: each item goes to the currently shortest column, preserving reading order across rows. */
export function distributeColumns<T>(items: T[], columns: number, estimateHeight: (item: T) => number): T[][] {
  const count = Math.max(1, Math.floor(columns));
  const cols: T[][] = Array.from({ length: count }, () => []);
  const heights = new Array<number>(count).fill(0);
  for (const item of items) {
    let target = 0;
    for (let i = 1; i < count; i++) if (heights[i] < heights[target]) target = i;
    cols[target].push(item);
    heights[target] += Math.max(0, estimateHeight(item));
  }
  return cols;
}
