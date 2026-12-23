import type { Block, Note, NoteColor, QuickFilter, SortOrder } from '../types';
import { extractPlainText, hasAttachments, hasChecklists } from './markdown';
import { sortNotes } from './noteGrouping';

export interface NoteContentPatch {
  title?: string;
  blocks?: Block[];
  tags?: string[];
  color?: NoteColor;
  isPinned?: boolean;
  isLocked?: boolean;
  sectionId?: string | null;
}

export interface FilterNotesOptions {
  quickFilter: QuickFilter;
  activeSectionId: string | null;
  activeTag: string | null;
  searchQuery: string;
  sortOrder: SortOrder;
  pinUnlocked: boolean;
}

export interface MergeSyncedNotesOptions {
  queuedCreateIds: Set<string>;
  queuedUpdateIds: Set<string>;
  queuedDeleteIds: Set<string>;
  protectedIds: Set<string>;
}

/**
 * Trash ignores folder/tag scope filters so trashed notes are always immediately visible
 * across the account while still honoring search.
 */
export function filterNotes(allNotes: Note[], opts: FilterNotesOptions): Note[] {
  const { quickFilter, activeSectionId, activeTag, searchQuery, sortOrder, pinUnlocked } = opts;
  const isTrash = quickFilter === 'trash';
  const source = allNotes.filter(n => (isTrash ? !!n.deletedAt : !n.deletedAt));
  const q = searchQuery.trim().toLowerCase();

  const matches = source.filter(n => {
    if (!isTrash) {
      if (quickFilter === 'pinned' && !n.isPinned) return false;
      if (quickFilter === 'checklists' && !hasChecklists(n)) return false;
      if (quickFilter === 'attachments' && !hasAttachments(n)) return false;
      if (activeSectionId && n.sectionId !== activeSectionId) return false;
      if (activeTag && !n.tags.includes(activeTag)) return false;
    }
    if (!q) return true;
    if (n.title.toLowerCase().includes(q)) return true;
    if (n.isLocked && !pinUnlocked) return false;
    if (n.tags.some(t => t.toLowerCase().includes(q))) return true;
    return extractPlainText(n.blocks).toLowerCase().includes(q);
  });

  return sortNotes(matches, sortOrder);
}

/**
 * Applies a regular content/metadata patch while always preserving an existing `deletedAt`.
 * Only an explicit restore clears `deletedAt`.
 */
export function applyNotePatch(note: Note, patch: NoteContentPatch, nowIso: string): Note {
  return {
    ...note,
    title: patch.title ?? note.title,
    blocks: patch.blocks ?? note.blocks,
    tags: patch.tags ?? note.tags,
    color: patch.color ?? note.color,
    isPinned: patch.isPinned ?? note.isPinned,
    isLocked: patch.isLocked ?? note.isLocked,
    sectionId: patch.sectionId !== undefined ? patch.sectionId : note.sectionId,
    deletedAt: note.deletedAt,
    updatedAt: nowIso,
  };
}

export function trashNoteInList(allNotes: Note[], id: string, deletedAtIso: string): Note[] {
  return allNotes.map(n => (n.id === id ? { ...n, deletedAt: deletedAtIso } : n));
}

export function restoreNoteInList(allNotes: Note[], id: string): Note[] {
  return allNotes.map(n => (n.id === id ? { ...n, deletedAt: null } : n));
}

export function noteToCreatePayload(note: Note): Record<string, unknown> {
  const payload: Record<string, unknown> = {
    id: note.id,
    user: note.userId,
    title: note.title,
    blocks: note.blocks,
    tags: note.tags,
    color: note.color,
    is_pinned: note.isPinned,
    locked: note.isLocked,
    section: note.sectionId || null,
  };
  if (note.deletedAt) {
    payload.deleted_at = note.deletedAt;
  }
  return payload;
}

/**
 * Merges freshly fetched server records with local state without allowing a stale sync
 * snapshot to clobber notes that have in-flight mutations or queued offline ops.
 */
export function mergeSyncedNotes(
  serverNotes: Note[],
  localNotes: Note[],
  opts: MergeSyncedNotesOptions
): Note[] {
  const { queuedCreateIds, queuedUpdateIds, queuedDeleteIds, protectedIds } = opts;
  const localById = new Map(localNotes.map(n => [n.id, n]));
  const result: Note[] = [];
  const seen = new Set<string>();

  for (const sn of serverNotes) {
    if (queuedDeleteIds.has(sn.id)) continue;
    if (protectedIds.has(sn.id) || queuedUpdateIds.has(sn.id)) {
      const local = localById.get(sn.id);
      if (local) {
        result.push(local);
        seen.add(local.id);
      }
      // If local is absent while protected, it was permanently deleted locally mid-sync.
      continue;
    }
    result.push(sn);
    seen.add(sn.id);
  }

  for (const local of localNotes) {
    if (seen.has(local.id) || queuedDeleteIds.has(local.id)) continue;
    if (queuedCreateIds.has(local.id) || protectedIds.has(local.id)) {
      result.push(local);
      seen.add(local.id);
    }
  }

  return result;
}
