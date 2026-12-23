import { describe, expect, it } from 'vitest';
import type { Note } from '../types';
import {
  applyNotePatch,
  filterNotes,
  mergeSyncedNotes,
  noteToCreatePayload,
  restoreNoteInList,
  trashNoteInList,
} from '../utils/notesState';

function makeNote(overrides: Partial<Note> = {}): Note {
  return {
    id: 'n1',
    userId: 'u1',
    title: 'Sprint Plan',
    blocks: [{ id: 'b1', type: 'text', content: 'Ship v0.1.9' }],
    tags: ['work'],
    color: 'default',
    isPinned: false,
    isLocked: false,
    sectionId: 'sec_work',
    shareToken: null,
    shareCanEdit: false,
    deletedAt: null,
    createdAt: '2026-12-20T10:00:00.000Z',
    updatedAt: '2026-12-20T10:00:00.000Z',
    ...overrides,
  };
}

describe('Trash filtering and stale-update protection', () => {
  it('immediately moves a trashed note out of active notes and into Trash even when folder/tag filters are active', () => {
    const workNote = makeNote({ id: 'n_work', sectionId: 'sec_work', tags: ['work'], title: 'Work Spec' });
    const personalNote = makeNote({ id: 'n_personal', sectionId: 'sec_home', tags: ['home'], title: 'Groceries' });
    const initial = [workNote, personalNote];

    const afterTrash = trashNoteInList(initial, 'n_personal', '2026-12-23T12:00:00.000Z');

    const activeInWork = filterNotes(afterTrash, {
      quickFilter: 'all',
      activeSectionId: 'sec_work',
      activeTag: 'work',
      searchQuery: '',
      sortOrder: 'updatedAt',
      pinUnlocked: true,
    });
    expect(activeInWork.map(n => n.id)).toEqual(['n_work']);

    // Trash must ignore activeSectionId and activeTag so n_personal appears immediately.
    const inTrashWithFilters = filterNotes(afterTrash, {
      quickFilter: 'trash',
      activeSectionId: 'sec_work',
      activeTag: 'work',
      searchQuery: '',
      sortOrder: 'updatedAt',
      pinUnlocked: true,
    });
    expect(inTrashWithFilters.map(n => n.id)).toEqual(['n_personal']);

    // Search query still filters Trash results.
    const inTrashSearched = filterNotes(afterTrash, {
      quickFilter: 'trash',
      activeSectionId: 'sec_work',
      activeTag: 'work',
      searchQuery: 'nomatch',
      sortOrder: 'updatedAt',
      pinUnlocked: true,
    });
    expect(inTrashSearched).toEqual([]);
  });

  it('preserves deletedAt during stale updateNote patches; only restore clears deletedAt', () => {
    const note = makeNote({ id: 'n1' });
    const trashedAt = '2026-12-23T12:05:00.000Z';
    const [trashed] = trashNoteInList([note], 'n1', trashedAt);

    const afterStaleEdit = applyNotePatch(
      trashed,
      { title: 'Late autosave title', blocks: [{ id: 'b1', type: 'text', content: 'Updated body' }] },
      '2026-12-23T12:05:01.000Z'
    );
    expect(afterStaleEdit.deletedAt).toBe(trashedAt);
    expect(afterStaleEdit.title).toBe('Late autosave title');

    const [restored] = restoreNoteInList([afterStaleEdit], 'n1');
    expect(restored.deletedAt).toBeNull();
  });

  it('includes deleted_at in create payload only when set', () => {
    const activePayload = noteToCreatePayload(makeNote({ deletedAt: null }));
    expect('deleted_at' in activePayload).toBe(false);

    const trashedAt = '2026-12-23T12:10:00.000Z';
    const trashedPayload = noteToCreatePayload(makeNote({ deletedAt: trashedAt }));
    expect(trashedPayload.deleted_at).toBe(trashedAt);
  });

  it('prevents an overlapping sync snapshot from overwriting an in-flight trashed note', () => {
    const serverStale = makeNote({ id: 'n1', deletedAt: null });
    const otherServerNote = makeNote({ id: 'n2', title: 'From other device', deletedAt: '2026-12-23T11:00:00.000Z' });
    const localTrashed = makeNote({ id: 'n1', deletedAt: '2026-12-23T12:15:00.000Z' });

    const merged = mergeSyncedNotes([serverStale, otherServerNote], [localTrashed], {
      queuedCreateIds: new Set(),
      queuedUpdateIds: new Set(),
      queuedDeleteIds: new Set(),
      protectedIds: new Set(['n1']),
    });

    const n1 = merged.find(n => n.id === 'n1');
    const n2 = merged.find(n => n.id === 'n2');
    expect(n1?.deletedAt).toBe('2026-12-23T12:15:00.000Z');
    expect(n2?.deletedAt).toBe('2026-12-23T11:00:00.000Z');
  });

  it('does not resurrect a permanently deleted note during an overlapping sync', () => {
    const serverStillHasIt = makeNote({ id: 'n_del', deletedAt: '2026-12-23T10:00:00.000Z' });
    const merged = mergeSyncedNotes([serverStillHasIt], [], {
      queuedCreateIds: new Set(),
      queuedUpdateIds: new Set(),
      queuedDeleteIds: new Set(),
      protectedIds: new Set(['n_del']),
    });
    expect(merged).toEqual([]);
  });
});
