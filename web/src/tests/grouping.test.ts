import { describe, expect, it } from 'vitest';
import type { Note, Section } from '../types';
import { distributeColumns, groupNotes, groupNotesByDay, sortNotes } from '../utils/noteGrouping';

let seq = 0;
function note(partial: Partial<Note>): Note {
  seq += 1;
  return {
    id: partial.id ?? `n${seq}`,
    userId: 'u1',
    title: '',
    blocks: [],
    tags: [],
    color: 'default',
    isPinned: false,
    isLocked: false,
    sectionId: null,
    shareToken: null,
    shareCanEdit: false,
    deletedAt: null,
    createdAt: '',
    updatedAt: '',
    ...partial,
  };
}

const sections: Section[] = [
  { id: 'w', name: 'Work', userId: 'u1', createdAt: '' },
  { id: 'h', name: 'home', userId: 'u1', createdAt: '' },
];

const ids = (list: Note[]) => list.map(n => n.id);

describe('sortNotes', () => {
  const a = note({ id: 'a', title: 'beta', updatedAt: '2026-12-20 07:00:00.000Z', createdAt: '2026-12-01 07:00:00.000Z' });
  const b = note({ id: 'b', title: 'Alpha', updatedAt: '2026-12-22T07:00:00Z', createdAt: '2026-11-01 07:00:00.000Z' });
  const c = note({ id: 'c', title: 'gamma', updatedAt: '', createdAt: '2026-12-10 07:00:00.000Z' });
  const p = note({ id: 'p', title: 'zeta', isPinned: true, updatedAt: '2026-01-01 00:00:00.000Z' });

  it('puts pinned first, then newest updated, with missing dates last', () => {
    expect(ids(sortNotes([c, a, p, b], 'updatedAt'))).toEqual(['p', 'b', 'a', 'c']);
  });

  it('sorts by created date and case-insensitive title', () => {
    expect(ids(sortNotes([a, b, c, p], 'createdAt'))).toEqual(['p', 'c', 'a', 'b']);
    expect(ids(sortNotes([c, a, p, b], 'title'))).toEqual(['p', 'b', 'a', 'c']);
  });
});

describe('groupNotes', () => {
  const work1 = note({ id: 'w1', title: 'Roadmap', sectionId: 'w', tags: ['design', 'Mobile'], updatedAt: '2026-12-20 07:00:00.000Z' });
  const work2 = note({ id: 'w2', sectionId: 'w', tags: ['design'], isPinned: true, updatedAt: '2026-09-12 07:00:00.000Z' });
  const home = note({ id: 'h1', sectionId: 'h', tags: [], updatedAt: '2026-11-15 07:00:00.000Z' });
  const loose = note({ id: 'l1', sectionId: null, tags: ['alpha'], updatedAt: '' });
  const orphan = note({ id: 'o1', title: 'Orphan', sectionId: 'deleted-folder', tags: [], updatedAt: '2026-12-10 07:00:00.000Z' });
  const all = [work1, work2, home, loose, orphan];

  it('returns a single sorted group when grouping is off', () => {
    const groups = groupNotes(all, 'none', { sortOrder: 'updatedAt', sections });
    expect(groups).toHaveLength(1);
    expect(ids(groups[0].notes)).toEqual(['w2', 'w1', 'o1', 'h1', 'l1']);
  });

  it('groups by folder alphabetically (case-insensitive) with Unfiled last', () => {
    const groups = groupNotes(all, 'folder', { sortOrder: 'updatedAt', sections });
    expect(groups.map(g => g.label)).toEqual(['home', 'Work', 'Unfiled']);
    expect(ids(groups[1].notes)).toEqual(['w2', 'w1']);
    expect(ids(groups[2].notes)).toEqual(['o1', 'l1']);
  });

  it('lists a note under every tag, alphabetically, with Untagged last', () => {
    const groups = groupNotes(all, 'tag', { sortOrder: 'updatedAt', sections });
    expect(groups.map(g => g.label)).toEqual(['alpha', 'design', 'Mobile', 'Untagged']);
    expect(ids(groups[1].notes)).toEqual(['w2', 'w1']);
    expect(ids(groups[3].notes)).toEqual(['o1', 'h1']);
  });

  it('can hide tags of locked notes', () => {
    const secret = note({ id: 's1', tags: ['private'], isLocked: true, updatedAt: '2026-12-01 07:00:00.000Z' });
    const groups = groupNotes([secret], 'tag', { sortOrder: 'updatedAt', sections, hideTags: n => n.isLocked });
    expect(groups.map(g => g.label)).toEqual(['Untagged']);
  });

  it('groups by updated month, newest first, with No date last', () => {
    const groups = groupNotes(all, 'month', { sortOrder: 'title', sections });
    expect(groups.map(g => g.label)).toEqual(['December 2026', 'November 2026', 'September 2026', 'No date']);
    expect(ids(groups[0].notes)).toEqual(['o1', 'w1']);
  });
});

describe('groupNotesByDay', () => {
  it('inserts day separators for the timeline based on the sort date', () => {
    const now = new Date(2026, 11, 23, 15, 0);
    const today = note({ id: 't', updatedAt: new Date(2026, 11, 23, 9, 0).toISOString() });
    const today2 = note({ id: 't2', updatedAt: new Date(2026, 11, 23, 11, 0).toISOString() });
    const yesterday = note({ id: 'y', updatedAt: new Date(2026, 11, 22, 23, 30).toISOString() });
    const older = note({ id: 'o', updatedAt: new Date(2026, 11, 21, 8, 0).toISOString() });
    const undated = note({ id: 'u', updatedAt: '' });
    const groups = groupNotesByDay([older, undated, today, yesterday, today2], 'updatedAt', now);
    expect(groups.map(g => g.label)).toEqual(['Today', 'Yesterday', 'Mon, Dec 21', 'No date']);
    expect(ids(groups[0].notes)).toEqual(['t2', 't']);
  });
});

describe('distributeColumns', () => {
  it('fills the shortest column first, keeping reading order across rows', () => {
    const cols = distributeColumns([100, 40, 40, 40, 100], 2, h => h);
    expect(cols).toEqual([[100, 100], [40, 40, 40]]);
    expect(distributeColumns([1, 2, 3], 3, () => 1)).toEqual([[1], [2], [3]]);
  });
});
