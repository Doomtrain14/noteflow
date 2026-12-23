import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import type { RecordModel } from 'pocketbase';
import { db, type QueuedOp } from '../lib/db';
import { pb } from '../lib/pocketbase';
import type { Block, FileBlock, Note, NoteColor, PhotoBlock, QuickFilter, Section, SortOrder } from '../types';
import { isRemoteNewer, timestampMs, toIsoTimestamp } from '../utils/dates';
import {
  applyNotePatch,
  filterNotes,
  mergeSyncedNotes,
  noteToCreatePayload,
  restoreNoteInList,
  trashNoteInList,
  type NoteContentPatch,
} from '../utils/notesState';
import { classifyRequestError, retryDelayMs } from '../utils/sync';
import { useAuth } from './AuthContext';

interface NoteRecord extends RecordModel {
  user: string;
  title: string;
  blocks: Block[];
  tags: string[];
  color: string;
  is_pinned: boolean;
  locked: boolean;
  section: string;
  deleted_at: string | null;
  share_token: string | null;
  share_can_edit: boolean;
}

interface SectionRecord extends RecordModel {
  user: string;
  name: string;
}

export type NotePatch = NoteContentPatch;

type SyncResult = { ok: boolean; message: string };
type QueueInput = Omit<QueuedOp, 'id' | 'queuedAt'>;

interface NotesCtx {
  notes: Note[];
  trashedNotes: Note[];
  lockedNotes: Note[];
  sections: Section[];
  allTags: { tag: string; count: number }[];
  filteredNotes: Note[];
  activeNoteId: string | null;
  activeNote: Note | null;
  isLoading: boolean;
  isOffline: boolean;
  syncStatus: 'idle' | 'syncing' | 'saved' | 'offline';
  pendingOpsCount: number;
  searchQuery: string;
  quickFilter: QuickFilter;
  sortOrder: SortOrder;
  activeSectionId: string | null;
  activeTag: string | null;
  setActiveNoteId: (id: string | null) => void;
  setSearchQuery: (q: string) => void;
  setQuickFilter: (f: QuickFilter) => void;
  setSortOrder: (s: SortOrder) => void;
  setActiveSectionId: (id: string | null) => void;
  setActiveTag: (tag: string | null) => void;
  createNote: (opts?: { sectionId?: string | null; tag?: string | null; locked?: boolean; initialBlock?: Block }) => Promise<string>;
  updateNote: (id: string, patch: NotePatch) => void;
  deleteNote: (id: string) => Promise<void>;
  restoreNote: (id: string) => void;
  permanentlyDeleteNote: (id: string) => Promise<void>;
  emptyTrash: () => Promise<void>;
  togglePin: (id: string) => void;
  toggleLock: (id: string) => void;
  shareNote: (id: string) => Promise<string>;
  unshareNote: (id: string) => void;
  setShareCanEdit: (id: string, canEdit: boolean) => void;
  uploadPhoto: (file: File) => Promise<{ url: string; storagePath: string }>;
  uploadAttachment: (file: File) => Promise<Omit<FileBlock, 'id'>>;
  createSection: (name: string) => Promise<Section>;
  renameSection: (id: string, name: string) => void;
  deleteSection: (id: string) => Promise<void>;
  syncNow: () => Promise<SyncResult>;
}

const NotesContext = createContext<NotesCtx | null>(null);

function makeId(): string {
  return crypto.randomUUID();
}

function parseJsonArray<T>(v: unknown): T[] {
  if (Array.isArray(v)) return v as T[];
  if (typeof v === 'string' && v) {
    try {
      const parsed = JSON.parse(v);
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  }
  return [];
}

function mapNote(r: NoteRecord): Note {
  const updatedAt = toIsoTimestamp(r.updated);
  return {
    id: r.id,
    userId: typeof r.user === 'string' ? r.user : '',
    title: r.title ?? '',
    blocks: parseJsonArray<Block>(r.blocks),
    tags: parseJsonArray<string>(r.tags),
    color: ((r.color as NoteColor) || 'default'),
    isPinned: Boolean(r.is_pinned),
    isLocked: Boolean(r.locked),
    sectionId: r.section || null,
    shareToken: r.share_token || null,
    shareCanEdit: Boolean(r.share_can_edit),
    deletedAt: r.deleted_at || null,
    createdAt: toIsoTimestamp(r.created),
    updatedAt,
    serverUpdatedAt: updatedAt || undefined,
  };
}

function mapSection(r: SectionRecord): Section {
  return {
    id: r.id,
    name: r.name,
    userId: typeof r.user === 'string' ? r.user : '',
    createdAt: toIsoTimestamp(r.created),
  };
}

/** Server-acknowledged timestamps for a note, or null when the response is older than what we already have. */
function serverTimestampPatch(note: Note, rec: { created?: string; updated?: string }) {
  const updatedAt = toIsoTimestamp(rec.updated);
  if (!updatedAt) return null;
  const known = timestampMs(note.serverUpdatedAt);
  if (known !== null && known > Date.parse(updatedAt)) return null;
  return { updatedAt, createdAt: toIsoTimestamp(rec.created) || note.createdAt, serverUpdatedAt: updatedAt };
}

export function NotesProvider({ children }: { children: ReactNode }) {
  const { user, pinUnlocked, imageCompression } = useAuth();
  const [allNotes, setAllNotes] = useState<Note[]>([]);
  const [sections, setSections] = useState<Section[]>([]);
  const [activeNoteId, setActiveNoteId] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(!!user);
  const [isOffline, setIsOffline] = useState(typeof navigator !== 'undefined' ? !navigator.onLine : false);
  const [syncStatus, setSyncStatus] = useState<'idle' | 'syncing' | 'saved' | 'offline'>('idle');
  const [pendingOpsCount, setPendingOpsCount] = useState(0);
  const [searchQuery, setSearchQuery] = useState('');
  const [quickFilter, setQuickFilterState] = useState<QuickFilter>('all');
  const [sortOrder, setSortOrder] = useState<SortOrder>('updatedAt');
  const [activeSectionId, setActiveSectionId] = useState<string | null>(null);
  const [activeTag, setActiveTag] = useState<string | null>(null);
  const prevUserIdRef = useRef<string | null>(null);
  const allNotesRef = useRef<Note[]>([]);
  allNotesRef.current = allNotes;
  const inFlightCountsRef = useRef<Map<string, number>>(new Map());
  const noteMutationEpochRef = useRef<Map<string, number>>(new Map());
  const globalEpochRef = useRef(0);
  const syncInFlight = useRef<Promise<SyncResult> | null>(null);
  const syncNowRef = useRef<() => Promise<SyncResult>>(async () => ({ ok: false, message: '' }));
  const needsRetryRef = useRef(false);
  needsRetryRef.current = isOffline || pendingOpsCount > 0;

  const beginNoteMutation = useCallback((id: string) => {
    inFlightCountsRef.current.set(id, (inFlightCountsRef.current.get(id) ?? 0) + 1);
    globalEpochRef.current += 1;
    noteMutationEpochRef.current.set(id, globalEpochRef.current);
  }, []);

  const endNoteMutation = useCallback((id: string) => {
    const remaining = (inFlightCountsRef.current.get(id) ?? 1) - 1;
    if (remaining <= 0) inFlightCountsRef.current.delete(id);
    else inFlightCountsRef.current.set(id, remaining);
  }, []);

  const setQuickFilter = useCallback(
    (next: QuickFilter) => {
      setQuickFilterState(next);
      if (next === 'trash' && user) {
        void syncNowRef.current();
      }
    },
    [user]
  );

  const markOffline = useCallback(() => {
    setIsOffline(true);
    setSyncStatus('offline');
  }, []);

  const enqueue = useCallback(async (op: QueueInput) => {
    const queuedAt = new Date().toISOString();
    const all = await db.queue.toArray();

    if (op.type === 'update') {
      const existing = all.find(
        q => q.recordId === op.recordId && q.collection === op.collection && (q.type === 'create' || q.type === 'update')
      );
      if (existing?.id !== undefined) {
        await db.queue.update(existing.id, {
          payload: { ...existing.payload, ...op.payload },
          // Keep the oldest acknowledged base so conflict detection compares against what the user started from.
          baseUpdatedAt: existing.type === 'update' ? existing.baseUpdatedAt ?? op.baseUpdatedAt : undefined,
          queuedAt,
        });
        setPendingOpsCount(await db.queue.count());
        return;
      }
    }

    if (op.type === 'delete') {
      const existingCreate = all.find(
        q => q.recordId === op.recordId && q.collection === op.collection && q.type === 'create'
      );
      if (existingCreate) {
        const ids = all
          .filter(q => q.recordId === op.recordId && q.collection === op.collection)
          .map(q => q.id!);
        await db.queue.bulkDelete(ids);
        setPendingOpsCount(await db.queue.count());
        return;
      }
      const stale = all
        .filter(q => q.recordId === op.recordId && q.collection === op.collection && q.type === 'update')
        .map(q => q.id!);
      if (stale.length > 0) await db.queue.bulkDelete(stale);
    }

    await db.queue.add({ ...op, queuedAt });
    setPendingOpsCount(await db.queue.count());
  }, []);

  const applyServerTimestamps = useCallback((rec: { id: string; created?: string; updated?: string }) => {
    setAllNotes(prev =>
      prev.map(n => {
        if (n.id !== rec.id) return n;
        const patch = serverTimestampPatch(n, rec);
        return patch ? { ...n, ...patch } : n;
      })
    );
    void db.notes
      .where('id')
      .equals(rec.id)
      .modify(n => {
        const patch = serverTimestampPatch(n, rec);
        if (patch) Object.assign(n, patch);
      })
      .catch(() => {});
  }, []);

  /** Abort/cancel is ignored and HTTP errors are not connectivity problems; only real network failures queue the op. */
  const handleWriteFailure = useCallback(
    async (err: unknown, queueOp?: QueueInput) => {
      const kind = classifyRequestError(err);
      if (kind === 'offline') {
        markOffline();
        if (queueOp) await enqueue(queueOp);
        return;
      }
      if (kind === 'http') setIsOffline(false);
      setSyncStatus('idle');
    },
    [enqueue, markOffline]
  );

  const pushNoteUpdate = useCallback(
    async (id: string, body: Record<string, unknown>, baseUpdatedAt?: string) => {
      const queueOp: QueueInput = { type: 'update', collection: 'notes', recordId: id, payload: body, baseUpdatedAt };
      beginNoteMutation(id);
      try {
        // Earlier edits still waiting in the queue must reach the server first, so merge and flush in order.
        const queuedForNote = await db.queue.where('recordId').equals(id).count().catch(() => 0);
        if (queuedForNote > 0) {
          await enqueue(queueOp);
          void syncNowRef.current();
          return;
        }
        setSyncStatus('syncing');
        const rec = await pb.collection('notes').update<NoteRecord>(id, body);
        applyServerTimestamps(rec);
        setIsOffline(false);
        setSyncStatus('saved');
      } catch (err) {
        await handleWriteFailure(err, queueOp);
      } finally {
        endNoteMutation(id);
      }
    },
    [applyServerTimestamps, beginNoteMutation, endNoteMutation, enqueue, handleWriteFailure]
  );

  const flushQueue = useCallback(async (): Promise<'ok' | 'offline' | 'aborted'> => {
    const ops = await db.queue.orderBy('id').toArray();
    let outcome: 'ok' | 'offline' | 'aborted' = 'ok';
    for (const op of ops) {
      try {
        if (op.type === 'create') {
          const rec = await pb.collection(op.collection).create(op.payload);
          if (op.collection === 'notes') applyServerTimestamps(rec);
        } else if (op.type === 'update') {
          if (op.collection === 'notes' && op.baseUpdatedAt && user) {
            let remote: NoteRecord | null = null;
            try {
              remote = await pb.collection('notes').getOne<NoteRecord>(op.recordId);
            } catch (err) {
              // 404 etc. → fall through to the plain update; connectivity problems abort the flush.
              if (classifyRequestError(err) !== 'http') throw err;
            }
            const localNote = allNotesRef.current.find(n => n.id === op.recordId);
            if (remote && localNote && isRemoteNewer(remote.updated, op.baseUpdatedAt)) {
              await pb.collection('notes').create(
                noteToCreatePayload({
                  ...localNote,
                  id: makeId(),
                  userId: user.id,
                  title: `${localNote.title || 'Untitled'} (Conflict Copy)`,
                  isPinned: false,
                })
              );
              await db.queue.delete(op.id!);
              continue;
            }
          }
          const rec = await pb.collection(op.collection).update(op.recordId, op.payload);
          if (op.collection === 'notes') applyServerTimestamps(rec);
        } else if (op.type === 'delete') {
          await pb.collection(op.collection).delete(op.recordId);
        }
        await db.queue.delete(op.id!);
      } catch (err) {
        const kind = classifyRequestError(err);
        if (kind === 'offline') {
          outcome = 'offline';
          break;
        }
        if (kind === 'abort') {
          outcome = 'aborted';
          break;
        }
        // The server rejected this op (validation, missing record…); retrying would never succeed.
        await db.queue.delete(op.id!);
      }
    }
    setPendingOpsCount(await db.queue.count());
    return outcome;
  }, [applyServerTimestamps, user]);

  const runSync = useCallback(async (): Promise<SyncResult> => {
    if (!user) return { ok: false, message: 'Not signed in.' };
    setSyncStatus('syncing');
    try {
      const flushed = await flushQueue();
      if (flushed === 'offline') {
        markOffline();
        return { ok: false, message: "Can't reach the server — retrying automatically." };
      }
      if (flushed === 'aborted') {
        setSyncStatus('idle');
        return { ok: false, message: 'Sync was interrupted — retrying.' };
      }
      const syncStartEpoch = globalEpochRef.current;
      const [noteRecords, sectionRecords] = await Promise.all([
        pb.collection('notes').getFullList<NoteRecord>({ filter: `user = '${user.id}'` }),
        pb.collection('sections').getFullList<SectionRecord>({ filter: `user = '${user.id}'` }),
      ]);
      const serverNotes = noteRecords.map(mapNote);
      const serverSections = sectionRecords.map(mapSection);

      const remaining = await db.queue.toArray();
      const queuedCreateIds = new Set(
        remaining.filter(q => q.type === 'create' && q.collection === 'notes').map(q => q.recordId)
      );
      const queuedUpdateIds = new Set(
        remaining.filter(q => q.type === 'update' && q.collection === 'notes').map(q => q.recordId)
      );
      const queuedDeleteIds = new Set(
        remaining.filter(q => q.type === 'delete' && q.collection === 'notes').map(q => q.recordId)
      );
      const protectedIds = new Set<string>(inFlightCountsRef.current.keys());
      for (const [id, epoch] of noteMutationEpochRef.current.entries()) {
        if (epoch > syncStartEpoch) protectedIds.add(id);
      }

      const cachedNotes = await db.notes.where('userId').equals(user.id).toArray().catch(() => [] as Note[]);
      const currentLocal = allNotesRef.current;
      const currentIds = new Set(currentLocal.map(n => n.id));
      const localCandidates = [
        ...currentLocal,
        ...cachedNotes.filter(n => !currentIds.has(n.id) && queuedCreateIds.has(n.id)),
      ];

      const merged = mergeSyncedNotes(serverNotes, localCandidates, {
        queuedCreateIds,
        queuedUpdateIds,
        queuedDeleteIds,
        protectedIds,
      });

      allNotesRef.current = merged;
      setAllNotes(merged);
      setSections(serverSections);
      setIsOffline(false);
      setSyncStatus('saved');
      const safeServerNotes = serverNotes.filter(
        sn => !protectedIds.has(sn.id) && !queuedUpdateIds.has(sn.id) && !queuedDeleteIds.has(sn.id)
      );
      await db.notes.bulkPut(safeServerNotes).catch(() => {});
      await db.sections.bulkPut(serverSections).catch(() => {});
      return { ok: true, message: `Synced ${serverNotes.length} notes` };
    } catch (err) {
      const kind = classifyRequestError(err);
      if (kind === 'offline') {
        markOffline();
        return { ok: false, message: "Can't reach the server — retrying automatically." };
      }
      setSyncStatus('idle');
      if (kind === 'abort') return { ok: false, message: 'Sync was interrupted — retrying.' };
      setIsOffline(false);
      return { ok: false, message: 'Sync failed — the server returned an error.' };
    }
  }, [flushQueue, markOffline, user]);

  // Overlapping triggers (pull, retry timer, `online`, visibility) share one in-flight sync.
  const syncNow = useCallback((): Promise<SyncResult> => {
    if (syncInFlight.current) return syncInFlight.current;
    const run = runSync().finally(() => {
      syncInFlight.current = null;
    });
    syncInFlight.current = run;
    return run;
  }, [runSync]);
  syncNowRef.current = syncNow;

  // Clear local cache when logging out
  useEffect(() => {
    if (!user && prevUserIdRef.current) {
      void db.notes.clear().catch(() => {});
      void db.sections.clear().catch(() => {});
      void db.queue.clear().catch(() => {});
      setAllNotes([]);
      setSections([]);
      setActiveNoteId(null);
      setPendingOpsCount(0);
    }
    prevUserIdRef.current = user?.id ?? null;
  }, [user]);

  // Connectivity + foreground listeners
  useEffect(() => {
    if (!user) return;
    let hiddenAt = 0;
    const onOnline = () => void syncNow();
    const onOffline = () => markOffline();
    const onVisibility = () => {
      if (document.visibilityState === 'hidden') {
        hiddenAt = Date.now();
        return;
      }
      const away = hiddenAt ? Date.now() - hiddenAt : 0;
      if (needsRetryRef.current || away > 60_000) void syncNow();
    };
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [user, syncNow, markOffline]);

  // Auto-recover: while offline or with queued changes, retry with backoff (5 s → 10 s → 20 s → … 60 s).
  const needsRetry = isOffline || pendingOpsCount > 0;
  useEffect(() => {
    if (!user || !needsRetry) return;
    let attempt = 0;
    let timer = 0;
    let cancelled = false;
    const schedule = () => {
      timer = window.setTimeout(async () => {
        if (cancelled) return;
        attempt += 1;
        await syncNow();
        if (!cancelled) schedule();
      }, retryDelayMs(attempt));
    };
    schedule();
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [user, needsRetry, syncNow]);

  // Initial load: IndexedDB cache first, then PocketBase server
  useEffect(() => {
    if (!user) {
      setIsLoading(false);
      return;
    }
    setIsLoading(true);
    void Promise.all([
      db.notes.where('userId').equals(user.id).toArray(),
      db.sections.where('userId').equals(user.id).toArray(),
      db.queue.count(),
    ]).then(([cachedNotes, cachedSections, qCount]) => {
      if (cachedNotes.length > 0) {
        setAllNotes(cachedNotes);
        setIsLoading(false);
      }
      if (cachedSections.length > 0) setSections(cachedSections);
      setPendingOpsCount(qCount);
    });

    void syncNow().finally(() => setIsLoading(false));
  }, [user, syncNow]);

  // Realtime SSE subscriptions
  useEffect(() => {
    if (!user) return;
    void pb.collection('notes').subscribe<NoteRecord>('*', e => {
      if (e.record.user !== user.id) return;
      if (inFlightCountsRef.current.has(e.record.id)) return;
      if (e.action === 'create') {
        const incoming = mapNote(e.record);
        setAllNotes(prev => (prev.some(n => n.id === incoming.id) ? prev : [incoming, ...prev]));
        void db.notes.put(incoming).catch(() => {});
      } else if (e.action === 'update') {
        const updated = mapNote(e.record);
        setAllNotes(prev => prev.map(n => (n.id === updated.id ? updated : n)));
        void db.notes.put(updated).catch(() => {});
      } else if (e.action === 'delete') {
        setAllNotes(prev => prev.filter(n => n.id !== e.record.id));
        void db.notes.delete(e.record.id).catch(() => {});
      }
    });
    void pb.collection('sections').subscribe<SectionRecord>('*', e => {
      if (e.record.user !== user.id) return;
      if (e.action === 'create') {
        const incoming = mapSection(e.record);
        setSections(prev => (prev.some(s => s.id === incoming.id) ? prev : [...prev, incoming]));
        void db.sections.put(incoming).catch(() => {});
      } else if (e.action === 'update') {
        const updated = mapSection(e.record);
        setSections(prev => prev.map(s => (s.id === updated.id ? updated : s)));
        void db.sections.put(updated).catch(() => {});
      } else if (e.action === 'delete') {
        setSections(prev => prev.filter(s => s.id !== e.record.id));
        void db.sections.delete(e.record.id).catch(() => {});
      }
    });
    return () => {
      void pb.collection('notes').unsubscribe('*');
      void pb.collection('sections').unsubscribe('*');
    };
  }, [user]);

  const createNote = useCallback(
    async (opts?: { sectionId?: string | null; tag?: string | null; locked?: boolean; initialBlock?: Block }) => {
      if (!user) throw new Error('Not signed in');
      const id = makeId();
      const now = new Date().toISOString();
      const initialBlocks: Block[] = opts?.initialBlock
        ? [opts.initialBlock]
        : [{ id: makeId(), type: 'text', content: '' }];
      const sectionId = opts?.sectionId !== undefined ? opts.sectionId : activeSectionId;
      const tags = opts?.tag ? [opts.tag] : activeTag ? [activeTag] : [];
      const newNote: Note = {
        id,
        userId: user.id,
        title: '',
        blocks: initialBlocks,
        tags,
        color: 'default',
        isPinned: false,
        isLocked: Boolean(opts?.locked),
        sectionId,
        shareToken: null,
        shareCanEdit: false,
        deletedAt: null,
        createdAt: now,
        updatedAt: now,
      };
      setAllNotes(prev => {
        const next = [newNote, ...prev];
        allNotesRef.current = next;
        return next;
      });
      setActiveNoteId(id);
      void db.notes.put(newNote).catch(() => {});

      const payload = noteToCreatePayload(newNote);
      beginNoteMutation(id);
      setSyncStatus('syncing');
      try {
        const rec = await pb.collection('notes').create<NoteRecord>(payload);
        applyServerTimestamps(rec);
        setIsOffline(false);
        setSyncStatus('saved');
      } catch (err) {
        await handleWriteFailure(err, { type: 'create', collection: 'notes', recordId: id, payload });
      } finally {
        endNoteMutation(id);
      }
      return id;
    },
    [user, activeSectionId, activeTag, applyServerTimestamps, beginNoteMutation, endNoteMutation, handleWriteFailure]
  );

  const updateNote = useCallback(
    (id: string, patch: NotePatch) => {
      const existing = allNotesRef.current.find(n => n.id === id);
      const baseUpdatedAt = existing?.serverUpdatedAt || existing?.updatedAt || undefined;
      const now = new Date().toISOString();

      setAllNotes(prev => {
        const next = prev.map(n => (n.id !== id ? n : applyNotePatch(n, patch, now)));
        allNotesRef.current = next;
        return next;
      });

      const pbBody: Record<string, unknown> = {};
      if (patch.title !== undefined) pbBody.title = patch.title;
      if (patch.blocks !== undefined) pbBody.blocks = patch.blocks;
      if (patch.tags !== undefined) pbBody.tags = patch.tags;
      if (patch.color !== undefined) pbBody.color = patch.color;
      if (patch.isPinned !== undefined) pbBody.is_pinned = patch.isPinned;
      if (patch.isLocked !== undefined) pbBody.locked = patch.isLocked;
      if (patch.sectionId !== undefined) pbBody.section = patch.sectionId || null;

      void db.notes
        .where('id')
        .equals(id)
        .modify(n => {
          const patched = applyNotePatch(n, patch, now);
          Object.assign(n, patched);
        })
        .catch(() => {});

      void pushNoteUpdate(id, pbBody, baseUpdatedAt);
    },
    [pushNoteUpdate]
  );

  const deleteNote = useCallback(
    async (id: string) => {
      const deletedAt = new Date().toISOString();
      setAllNotes(prev => {
        const next = trashNoteInList(prev, id, deletedAt);
        allNotesRef.current = next;
        return next;
      });
      setActiveNoteId(curr => (curr === id ? null : curr));
      void db.notes.where('id').equals(id).modify({ deletedAt }).catch(() => {});
      await pushNoteUpdate(id, { deleted_at: deletedAt });
    },
    [pushNoteUpdate]
  );

  const restoreNote = useCallback(
    (id: string) => {
      setAllNotes(prev => {
        const next = restoreNoteInList(prev, id);
        allNotesRef.current = next;
        return next;
      });
      void db.notes.where('id').equals(id).modify({ deletedAt: null }).catch(() => {});
      void pushNoteUpdate(id, { deleted_at: null });
    },
    [pushNoteUpdate]
  );

  const permanentlyDeleteNote = useCallback(
    async (id: string) => {
      const note = allNotesRef.current.find(n => n.id === id);
      const photoIds = (note?.blocks ?? [])
        .filter((b): b is PhotoBlock => b.type === 'photo')
        .map(b => b.storagePath)
        .filter(Boolean);
      const fileIds = (note?.blocks ?? [])
        .filter((b): b is FileBlock => b.type === 'file')
        .map(b => b.storagePath)
        .filter(Boolean);
      beginNoteMutation(id);
      setAllNotes(prev => {
        const next = prev.filter(n => n.id !== id);
        allNotesRef.current = next;
        return next;
      });
      setActiveNoteId(curr => (curr === id ? null : curr));
      void db.notes.delete(id).catch(() => {});
      try {
        await Promise.allSettled([
          ...photoIds.map(pid => pb.collection('note_photos').delete(pid)),
          ...fileIds.map(fid => pb.collection('note_attachments').delete(fid)),
        ]);
        await pb.collection('notes').delete(id);
      } catch (err) {
        await handleWriteFailure(err, { type: 'delete', collection: 'notes', recordId: id, payload: {} });
      } finally {
        endNoteMutation(id);
      }
    },
    [beginNoteMutation, endNoteMutation, handleWriteFailure]
  );

  const emptyTrash = useCallback(async () => {
    const trashed = allNotesRef.current.filter(n => !!n.deletedAt);
    for (const n of trashed) {
      await permanentlyDeleteNote(n.id);
    }
  }, [permanentlyDeleteNote]);

  const togglePin = useCallback(
    (id: string) => {
      const n = allNotesRef.current.find(x => x.id === id);
      if (n) updateNote(id, { isPinned: !n.isPinned });
    },
    [updateNote]
  );

  const toggleLock = useCallback(
    (id: string) => {
      const n = allNotesRef.current.find(x => x.id === id);
      if (n) updateNote(id, { isLocked: !n.isLocked });
    },
    [updateNote]
  );

  const shareNote = useCallback(
    async (id: string) => {
      const token = makeId();
      setAllNotes(prev => prev.map(n => (n.id === id ? { ...n, shareToken: token } : n)));
      void db.notes.where('id').equals(id).modify({ shareToken: token }).catch(() => {});
      await pushNoteUpdate(id, { share_token: token });
      return token;
    },
    [pushNoteUpdate]
  );

  const unshareNote = useCallback(
    (id: string) => {
      setAllNotes(prev => prev.map(n => (n.id === id ? { ...n, shareToken: null, shareCanEdit: false } : n)));
      void db.notes.where('id').equals(id).modify({ shareToken: null, shareCanEdit: false }).catch(() => {});
      void pushNoteUpdate(id, { share_token: null, share_can_edit: false });
    },
    [pushNoteUpdate]
  );

  const setShareCanEdit = useCallback(
    (id: string, canEdit: boolean) => {
      setAllNotes(prev => prev.map(n => (n.id === id ? { ...n, shareCanEdit: canEdit } : n)));
      void db.notes.where('id').equals(id).modify({ shareCanEdit: canEdit }).catch(() => {});
      void pushNoteUpdate(id, { share_can_edit: canEdit });
    },
    [pushNoteUpdate]
  );

  const uploadPhoto = useCallback(
    async (file: File) => {
      if (!user) throw new Error('Not signed in');
      let uploadFile = file;
      if (imageCompression !== 'none' && file.type.startsWith('image/')) {
        const qualityMap = { '90': { q: 0.9, max: 3840 }, '80': { q: 0.8, max: 2048 }, '70': { q: 0.7, max: 1600 } };
        const cfg = qualityMap[imageCompression];
        uploadFile = await new Promise<File>(resolve => {
          const img = new window.Image();
          const objUrl = URL.createObjectURL(file);
          img.onload = () => {
            URL.revokeObjectURL(objUrl);
            let w = img.width;
            let h = img.height;
            if (w > cfg.max || h > cfg.max) {
              if (w >= h) {
                h = Math.round((h * cfg.max) / w);
                w = cfg.max;
              } else {
                w = Math.round((w * cfg.max) / h);
                h = cfg.max;
              }
            }
            const canvas = document.createElement('canvas');
            canvas.width = w;
            canvas.height = h;
            const ctx = canvas.getContext('2d');
            if (!ctx) return resolve(file);
            ctx.drawImage(img, 0, 0, w, h);
            canvas.toBlob(
              blob => {
                if (!blob) return resolve(file);
                resolve(new File([blob], file.name.replace(/\.[^.]+$/, '.jpg'), { type: 'image/jpeg' }));
              },
              'image/jpeg',
              cfg.q
            );
          };
          img.onerror = () => {
            URL.revokeObjectURL(objUrl);
            resolve(file);
          };
          img.src = objUrl;
        });
      }
      const fd = new FormData();
      fd.append('user', user.id);
      fd.append('image', uploadFile);
      const record = await pb.collection('note_photos').create(fd);
      const url = pb.files.getURL(record, record.image as string);
      return { url, storagePath: record.id };
    },
    [user, imageCompression]
  );

  const uploadAttachment = useCallback(
    async (file: File): Promise<Omit<FileBlock, 'id'>> => {
      if (!user) throw new Error('Not signed in');
      const fd = new FormData();
      fd.append('user', user.id);
      fd.append('file', file);
      fd.append('filename', file.name);
      fd.append('mime_type', file.type || 'application/octet-stream');
      fd.append('size', String(file.size));
      const record = await pb.collection('note_attachments').create(fd);
      const url = pb.files.getURL(record, record.file as string);
      return {
        type: 'file',
        url,
        storagePath: record.id,
        filename: file.name,
        mimeType: file.type || 'application/octet-stream',
        size: file.size,
      };
    },
    [user]
  );

  const createSection = useCallback(
    async (name: string): Promise<Section> => {
      if (!user) throw new Error('Not signed in');
      const id = makeId();
      const now = new Date().toISOString();
      const sec: Section = { id, name: name.trim(), userId: user.id, createdAt: now };
      setSections(prev => [...prev, sec]);
      void db.sections.put(sec).catch(() => {});
      const payload = { id, user: user.id, name: sec.name };
      try {
        const rec = await pb.collection('sections').create<SectionRecord>(payload);
        const mapped = mapSection(rec);
        setSections(prev => prev.map(s => (s.id === id ? mapped : s)));
        void db.sections.put(mapped).catch(() => {});
        return mapped;
      } catch (err) {
        if (classifyRequestError(err) === 'offline') {
          markOffline();
          await enqueue({ type: 'create', collection: 'sections', recordId: id, payload });
          return sec;
        }
        setSections(prev => prev.filter(s => s.id !== id));
        throw err;
      }
    },
    [user, enqueue, markOffline]
  );

  const renameSection = useCallback(
    (id: string, name: string) => {
      const trimmed = name.trim();
      if (!trimmed) return;
      setSections(prev => prev.map(s => (s.id === id ? { ...s, name: trimmed } : s)));
      void db.sections.where('id').equals(id).modify({ name: trimmed }).catch(() => {});
      void pb
        .collection('sections')
        .update(id, { name: trimmed })
        .catch(err =>
          handleWriteFailure(err, { type: 'update', collection: 'sections', recordId: id, payload: { name: trimmed } })
        );
    },
    [handleWriteFailure]
  );

  const deleteSection = useCallback(
    async (id: string) => {
      const affected = allNotesRef.current.filter(n => n.sectionId === id);
      setAllNotes(prev => prev.map(n => (n.sectionId === id ? { ...n, sectionId: null } : n)));
      if (activeSectionId === id) setActiveSectionId(null);
      setSections(prev => prev.filter(s => s.id !== id));
      void db.notes.where('sectionId').equals(id).modify({ sectionId: null }).catch(() => {});
      void db.sections.delete(id).catch(() => {});
      await Promise.allSettled([
        ...affected.map(n => pb.collection('notes').update(n.id, { section: null })),
        pb.collection('sections').delete(id),
      ]);
    },
    [activeSectionId]
  );

  const notes = useMemo(() => allNotes.filter(n => !n.deletedAt), [allNotes]);
  const trashedNotes = useMemo(() => allNotes.filter(n => !!n.deletedAt), [allNotes]);
  const lockedNotes = useMemo(() => notes.filter(n => n.isLocked), [notes]);

  const allTags = useMemo(() => {
    const counts = new Map<string, number>();
    for (const n of notes) {
      if (n.isLocked && !pinUnlocked) continue;
      for (const t of n.tags) {
        counts.set(t, (counts.get(t) ?? 0) + 1);
      }
    }
    return [...counts.entries()]
      .map(([tag, count]) => ({ tag, count }))
      .sort((a, b) => b.count - a.count || a.tag.localeCompare(b.tag));
  }, [notes, pinUnlocked]);

  const filteredNotes = useMemo(
    () =>
      filterNotes(allNotes, {
        quickFilter,
        activeSectionId,
        activeTag,
        searchQuery,
        sortOrder,
        pinUnlocked,
      }),
    [allNotes, quickFilter, activeSectionId, activeTag, searchQuery, sortOrder, pinUnlocked]
  );

  const activeNote = useMemo(() => allNotes.find(n => n.id === activeNoteId) ?? null, [allNotes, activeNoteId]);

  return (
    <NotesContext.Provider
      value={{
        notes,
        trashedNotes,
        lockedNotes,
        sections,
        allTags,
        filteredNotes,
        activeNoteId,
        activeNote,
        isLoading,
        isOffline,
        syncStatus,
        pendingOpsCount,
        searchQuery,
        quickFilter,
        sortOrder,
        activeSectionId,
        activeTag,
        setActiveNoteId,
        setSearchQuery,
        setQuickFilter,
        setSortOrder,
        setActiveSectionId,
        setActiveTag,
        createNote,
        updateNote,
        deleteNote,
        restoreNote,
        permanentlyDeleteNote,
        emptyTrash,
        togglePin,
        toggleLock,
        shareNote,
        unshareNote,
        setShareCanEdit,
        uploadPhoto,
        uploadAttachment,
        createSection,
        renameSection,
        deleteSection,
        syncNow,
      }}
    >
      {children}
    </NotesContext.Provider>
  );
}

export function useNotes() {
  const ctx = useContext(NotesContext);
  if (!ctx) throw new Error('useNotes must be inside NotesProvider');
  return ctx;
}
