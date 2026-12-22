import Dexie, { type Table } from 'dexie';
import type { Note, Section } from '../types';

export interface QueuedOp {
  id?: number;
  type: 'create' | 'update' | 'delete';
  collection: 'notes' | 'sections';
  recordId: string;
  payload: Record<string, unknown>;
  baseUpdatedAt?: string;
  queuedAt: string;
}

class NoteFlowDB extends Dexie {
  notes!: Table<Note>;
  sections!: Table<Section>;
  queue!: Table<QueuedOp>;

  constructor() {
    super('noteflow_v2');
    this.version(1).stores({
      notes: 'id, userId, isPinned, updatedAt',
      sections: 'id, userId',
      queue: '++id, recordId, collection',
    });
  }
}

export const db = new NoteFlowDB();
