import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { ClientResponseError, type RecordModel } from 'pocketbase';
import { db, type QueuedOp } from '../lib/db';
import { pb } from '../lib/pocketbase';
import type { Block, FileBlock, Note, NoteColor, PhotoBlock, QuickFilter, Section, SortOrder } from '../types';
import { extractPlainText, hasAttachments, hasChecklists } from '../utils/markdown';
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

export interface NotePatch {
  title?: string;
  blocks?: Block[];
  tags?: string[];
  color?: NoteColor;
  isPinned?: boolean;
  isLocked?: boolean;
  sectionId?: string | null;
}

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
  syncNow: () => Promise<{ ok: boolean; message: string }>;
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
    createdAt: r.created ?? new Date().toISOString(),
    updatedAt: r.updated ?? new Date().toISOString(),
  };
}

function mapSection(r: SectionRecord): Section {
  return {
    id: r.id,
    name: r.name,
    userId: typeof r.user === 'string' ? r.user : '',
    createdAt: r.created ?? new Date().toISOString(),
  };
}

function isNetworkErr(err: unknown): boolean {
  if (typeof navigator !== 'undefined' && !navigator.onLine) return true;
  if (err instanceof ClientResponseError && err.status === 0) return true;
  if (err instanceof TypeError) return true;
  return false;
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
  const [quickFilter, setQuickFilter] = useState<QuickFilter>('all');
  const [sortOrder, setSortOrder] = useState<SortOrder>('updatedAt');
  const [activeSectionId, setActiveSectionId] = useState<string | null>(null);
  const [activeTag, setActiveTag] = useState<string | null>(null);
  const prevUserIdRef = useRef<string | null>(null);
  const allNotesRef = useRef<Note[]>([]);
  allNotesRef.current = allNotes;

  const enqueue = useCallback(async (op: Omit<QueuedOp, 'id' | 'queuedAt'>) => {
    const queuedAt = new Date().toISOString();
    const all = await db.queue.toArray();

    if (op.type === 'update') {
      const existing = all.find(
        q => q.recordId === op.recordId && q.collection === op.collection && (q.type === 'create' || q.type === 'update')
      );
      if (existing?.id !== undefined) {
        await db.queue.update(existing.id, {
          payload: { ...existing.payload, ...op.payload },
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

  const flushQueue = useCallback(async () => {
    const ops = await db.queue.orderBy('id').toArray();
    for (const op of ops) {
      try {
        if (op.type === 'create') {
          await pb.collection(op.collection).create(op.payload);
        } else if (op.type === 'update') {
          // Conflict-copy check for notes edited while offline
          if (op.collection === 'notes' && op.baseUpdatedAt && user) {
            try {
              const remote = await pb.collection('notes').getOne<NoteRecord>(op.recordId);
              if (remote.updated && new Date(remote.updated).getTime() > new Date(op.baseUpdatedAt).getTime() + 1500) {
                const localNote = allNotesRef.current.find(n => n.id === op.recordId);
                if (localNote) {
                  const copyId = makeId();
                  await pb.collection('notes').create({
                    id: copyId,
                    user: user.id,
                    title: `${localNote.title || 'Untitled'} (Conflict Copy)`,
                    blocks: localNote.blocks,
                    tags: localNote.tags,
                    color: localNote.color,
                    is_pinned: false,
                    locked: localNote.isLocked,
                    section: localNote.sectionId || null,
                  });
                  await db.queue.delete(op.id!);
                  continue;
                }
              }
            } catch {
              // proceed with normal update if pre-check returns 404 or transient
            }
          }
          await pb.collection(op.collection).update(op.recordId, op.payload);
        } else if (op.type === 'delete') {
          await pb.collection(op.collection).delete(op.recordId);
        }
        await db.queue.delete(op.id!);
      } catch (err) {
        if (isNetworkErr(err)) break;
        await db.queue.delete(op.id!);
      }
    }
    setPendingOpsCount(await db.queue.count());
  }, [user]);

  const syncNow = useCallback(async (): Promise<{ ok: boolean; message: string }> => {
    if (!user) return { ok: false, message: 'Not signed in.' };
    setSyncStatus('syncing');
    try {
      await flushQueue();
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
      const localOnly = (await db.notes.where('userId').equals(user.id).toArray()).filter(n =>
        queuedCreateIds.has(n.id)
      );
      const merged = [...serverNotes, ...localOnly.filter(lo => !serverNotes.some(sn => sn.id === lo.id))];

      setAllNotes(merged);
      setSections(serverSections);
      setIsOffline(false);
      setSyncStatus('saved');
      await db.notes.bulkPut(serverNotes).catch(() => {});
      await db.sections.bulkPut(serverSections).catch(() => {});
      return { ok: true, message: `Synced ${serverNotes.length} notes` };
    } catch (err) {
      if (isNetworkErr(err)) {
        setIsOffline(true);
        setSyncStatus('offline');
      } else {
        setSyncStatus('idle');
      }
      return { ok: false, message: 'Sync failed — check server connection.' };
    }
  }, [flushQueue, user]);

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

  // Online/offline listeners
  useEffect(() => {
    const onOnline = () => {
      setIsOffline(false);
      void syncNow();
    };
    const onOffline = () => {
      setIsOffline(true);
      setSyncStatus('offline');
    };
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
    };
  }, [syncNow]);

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
      setAllNotes(prev => [newNote, ...prev]);
      setActiveNoteId(id);
      void db.notes.put(newNote).catch(() => {});

      const payload = {
        id,
        user: user.id,
        title: '',
        blocks: newNote.blocks,
        tags: newNote.tags,
        color: 'default',
        is_pinned: false,
        locked: newNote.isLocked,
        section: sectionId || null,
      };
      setSyncStatus('syncing');
      try {
        await pb.collection('notes').create<NoteRecord>(payload);
        setSyncStatus('saved');
      } catch (err) {
        if (isNetworkErr(err)) {
          setIsOffline(true);
          setSyncStatus('offline');
          await enqueue({ type: 'create', collection: 'notes', recordId: id, payload });
        } else {
          setSyncStatus('idle');
        }
      }
      return id;
    },
    [user, activeSectionId, activeTag, enqueue]
  );

  const updateNote = useCallback(
    (id: string, patch: NotePatch) => {
      const existing = allNotesRef.current.find(n => n.id === id);
      const baseUpdatedAt = existing?.updatedAt;
      const now = new Date().toISOString();

      setAllNotes(prev =>
        prev.map(n =>
          n.id !== id
            ? n
            : {
                ...n,
                title: patch.title ?? n.title,
                blocks: patch.blocks ?? n.blocks,
                tags: patch.tags ?? n.tags,
                color: patch.color ?? n.color,
                isPinned: patch.isPinned ?? n.isPinned,
                isLocked: patch.isLocked ?? n.isLocked,
                sectionId: patch.sectionId !== undefined ? patch.sectionId : n.sectionId,
                updatedAt: now,
              }
        )
      );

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
          if (patch.title !== undefined) n.title = patch.title;
          if (patch.blocks !== undefined) n.blocks = patch.blocks;
          if (patch.tags !== undefined) n.tags = patch.tags;
          if (patch.color !== undefined) n.color = patch.color;
          if (patch.isPinned !== undefined) n.isPinned = patch.isPinned;
          if (patch.isLocked !== undefined) n.isLocked = patch.isLocked;
          if (patch.sectionId !== undefined) n.sectionId = patch.sectionId;
          n.updatedAt = now;
        })
        .catch(() => {});

      setSyncStatus('syncing');
      void pb
        .collection('notes')
        .update(id, pbBody)
        .then(() => setSyncStatus('saved'))
        .catch(async err => {
          if (isNetworkErr(err)) {
            setIsOffline(true);
            setSyncStatus('offline');
            await enqueue({
              type: 'update',
              collection: 'notes',
              recordId: id,
              payload: pbBody,
              baseUpdatedAt,
            });
          } else {
            setSyncStatus('idle');
          }
        });
    },
    [enqueue]
  );

  const deleteNote = useCallback(
    async (id: string) => {
      const deletedAt = new Date().toISOString();
      setAllNotes(prev => prev.map(n => (n.id === id ? { ...n, deletedAt } : n)));
      if (activeNoteId === id) setActiveNoteId(null);
      void db.notes.where('id').equals(id).modify({ deletedAt }).catch(() => {});
      const payload = { deleted_at: deletedAt };
      try {
        await pb.collection('notes').update(id, payload);
      } catch (err) {
        if (isNetworkErr(err)) {
          setIsOffline(true);
          await enqueue({ type: 'update', collection: 'notes', recordId: id, payload });
        }
      }
    },
    [activeNoteId, enqueue]
  );

  const restoreNote = useCallback(
    (id: string) => {
      setAllNotes(prev => prev.map(n => (n.id === id ? { ...n, deletedAt: null } : n)));
      void db.notes.where('id').equals(id).modify({ deletedAt: null }).catch(() => {});
      const payload = { deleted_at: null };
      void pb
        .collection('notes')
        .update(id, payload)
        .catch(async err => {
          if (isNetworkErr(err)) {
            setIsOffline(true);
            await enqueue({ type: 'update', collection: 'notes', recordId: id, payload });
          }
        });
    },
    [enqueue]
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
      setAllNotes(prev => prev.filter(n => n.id !== id));
      if (activeNoteId === id) setActiveNoteId(null);
      void db.notes.delete(id).catch(() => {});
      await Promise.allSettled([
        ...photoIds.map(pid => pb.collection('note_photos').delete(pid)),
        ...fileIds.map(fid => pb.collection('note_attachments').delete(fid)),
        pb.collection('notes').delete(id),
      ]);
    },
    [activeNoteId]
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
      const payload = { share_token: token };
      try {
        await pb.collection('notes').update(id, payload);
      } catch (err) {
        if (isNetworkErr(err)) await enqueue({ type: 'update', collection: 'notes', recordId: id, payload });
      }
      return token;
    },
    [enqueue]
  );

  const unshareNote = useCallback(
    (id: string) => {
      setAllNotes(prev => prev.map(n => (n.id === id ? { ...n, shareToken: null, shareCanEdit: false } : n)));
      void db.notes.where('id').equals(id).modify({ shareToken: null, shareCanEdit: false }).catch(() => {});
      const payload = { share_token: null, share_can_edit: false };
      void pb
        .collection('notes')
        .update(id, payload)
        .catch(async err => {
          if (isNetworkErr(err)) await enqueue({ type: 'update', collection: 'notes', recordId: id, payload });
        });
    },
    [enqueue]
  );

  const setShareCanEdit = useCallback(
    (id: string, canEdit: boolean) => {
      setAllNotes(prev => prev.map(n => (n.id === id ? { ...n, shareCanEdit: canEdit } : n)));
      void db.notes.where('id').equals(id).modify({ shareCanEdit: canEdit }).catch(() => {});
      const payload = { share_can_edit: canEdit };
      void pb
        .collection('notes')
        .update(id, payload)
        .catch(async err => {
          if (isNetworkErr(err)) await enqueue({ type: 'update', collection: 'notes', recordId: id, payload });
        });
    },
    [enqueue]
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
        if (isNetworkErr(err)) {
          await enqueue({ type: 'create', collection: 'sections', recordId: id, payload });
          return sec;
        }
        setSections(prev => prev.filter(s => s.id !== id));
        throw err;
      }
    },
    [user, enqueue]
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
        .catch(async err => {
          if (isNetworkErr(err)) {
            await enqueue({ type: 'update', collection: 'sections', recordId: id, payload: { name: trimmed } });
          }
        });
    },
    [enqueue]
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

  const filteredNotes = useMemo(() => {
    const source = quickFilter === 'trash' ? trashedNotes : notes;
    const q = searchQuery.trim().toLowerCase();
    return source
      .filter(n => {
        if (quickFilter === 'pinned' && !n.isPinned) return false;
        if (quickFilter === 'checklists' && !hasChecklists(n)) return false;
        if (quickFilter === 'attachments' && !hasAttachments(n)) return false;
        if (activeSectionId && n.sectionId !== activeSectionId) return false;
        if (activeTag && !n.tags.includes(activeTag)) return false;
        if (!q) return true;
        if (n.title.toLowerCase().includes(q)) return true;
        if (n.isLocked && !pinUnlocked) return false;
        if (n.tags.some(t => t.toLowerCase().includes(q))) return true;
        return extractPlainText(n.blocks).toLowerCase().includes(q);
      })
      .sort((a, b) => {
        if (a.isPinned !== b.isPinned) return a.isPinned ? -1 : 1;
        if (sortOrder === 'title') return (a.title || 'Untitled').localeCompare(b.title || 'Untitled');
        return new Date(b[sortOrder]).getTime() - new Date(a[sortOrder]).getTime();
      });
  }, [notes, trashedNotes, quickFilter, activeSectionId, activeTag, searchQuery, sortOrder, pinUnlocked]);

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
