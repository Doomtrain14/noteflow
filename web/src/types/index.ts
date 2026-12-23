export interface TextBlock {
  id: string;
  type: 'text';
  content: string;
}

export interface ChecklistItem {
  id: string;
  text: string;
  checked: boolean;
}

export interface ChecklistBlock {
  id: string;
  type: 'checklist';
  items: ChecklistItem[];
}

export interface BulletItem {
  id: string;
  text: string;
}

export interface BulletBlock {
  id: string;
  type: 'bullet';
  items: BulletItem[];
}

export interface CodeBlock {
  id: string;
  type: 'code';
  code: string;
  language: string;
}

export interface PhotoBlock {
  id: string;
  type: 'photo';
  url: string;
  storagePath: string;
  caption: string;
}

export interface FileBlock {
  id: string;
  type: 'file';
  url: string;
  storagePath: string;
  filename: string;
  mimeType: string;
  size: number;
}

export type Block = TextBlock | ChecklistBlock | BulletBlock | CodeBlock | PhotoBlock | FileBlock;
export type BlockType = Block['type'];

export type NoteColor =
  | 'default'
  | 'red'
  | 'orange'
  | 'yellow'
  | 'green'
  | 'teal'
  | 'blue'
  | 'purple'
  | 'pink';

export type ThemeMode = 'system' | 'light' | 'dark';
export type NoteFlowTab = 'notes' | 'folders' | 'tags' | 'locked' | 'settings';
export type SortOrder = 'updatedAt' | 'createdAt' | 'title';
export type QuickFilter = 'all' | 'pinned' | 'checklists' | 'attachments' | 'trash';
export type NotesLayout = 'list' | 'grid2' | 'grid3' | 'timeline';
export type GroupBy = 'none' | 'folder' | 'tag' | 'month';
export type ImageCompression = 'none' | '90' | '80' | '70';

export interface User {
  id: string;
  email: string;
  username: string;
  avatar?: string;
}

export interface Section {
  id: string;
  name: string;
  userId: string;
  createdAt: string;
}

export interface Note {
  id: string;
  userId: string;
  title: string;
  blocks: Block[];
  tags: string[];
  color: NoteColor;
  isPinned: boolean;
  isLocked: boolean;
  sectionId: string | null;
  shareToken: string | null;
  shareCanEdit: boolean;
  deletedAt: string | null;
  /** ISO-8601, '' when the server never reported one. */
  createdAt: string;
  updatedAt: string;
  /** Last `updated` acknowledged by the server; base for offline conflict detection. */
  serverUpdatedAt?: string;
}
