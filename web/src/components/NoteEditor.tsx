import { Fragment, useEffect, useLayoutEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  Bold,
  Check,
  CheckSquare,
  Cloud,
  CloudOff,
  Code2,
  Copy,
  Download,
  Eye,
  FileText,
  Folder,
  Heading2,
  Image as ImageIcon,
  Italic,
  KeyboardOff,
  List,
  Loader2,
  Lock,
  LockOpen,
  Palette,
  Paperclip,
  Pencil,
  Pin,
  Plus,
  Quote,
  Share2,
  Tag,
  Trash2,
  X,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useNotes } from '../context/NotesContext';
import { useTheme } from '../context/ThemeContext';
import { resolveFileUrl } from '../lib/pocketbase';
import type { Block, FileBlock, Note, NoteColor, PhotoBlock, TextBlock } from '../types';
import { formatRelativeTime } from '../utils/dates';
import { applyMarkdownAtCursor, ensureTextBetween, insertBlockAtCursor } from '../utils/editorBlocks';
import { formatFileSize, renderMarkdownHtml } from '../utils/markdown';
import { NfMotion, prefersReducedMotion } from '../utils/motion';
import { extractViewerPhotos } from '../utils/photoViewer';
import { NOTE_TINTS, getNoteTintStyle } from '../utils/theme';
import { animateExit, useFlip } from './BubbleReveal';
import { ConfirmDialog } from './ConfirmDialog';
import { Checkbox, Select, Switch } from './Controls';
import { FadeImage } from './FadeImage';
import { PhotoViewer } from './PhotoViewer';

interface NoteEditorProps {
  note: Note;
  onBack?: () => void;
  onRequestUnlock: () => void;
  onRequestPinSetup: (afterSetup: () => void) => void;
}

interface PendingConfirm {
  title: string;
  message: string;
  confirmLabel: string;
  onConfirm: () => void;
}

const CODE_LANGUAGES = ['plaintext', 'typescript', 'javascript', 'python', 'swift', 'kotlin', 'go', 'sql', 'bash', 'json', 'html', 'css'];

function makeId() {
  return crypto.randomUUID();
}

function makeTextBlock(): TextBlock {
  return { id: makeId(), type: 'text', content: '' };
}

function syncTextareaHeight(el: HTMLTextAreaElement) {
  const scrollParent = el.closest<HTMLElement>('[data-editor-scroll]');
  const savedTop = scrollParent?.scrollTop;
  el.style.height = '0px';
  el.style.height = `${Math.max(28, el.scrollHeight)}px`;
  if (scrollParent && savedTop !== undefined) {
    scrollParent.scrollTop = savedTop;
  }
}

function AutoGrowTextarea({
  value,
  inputRef,
  onChange,
  onFocus,
  onSelect,
  onKeyUp,
  onClick,
  placeholder,
  className,
}: {
  value: string;
  inputRef: (el: HTMLTextAreaElement | null) => void;
  onChange: (e: React.ChangeEvent<HTMLTextAreaElement>) => void;
  onFocus: (e: React.FocusEvent<HTMLTextAreaElement>) => void;
  onSelect: (e: React.SyntheticEvent<HTMLTextAreaElement>) => void;
  onKeyUp: (e: React.KeyboardEvent<HTMLTextAreaElement>) => void;
  onClick: (e: React.MouseEvent<HTMLTextAreaElement>) => void;
  placeholder: string;
  className: string;
}) {
  const localRef = useRef<HTMLTextAreaElement | null>(null);

  useLayoutEffect(() => {
    if (localRef.current) syncTextareaHeight(localRef.current);
  }, [value]);

  useEffect(() => {
    const el = localRef.current;
    if (!el || typeof ResizeObserver === 'undefined') return;
    const ro = new ResizeObserver(() => {
      if (localRef.current) syncTextareaHeight(localRef.current);
    });
    ro.observe(el);
    return () => ro.disconnect();
  }, []);

  return (
    <textarea
      ref={el => {
        localRef.current = el;
        inputRef(el);
      }}
      rows={1}
      value={value}
      onChange={e => {
        syncTextareaHeight(e.currentTarget);
        onChange(e);
      }}
      onFocus={onFocus}
      onSelect={onSelect}
      onKeyUp={onKeyUp}
      onClick={onClick}
      placeholder={placeholder}
      style={{ minHeight: 28, overflow: 'hidden' }}
      className={className}
    />
  );
}

function InsertTextSlot({ onInsert }: { onInsert: () => void }) {
  return (
    <button
      type="button"
      data-keep-keyboard="true"
      data-insert-text-slot="true"
      onMouseDown={e => e.preventDefault()}
      onClick={onInsert}
      aria-label="Insert text here"
      className="nf-text-slot"
    >
      <span className="nf-text-slot-line" />
      <span>+ Text</span>
      <span className="nf-text-slot-line" />
    </button>
  );
}

function ToolbarButton({
  label,
  onClick,
  children,
  disabled,
  wide,
}: {
  label: string;
  onClick: () => void;
  children: React.ReactNode;
  disabled?: boolean;
  wide?: boolean;
}) {
  return (
    <button
      type="button"
      data-keep-keyboard="true"
      title={label}
      aria-label={label}
      disabled={disabled}
      onMouseDown={e => e.preventDefault()}
      onClick={onClick}
      className={`nf-icon-btn shrink-0 text-ink disabled:opacity-50 ${wide ? 'w-auto gap-1.5 px-2.5 text-xs font-semibold' : ''}`}
    >
      {children}
    </button>
  );
}

/** Mounted per note (keyed by id), so local draft state never leaks between notes. */
export function NoteEditor({ note, onBack, onRequestUnlock, onRequestPinSetup }: NoteEditorProps) {
  const { hasPinCode, pinUnlocked } = useAuth();
  const {
    sections,
    syncStatus,
    pendingOpsCount,
    updateNote,
    deleteNote,
    togglePin,
    toggleLock,
    shareNote,
    unshareNote,
    setShareCanEdit,
    uploadPhoto,
    uploadAttachment,
  } = useNotes();
  const { resolvedDark } = useTheme();

  const [title, setTitle] = useState(note.title);
  const [blocks, setBlocks] = useState<Block[]>(
    note.blocks.length > 0 ? note.blocks : [{ id: makeId(), type: 'text', content: '' }]
  );
  const [tags, setTags] = useState<string[]>(note.tags);
  const [tagInput, setTagInput] = useState('');
  const [previewMode, setPreviewMode] = useState(false);
  const [panel, setPanel] = useState<'none' | 'color' | 'share'>('none');
  const [copiedShare, setCopiedShare] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState('');
  const [viewerStart, setViewerStart] = useState<number | null>(null);
  const [activeBlockId, setActiveBlockId] = useState<string | null>(null);
  const [hasEditorFocus, setHasEditorFocus] = useState(false);
  const [pendingConfirm, setPendingConfirm] = useState<PendingConfirm | null>(null);

  const saveTimerRef = useRef<number | null>(null);
  const trashingRef = useRef(false);
  const titleInputRef = useRef<HTMLInputElement>(null);
  const photoInputRef = useRef<HTMLInputElement>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const blocksRef = useRef(blocks);
  blocksRef.current = blocks;
  const blockListRef = useRef<HTMLDivElement>(null);
  const knownIds = useRef<Set<string> | null>(null);
  const activeBlockIdRef = useRef<string | null>(null);
  const selectionRef = useRef<{ blockId: string; start: number; end: number } | null>(null);
  const pendingUploadAnchorRef = useRef<{ blockId: string | null; cursorOffset: number | null } | null>(null);
  const pendingFocusRef = useRef<{ blockId: string; itemId?: string; cursorOffset?: number } | null>(null);
  const textAreaRefs = useRef<Map<string, HTMLTextAreaElement>>(new Map());
  const blockFocusRefs = useRef<Map<string, HTMLElement>>(new Map());
  const itemInputRefs = useRef<Map<string, HTMLInputElement>>(new Map());

  useFlip(blockListRef, blocks.map(b => b.id).join(','), null);

  // Blocks and list items added after the editor opened expand + fade in (~200 ms).
  useLayoutEffect(() => {
    const ids = blocks.flatMap(b => [b.id, ...(b.type === 'checklist' || b.type === 'bullet' ? b.items.map(i => i.id) : [])]);
    const known = knownIds.current;
    knownIds.current = new Set(ids);
    const container = blockListRef.current;
    if (!known || !container || prefersReducedMotion()) return;
    for (const id of ids) {
      if (known.has(id)) continue;
      const el = container.querySelector<HTMLElement>(`[data-block-id="${CSS.escape(id)}"]`);
      el?.animate?.(
        [
          { opacity: 0, scale: '1 0.9', translate: '0px -6px', transformOrigin: '50% 0%' },
          { opacity: 1, scale: '1 1', translate: '0px 0px', transformOrigin: '50% 0%' },
        ],
        { duration: 200, easing: NfMotion.easeOut }
      );
    }
  }, [blocks]);

  useLayoutEffect(() => {
    const pending = pendingFocusRef.current;
    if (!pending) return;
    pendingFocusRef.current = null;
    if (pending.itemId) {
      const itemEl = itemInputRefs.current.get(pending.itemId);
      if (itemEl) {
        itemEl.focus();
        activeBlockIdRef.current = pending.blockId;
        setActiveBlockId(pending.blockId);
      }
      return;
    }
    const textEl = textAreaRefs.current.get(pending.blockId);
    if (textEl) {
      textEl.focus();
      if (pending.cursorOffset !== undefined) {
        const pos = Math.min(pending.cursorOffset, textEl.value.length);
        textEl.setSelectionRange(pos, pos);
        selectionRef.current = { blockId: pending.blockId, start: pos, end: pos };
      }
      activeBlockIdRef.current = pending.blockId;
      setActiveBlockId(pending.blockId);
      return;
    }
    const blockEl = blockFocusRefs.current.get(pending.blockId);
    if (blockEl) {
      blockEl.focus();
      activeBlockIdRef.current = pending.blockId;
      setActiveBlockId(pending.blockId);
    }
  }, [blocks]);

  useEffect(() => {
    if (!note.title && note.blocks.every(b => b.type === 'text' && !b.content)) {
      const t = window.setTimeout(() => titleInputRef.current?.focus(), 60);
      return () => window.clearTimeout(t);
    }
    return undefined;
    // Only on mount: a fresh note should be ready to type into immediately.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => setTags(note.tags), [note.tags]);

  useEffect(
    () => () => {
      if (saveTimerRef.current) window.clearTimeout(saveTimerRef.current);
    },
    []
  );

  function cancelPendingSave() {
    if (saveTimerRef.current) {
      window.clearTimeout(saveTimerRef.current);
      saveTimerRef.current = null;
    }
  }

  function scheduleSave(nextTitle: string, nextBlocks: Block[]) {
    if (trashingRef.current) return;
    cancelPendingSave();
    const id = note.id;
    saveTimerRef.current = window.setTimeout(() => {
      saveTimerRef.current = null;
      if (trashingRef.current) return;
      updateNote(id, { title: nextTitle, blocks: nextBlocks });
    }, 320);
  }

  function handleTitleChange(val: string) {
    setTitle(val);
    scheduleSave(val, blocks);
  }

  function commitBlocks(next: Block[], immediate = false) {
    if (trashingRef.current) return;
    setBlocks(next);
    if (immediate) {
      cancelPendingSave();
      updateNote(note.id, { title, blocks: next });
    } else {
      scheduleSave(title, next);
    }
  }

  function updateBlock(blockId: string, updater: (b: Block) => Block, immediate = false) {
    commitBlocks(
      blocksRef.current.map(b => (b.id === blockId ? updater(b) : b)),
      immediate
    );
  }

  function removeBlock(blockId: string) {
    const next = blocksRef.current.filter(b => b.id !== blockId);
    commitBlocks(next.length > 0 ? next : [makeTextBlock()], true);
  }

  /** Collapses + fades the block out, then removes it; the blocks below slide up (useFlip). */
  function removeBlockAnimated(blockId: string) {
    const el = blockListRef.current?.querySelector<HTMLElement>(`[data-block-id="${CSS.escape(blockId)}"]`);
    if (!el || typeof el.animate !== 'function' || prefersReducedMotion()) {
      removeBlock(blockId);
      return;
    }
    el.style.pointerEvents = 'none';
    el.animate([{ opacity: 0, scale: '1 0.9', transformOrigin: '50% 0%' }], { duration: 160, easing: NfMotion.easeIn, fill: 'forwards' })
      .finished.catch(() => undefined)
      .then(() => removeBlock(blockId));
  }

  function requestRemoveBlock(block: Block) {
    if (block.type === 'photo') {
      setPendingConfirm({
        title: 'Remove photo?',
        message: 'This photo will be removed from the note.',
        confirmLabel: 'Remove',
        onConfirm: () => {
          setPendingConfirm(null);
          removeBlockAnimated(block.id);
        },
      });
      return;
    }
    if (block.type === 'file') {
      setPendingConfirm({
        title: 'Remove attachment?',
        message: `Remove "${block.filename}" from this note?`,
        confirmLabel: 'Remove',
        onConfirm: () => {
          setPendingConfirm(null);
          removeBlockAnimated(block.id);
        },
      });
      return;
    }
    if (block.type === 'checklist') {
      const hasContent = block.items.some(item => item.text.trim().length > 0);
      if (!hasContent) {
        removeBlockAnimated(block.id);
        return;
      }
      setPendingConfirm({
        title: 'Remove Checklist?',
        message: "This block's content will be removed from the note.",
        confirmLabel: 'Remove',
        onConfirm: () => {
          setPendingConfirm(null);
          removeBlockAnimated(block.id);
        },
      });
      return;
    }
    if (block.type === 'bullet') {
      const hasContent = block.items.some(item => item.text.trim().length > 0);
      if (!hasContent) {
        removeBlockAnimated(block.id);
        return;
      }
      setPendingConfirm({
        title: 'Remove Bullet list?',
        message: "This block's content will be removed from the note.",
        confirmLabel: 'Remove',
        onConfirm: () => {
          setPendingConfirm(null);
          removeBlockAnimated(block.id);
        },
      });
      return;
    }
    if (block.type === 'code') {
      if (block.code.trim().length === 0) {
        removeBlockAnimated(block.id);
        return;
      }
      setPendingConfirm({
        title: 'Remove Code block?',
        message: "This block's content will be removed from the note.",
        confirmLabel: 'Remove',
        onConfirm: () => {
          setPendingConfirm(null);
          removeBlockAnimated(block.id);
        },
      });
      return;
    }
    if (block.type === 'text') {
      if (block.content.trim().length === 0) {
        removeBlockAnimated(block.id);
        return;
      }
      setPendingConfirm({
        title: 'Remove text block?',
        message: "This block's content will be removed from the note.",
        confirmLabel: 'Remove',
        onConfirm: () => {
          setPendingConfirm(null);
          removeBlockAnimated(block.id);
        },
      });
    }
  }

  function requestTrashNote() {
    const label = title.trim() || 'Untitled';
    setPendingConfirm({
      title: 'Move to Trash?',
      message: `Move "${label}" to Trash? You can restore it from Trash later.`,
      confirmLabel: 'Move to Trash',
      onConfirm: () => {
        setPendingConfirm(null);
        trashingRef.current = true;
        cancelPendingSave();
        void animateExit([`note:${note.id}`]).then(() => deleteNote(note.id));
      },
    });
  }

  function recordTextSelection(blockId: string, el: HTMLTextAreaElement) {
    activeBlockIdRef.current = blockId;
    setActiveBlockId(blockId);
    selectionRef.current = {
      blockId,
      start: el.selectionStart ?? el.value.length,
      end: el.selectionEnd ?? el.value.length,
    };
  }

  function recordNonTextFocus(blockId: string) {
    activeBlockIdRef.current = blockId;
    setActiveBlockId(blockId);
    selectionRef.current = null;
  }

  function insertBlock(block: Block) {
    const curBlockId = activeBlockIdRef.current;
    const curOffset =
      selectionRef.current && selectionRef.current.blockId === curBlockId
        ? selectionRef.current.start
        : null;
    const res = insertBlockAtCursor(blocksRef.current, curBlockId, curOffset, block, makeTextBlock);
    pendingFocusRef.current = { blockId: res.focusTarget, cursorOffset: 0 };
    setPreviewMode(false);
    commitBlocks(res.blocks, true);
  }

  function applyMarkdownSnippet(prefix: string, suffix = '') {
    const curBlockId = activeBlockIdRef.current;
    const sel = selectionRef.current && selectionRef.current.blockId === curBlockId ? selectionRef.current : null;
    const res = applyMarkdownAtCursor(
      blocksRef.current,
      curBlockId,
      sel?.start ?? null,
      sel?.end ?? null,
      prefix,
      suffix,
      makeTextBlock
    );
    pendingFocusRef.current = { blockId: res.targetBlockId, cursorOffset: res.newCursorOffset };
    setPreviewMode(false);
    commitBlocks(res.blocks, true);
  }

  function handleInsertTextBetween(afterIndex: number) {
    const res = ensureTextBetween(blocksRef.current, afterIndex, makeTextBlock);
    setPreviewMode(false);
    if (res.blocks !== blocksRef.current) {
      pendingFocusRef.current = { blockId: res.textBlockId, cursorOffset: 0 };
      commitBlocks(res.blocks, true);
    } else {
      const el = textAreaRefs.current.get(res.textBlockId);
      if (el) {
        el.focus();
        el.setSelectionRange(0, 0);
        recordTextSelection(res.textBlockId, el);
      }
    }
  }

  function captureUploadAnchor() {
    const curBlockId = activeBlockIdRef.current;
    pendingUploadAnchorRef.current = {
      blockId: curBlockId,
      cursorOffset:
        selectionRef.current && selectionRef.current.blockId === curBlockId
          ? selectionRef.current.start
          : null,
    };
  }

  function insertUploadedBlocks(added: Block[]) {
    if (added.length === 0) return;
    const anchor = pendingUploadAnchorRef.current;
    pendingUploadAnchorRef.current = null;
    let nextBlocks = blocksRef.current;
    let curBlockId = anchor ? anchor.blockId : activeBlockIdRef.current;
    let curOffset = anchor ? anchor.cursorOffset : null;
    let focusTarget = added[added.length - 1].id;

    for (const blk of added) {
      const res = insertBlockAtCursor(nextBlocks, curBlockId, curOffset, blk, makeTextBlock);
      nextBlocks = res.blocks;
      focusTarget = res.focusTarget;
      curBlockId = blk.id;
      curOffset = null;
    }

    pendingFocusRef.current = { blockId: focusTarget, cursorOffset: 0 };
    setPreviewMode(false);
    commitBlocks(nextBlocks, true);
  }

  function handleHideKeyboard() {
    const active = document.activeElement;
    if (active instanceof HTMLElement) {
      active.blur();
    }
    setHasEditorFocus(false);
  }

  function handleEditorFocusCapture(e: React.FocusEvent<HTMLDivElement>) {
    const target = e.target;
    if (
      target instanceof HTMLInputElement ||
      target instanceof HTMLTextAreaElement ||
      (target instanceof HTMLElement && target.isContentEditable)
    ) {
      setHasEditorFocus(true);
    }
  }

  function handleEditorBlurCapture(e: React.FocusEvent<HTMLDivElement>) {
    const next = e.relatedTarget;
    if (
      next instanceof HTMLElement &&
      e.currentTarget.contains(next) &&
      (next instanceof HTMLInputElement || next instanceof HTMLTextAreaElement || next.isContentEditable)
    ) {
      return;
    }
    setHasEditorFocus(false);
  }

  function handleAddTag() {
    const clean = tagInput.trim().replace(/^#/, '');
    setTagInput('');
    if (!clean || tags.includes(clean)) return;
    const next = [...tags, clean];
    setTags(next);
    updateNote(note.id, { tags: next });
  }

  function handleRemoveTag(t: string) {
    const next = tags.filter(x => x !== t);
    setTags(next);
    updateNote(note.id, { tags: next });
  }

  async function handlePhotoUpload(files: FileList | null) {
    if (!files || files.length === 0) {
      pendingUploadAnchorRef.current = null;
      return;
    }
    setUploadError('');
    setUploading(true);
    try {
      const added: PhotoBlock[] = [];
      for (const file of Array.from(files)) {
        if (!file.type.startsWith('image/')) continue;
        if (file.size > 8 * 1024 * 1024) {
          setUploadError('Images must be under 8 MB.');
          continue;
        }
        const { url, storagePath } = await uploadPhoto(file);
        added.push({ id: makeId(), type: 'photo', url, storagePath, caption: '' });
      }
      insertUploadedBlocks(added);
    } catch (err) {
      pendingUploadAnchorRef.current = null;
      setUploadError(err instanceof Error ? err.message : 'Photo upload failed.');
    } finally {
      setUploading(false);
      if (photoInputRef.current) photoInputRef.current.value = '';
    }
  }

  async function handleFileUpload(files: FileList | null) {
    if (!files || files.length === 0) {
      pendingUploadAnchorRef.current = null;
      return;
    }
    setUploadError('');
    setUploading(true);
    try {
      const added: FileBlock[] = [];
      for (const file of Array.from(files)) {
        if (file.size > 25 * 1024 * 1024) {
          setUploadError('Attachments must be under 25 MB.');
          continue;
        }
        const uploaded = await uploadAttachment(file);
        added.push({ id: makeId(), ...uploaded });
      }
      insertUploadedBlocks(added);
    } catch (err) {
      pendingUploadAnchorRef.current = null;
      setUploadError(err instanceof Error ? err.message : 'Attachment upload failed.');
    } finally {
      setUploading(false);
      if (fileInputRef.current) fileInputRef.current.value = '';
    }
  }

  function handleLockAction() {
    if (!note.isLocked && !hasPinCode) {
      onRequestPinSetup(() => toggleLock(note.id));
      return;
    }
    toggleLock(note.id);
  }

  async function handleCopyShare() {
    const token = note.shareToken ?? (await shareNote(note.id));
    await navigator.clipboard?.writeText(`${window.location.origin}/share/${token}`).catch(() => {});
    setCopiedShare(true);
    window.setTimeout(() => setCopiedShare(false), 2000);
  }

  if (note.isLocked && !pinUnlocked) {
    return (
      <div className="relative flex h-full flex-col items-center justify-center gap-4 p-8 text-center nf-view-in">
        {onBack && (
          <button type="button" onClick={onBack} aria-label="Back" className="nf-icon-btn absolute left-4 top-4 md:hidden">
            <ArrowLeft className="h-4 w-4" />
          </button>
        )}
        <div className="nf-tile h-16 w-16 rounded-xl" style={{ background: 'color-mix(in srgb, var(--vault) 15%, transparent)', color: 'var(--vault)' }}>
          <Lock className="h-8 w-8" />
        </div>
        <div>
          <h2 className="text-xl font-bold text-ink">{note.title || 'Locked Note'}</h2>
          <p className="mt-1 text-sm text-muted">This note is protected with your Vault PIN.</p>
        </div>
        <button type="button" onClick={onRequestUnlock} className="nf-btn nf-btn-primary h-10 px-6 text-sm">
          Unlock with PIN
        </button>
      </div>
    );
  }

  const tint = getNoteTintStyle(note.color, resolvedDark);
  const viewerPhotos = extractViewerPhotos(blocks, resolveFileUrl);
  const shareUrl = note.shareToken ? `${window.location.origin}/share/${note.shareToken}` : '';
  const folderOptions = [{ value: '', label: 'Unfiled' }, ...sections.map(s => ({ value: s.id, label: s.name }))];

  const updatedLabel = formatRelativeTime(note.updatedAt);
  const statusLabel =
    syncStatus === 'syncing'
      ? 'Saving…'
      : syncStatus === 'offline'
        ? `Offline${pendingOpsCount > 0 ? ` · ${pendingOpsCount} queued` : ''}`
        : updatedLabel
          ? `Saved · ${updatedLabel}`
          : 'Saved';

  return (
    <div
      className="relative flex h-full flex-col overflow-hidden"
      style={{ backgroundColor: note.color === 'default' ? 'var(--bg-canvas)' : tint.backgroundColor }}
      onFocusCapture={handleEditorFocusCapture}
      onBlurCapture={handleEditorBlurCapture}
    >
      {/* Editor header */}
      <header
        className="flex shrink-0 items-center justify-between gap-2 border-b px-3 pb-2 pt-[max(8px,env(safe-area-inset-top))] md:px-5 md:pt-2"
        style={{ borderColor: 'var(--border-subtle)', backgroundColor: 'var(--bg-chrome)' }}
      >
        <div className="flex min-w-0 items-center gap-2">
          {onBack && (
            <button type="button" onClick={onBack} aria-label="Back to notes" className="nf-icon-btn text-ink md:hidden">
              <ArrowLeft className="h-[18px] w-[18px]" />
            </button>
          )}
          <span
            className="nf-chip h-7 px-2.5 transition-colors"
            style={
              syncStatus === 'offline'
                ? { background: 'color-mix(in srgb, var(--warning) 14%, transparent)', color: 'var(--warning)' }
                : undefined
            }
          >
            <span key={syncStatus} className="nf-status-swap inline-flex min-w-0 items-center gap-1">
              {syncStatus === 'syncing' ? (
                <Loader2 className="h-3.5 w-3.5 shrink-0 animate-spin text-accent" />
              ) : syncStatus === 'offline' ? (
                <CloudOff className="h-3.5 w-3.5 shrink-0" />
              ) : (
                <Cloud className="h-3.5 w-3.5 shrink-0" style={{ color: 'var(--success)' }} />
              )}
              <span className="truncate">{statusLabel}</span>
            </span>
          </span>
        </div>

        <div className="flex items-center gap-0.5">
          <button
            type="button"
            onClick={() => setPreviewMode(p => !p)}
            data-active={previewMode}
            title={previewMode ? 'Edit Markdown' : 'Preview Markdown'}
            className="nf-icon-btn w-auto gap-1.5 px-2.5 text-xs font-semibold"
          >
            {previewMode ? <Pencil className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
            <span className="hidden sm:inline">{previewMode ? 'Edit' : 'Preview'}</span>
          </button>
          <button
            type="button"
            onClick={() => togglePin(note.id)}
            data-active={note.isPinned}
            title={note.isPinned ? 'Unpin note' : 'Pin note'}
            className="nf-icon-btn"
          >
            <Pin className="h-4 w-4" />
          </button>
          <button
            type="button"
            onClick={handleLockAction}
            title={note.isLocked ? 'Unlock note' : 'Lock note'}
            className="nf-icon-btn"
            style={note.isLocked ? { background: 'color-mix(in srgb, var(--vault) 15%, transparent)', color: 'var(--vault)' } : undefined}
          >
            {note.isLocked ? <Lock className="h-4 w-4" /> : <LockOpen className="h-4 w-4" />}
          </button>
          <button
            type="button"
            onClick={() => setPanel(p => (p === 'color' ? 'none' : 'color'))}
            data-active={panel === 'color'}
            title="Note color"
            className="nf-icon-btn"
          >
            <Palette className="h-4 w-4" />
          </button>
          <button
            type="button"
            onClick={() => setPanel(p => (p === 'share' ? 'none' : 'share'))}
            data-active={panel === 'share' || !!note.shareToken}
            title="Share note"
            className="nf-icon-btn"
          >
            <Share2 className="h-4 w-4" />
          </button>
          <button
            type="button"
            onClick={requestTrashNote}
            title="Move to trash"
            aria-label="Move to trash"
            className="nf-icon-btn hover:!text-[color:var(--danger)]"
          >
            <Trash2 className="h-4 w-4" />
          </button>
        </div>
      </header>

      {panel === 'color' && (
        <div
          className="nf-view-in flex flex-wrap items-center gap-2 border-b px-4 py-2.5"
          style={{ borderColor: 'var(--border-subtle)', backgroundColor: 'var(--bg-surface)' }}
        >
          <span className="mr-1 text-xs font-semibold text-muted">Tint</span>
          {NOTE_TINTS.map(t => {
            const active = note.color === t.value;
            return (
              <button
                key={t.value}
                type="button"
                title={t.label}
                aria-label={t.label}
                onClick={() => updateNote(note.id, { color: t.value as NoteColor })}
                className="flex h-7 w-7 items-center justify-center rounded-sm transition-transform hover:scale-110 active:scale-95"
                style={{
                  backgroundColor: t.swatch,
                  boxShadow: active ? '0 0 0 2px var(--bg-surface), 0 0 0 4px var(--ink)' : 'inset 0 0 0 1px rgba(0,0,0,0.08)',
                }}
              >
                {active && <Check className="h-3.5 w-3.5 text-white" strokeWidth={3} />}
              </button>
            );
          })}
        </div>
      )}

      {panel === 'share' && (
        <div
          className="nf-view-in flex flex-wrap items-center justify-between gap-3 border-b px-4 py-3 text-sm"
          style={{ borderColor: 'var(--border-subtle)', backgroundColor: 'var(--bg-surface)' }}
        >
          {note.shareToken ? (
            <>
              <div className="min-w-0 flex-1">
                <p className="text-xs font-semibold text-muted">Public share link</p>
                <p className="truncate font-mono text-xs text-ink">{shareUrl}</p>
              </div>
              <div className="flex items-center gap-3">
                <div className="flex items-center gap-2 text-xs font-medium text-ink">
                  <span>Allow edits</span>
                  <Switch checked={note.shareCanEdit} onChange={v => setShareCanEdit(note.id, v)} />
                </div>
                <button type="button" onClick={() => void handleCopyShare()} className="nf-btn nf-btn-secondary h-8 px-3 text-xs">
                  {copiedShare ? <Check className="h-3.5 w-3.5" style={{ color: 'var(--success)' }} /> : <Copy className="h-3.5 w-3.5" />}
                  {copiedShare ? 'Copied' : 'Copy'}
                </button>
                <button type="button" onClick={() => unshareNote(note.id)} className="nf-btn nf-btn-danger h-8 px-3 text-xs">
                  Stop sharing
                </button>
              </div>
            </>
          ) : (
            <div className="flex w-full items-center justify-between gap-3">
              <span className="text-xs text-muted">Create a public link anyone can view, and optionally edit.</span>
              <button type="button" onClick={() => void handleCopyShare()} className="nf-btn nf-btn-primary h-8 px-3.5 text-xs">
                Create share link
              </button>
            </div>
          )}
        </div>
      )}

      {/* Editor surface */}
      <div data-editor-scroll className="flex-1 overflow-y-auto px-4 pb-32 pt-5 md:px-10 md:pb-28">
        <div className="mx-auto max-w-[780px] space-y-3">
          <input
            ref={titleInputRef}
            type="text"
            value={title}
            onFocus={() => {
              activeBlockIdRef.current = null;
              setActiveBlockId(null);
              selectionRef.current = null;
            }}
            onChange={e => handleTitleChange(e.target.value)}
            placeholder="Note title…"
            className="w-full bg-transparent text-[25px] font-bold tracking-[-0.025em] text-ink placeholder:text-muted/60 focus:outline-none"
          />

          <div className="flex flex-wrap items-center gap-2">
            <Select
              ariaLabel="Folder"
              value={note.sectionId ?? ''}
              options={folderOptions}
              onChange={v => updateNote(note.id, { sectionId: v || null })}
              icon={<Folder className="h-3.5 w-3.5 text-accent" />}
            />

            {tags.map(t => (
              <span key={t} className="nf-chip nf-chip-accent h-8 px-2.5 text-xs">
                #{t}
                <button type="button" onClick={() => handleRemoveTag(t)} aria-label={`Remove tag ${t}`} className="opacity-70 hover:opacity-100">
                  <X className="h-3 w-3" />
                </button>
              </span>
            ))}

            <form
              onSubmit={e => {
                e.preventDefault();
                handleAddTag();
              }}
              className="nf-chip h-8 px-2.5"
              style={{ border: '1px dashed var(--border-strong)', background: 'transparent' }}
            >
              <Tag className="h-3 w-3" />
              <input
                type="text"
                value={tagInput}
                onFocus={() => {
                  activeBlockIdRef.current = null;
                  setActiveBlockId(null);
                  selectionRef.current = null;
                }}
                onChange={e => setTagInput(e.target.value)}
                placeholder="Add tag"
                className="w-[70px] bg-transparent text-xs text-ink transition-all placeholder:text-muted focus:w-[120px] focus:outline-none"
              />
            </form>
          </div>

          {uploadError && (
            <div
              className="nf-view-in rounded-md px-3 py-2 text-xs font-semibold"
              style={{ background: 'color-mix(in srgb, var(--danger) 12%, transparent)', color: 'var(--danger)' }}
            >
              {uploadError}
            </div>
          )}

          <div ref={blockListRef} className="space-y-1.5 pt-1">
            {!previewMode && blocks.length > 0 && blocks[0].type !== 'text' && (
              <InsertTextSlot onInsert={() => handleInsertTextBetween(-1)} />
            )}

            {blocks.map((block, blockIndex) => {
              const nextBlock = blockIndex + 1 < blocks.length ? blocks[blockIndex + 1] : null;
              const showSlotAfter =
                !previewMode && block.type !== 'text' && (nextBlock === null || nextBlock.type !== 'text');

              let rendered: React.ReactNode = null;

              if (block.type === 'text') {
                const isOnlyBlock = blocks.length === 1;
                const isTrailingOrFocused = blockIndex === blocks.length - 1 || activeBlockId === block.id;
                rendered = (
                  <div data-block-id={block.id} className="group relative">
                    {previewMode ? (
                      <div
                        className="min-h-[28px] py-0.5 text-[15px] text-ink"
                        dangerouslySetInnerHTML={{
                          __html: block.content.trim()
                            ? renderMarkdownHtml(block.content)
                            : '<p class="text-sm text-muted">Empty block</p>',
                        }}
                      />
                    ) : (
                      <AutoGrowTextarea
                        value={block.content}
                        inputRef={el => {
                          if (el) textAreaRefs.current.set(block.id, el);
                          else textAreaRefs.current.delete(block.id);
                        }}
                        onFocus={e => recordTextSelection(block.id, e.currentTarget)}
                        onSelect={e => recordTextSelection(block.id, e.currentTarget)}
                        onKeyUp={e => recordTextSelection(block.id, e.currentTarget)}
                        onClick={e => recordTextSelection(block.id, e.currentTarget)}
                        onChange={e => {
                          const val = e.target.value;
                          recordTextSelection(block.id, e.currentTarget);
                          updateBlock(block.id, b => (b.type === 'text' ? { ...b, content: val } : b));
                        }}
                        placeholder={
                          isOnlyBlock
                            ? 'Start typing Markdown, ideas, or meeting notes…'
                            : isTrailingOrFocused
                              ? 'Write text…'
                              : ''
                        }
                        className="w-full resize-none bg-transparent py-0.5 text-[15.5px] leading-[1.55] text-ink placeholder:text-muted/55 focus:outline-none"
                      />
                    )}
                    {blocks.length > 1 && (
                      <button
                        type="button"
                        onClick={() => requestRemoveBlock(block)}
                        title="Remove block"
                        aria-label="Remove text block"
                        className="nf-icon-btn absolute -right-1 top-0 hidden h-7 w-7 group-hover:inline-flex"
                      >
                        <X className="h-3.5 w-3.5" />
                      </button>
                    )}
                  </div>
                );
              } else if (block.type === 'checklist') {
                const doneCount = block.items.filter(i => i.checked).length;
                const pct = block.items.length ? (doneCount / block.items.length) * 100 : 0;
                rendered = (
                  <div data-block-id={block.id} className="nf-card space-y-1.5 p-3">
                    <div className="flex items-center justify-between text-xs font-semibold text-muted">
                      <span className="inline-flex items-center gap-1.5">
                        <CheckSquare className="h-3.5 w-3.5 text-accent" />
                        Checklist · {doneCount}/{block.items.length}
                      </span>
                      <div className="flex items-center gap-2">
                        {doneCount > 0 && (
                          <button
                            type="button"
                            onClick={() =>
                              updateBlock(block.id, b => (b.type === 'checklist' ? { ...b, items: b.items.filter(i => !i.checked) } : b), true)
                            }
                            className="text-[11px] text-accent hover:underline"
                          >
                            Clear done
                          </button>
                        )}
                        <button type="button" onClick={() => requestRemoveBlock(block)} className="nf-icon-btn h-6 w-6" aria-label="Remove checklist">
                          <X className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    </div>
                    <div className="h-1 overflow-hidden rounded-xs bg-elevated">
                      <div className="h-full rounded-xs bg-accent transition-[width] duration-500" style={{ width: `${pct}%` }} />
                    </div>

                    {block.items.map((item, idx) => (
                      <div key={item.id} data-block-id={item.id} className="flex items-center gap-2.5">
                        <Checkbox
                          checked={item.checked}
                          ariaLabel={item.checked ? 'Mark incomplete' : 'Mark complete'}
                          onToggle={() =>
                            updateBlock(
                              block.id,
                              b =>
                                b.type === 'checklist'
                                  ? { ...b, items: b.items.map(it => (it.id === item.id ? { ...it, checked: !it.checked } : it)) }
                                  : b,
                              true
                            )
                          }
                        />
                        <input
                          ref={el => {
                            if (el) {
                              itemInputRefs.current.set(item.id, el);
                              if (idx === 0) blockFocusRefs.current.set(block.id, el);
                            } else {
                              itemInputRefs.current.delete(item.id);
                              if (idx === 0) blockFocusRefs.current.delete(block.id);
                            }
                          }}
                          type="text"
                          value={item.text}
                          onFocus={() => recordNonTextFocus(block.id)}
                          onChange={e => {
                            const val = e.target.value;
                            updateBlock(block.id, b =>
                              b.type === 'checklist' ? { ...b, items: b.items.map(it => (it.id === item.id ? { ...it, text: val } : it)) } : b
                            );
                          }}
                          onKeyDown={e => {
                            if (e.key === 'Enter') {
                              e.preventDefault();
                              if (idx === block.items.length - 1 && item.text.trim() === '') {
                                if (block.items.length > 1) {
                                  const trimmedBlocks = blocksRef.current.map(b =>
                                    b.id === block.id && b.type === 'checklist' ? { ...b, items: b.items.slice(0, -1) } : b
                                  );
                                  const res = ensureTextBetween(trimmedBlocks, blockIndex, makeTextBlock);
                                  pendingFocusRef.current = { blockId: res.textBlockId, cursorOffset: 0 };
                                  commitBlocks(res.blocks, true);
                                } else {
                                  const withoutBlock = blocksRef.current.filter(b => b.id !== block.id);
                                  const res = ensureTextBetween(withoutBlock, blockIndex - 1, makeTextBlock);
                                  pendingFocusRef.current = { blockId: res.textBlockId, cursorOffset: 0 };
                                  commitBlocks(res.blocks, true);
                                }
                                return;
                              }
                              const nextItemId = makeId();
                              pendingFocusRef.current = { blockId: block.id, itemId: nextItemId };
                              updateBlock(
                                block.id,
                                b => {
                                  if (b.type !== 'checklist') return b;
                                  const next = [...b.items];
                                  next.splice(idx + 1, 0, { id: nextItemId, text: '', checked: false });
                                  return { ...b, items: next };
                                },
                                true
                              );
                            } else if (e.key === 'Backspace' && !item.text && block.items.length > 1) {
                              e.preventDefault();
                              const prevItem = block.items[Math.max(0, idx - 1)];
                              if (prevItem && prevItem.id !== item.id) {
                                pendingFocusRef.current = { blockId: block.id, itemId: prevItem.id };
                              }
                              updateBlock(block.id, b => (b.type === 'checklist' ? { ...b, items: b.items.filter(it => it.id !== item.id) } : b), true);
                            }
                          }}
                          placeholder="To-do item…"
                          data-done={item.checked}
                          className="nf-check-text flex-1 bg-transparent text-[15px] focus:outline-none"
                        />
                      </div>
                    ))}

                    <button
                      type="button"
                      data-keep-keyboard="true"
                      onClick={() => {
                        const nextItemId = makeId();
                        pendingFocusRef.current = { blockId: block.id, itemId: nextItemId };
                        updateBlock(
                          block.id,
                          b => (b.type === 'checklist' ? { ...b, items: [...b.items, { id: nextItemId, text: '', checked: false }] } : b),
                          true
                        );
                      }}
                      className="inline-flex items-center gap-1 pt-0.5 text-xs font-semibold text-accent hover:underline"
                    >
                      <Plus className="h-3.5 w-3.5" /> Add item
                    </button>
                  </div>
                );
              } else if (block.type === 'bullet') {
                rendered = (
                  <div data-block-id={block.id} className="nf-card space-y-1.5 p-3">
                    <div className="flex items-center justify-between text-xs font-semibold text-muted">
                      <span className="inline-flex items-center gap-1.5">
                        <List className="h-3.5 w-3.5 text-accent" /> Bullet list
                      </span>
                      <button type="button" onClick={() => requestRemoveBlock(block)} className="nf-icon-btn h-6 w-6" aria-label="Remove bullet list">
                        <X className="h-3.5 w-3.5" />
                      </button>
                    </div>
                    {block.items.map((item, idx) => (
                      <div key={item.id} data-block-id={item.id} className="flex items-center gap-2.5">
                        <span className="h-1.5 w-1.5 shrink-0 rounded-[2px] bg-accent" />
                        <input
                          ref={el => {
                            if (el) {
                              itemInputRefs.current.set(item.id, el);
                              if (idx === 0) blockFocusRefs.current.set(block.id, el);
                            } else {
                              itemInputRefs.current.delete(item.id);
                              if (idx === 0) blockFocusRefs.current.delete(block.id);
                            }
                          }}
                          type="text"
                          value={item.text}
                          onFocus={() => recordNonTextFocus(block.id)}
                          onChange={e => {
                            const val = e.target.value;
                            updateBlock(block.id, b =>
                              b.type === 'bullet' ? { ...b, items: b.items.map(it => (it.id === item.id ? { ...it, text: val } : it)) } : b
                            );
                          }}
                          onKeyDown={e => {
                            if (e.key === 'Enter') {
                              e.preventDefault();
                              if (idx === block.items.length - 1 && item.text.trim() === '') {
                                if (block.items.length > 1) {
                                  const trimmedBlocks = blocksRef.current.map(b =>
                                    b.id === block.id && b.type === 'bullet' ? { ...b, items: b.items.slice(0, -1) } : b
                                  );
                                  const res = ensureTextBetween(trimmedBlocks, blockIndex, makeTextBlock);
                                  pendingFocusRef.current = { blockId: res.textBlockId, cursorOffset: 0 };
                                  commitBlocks(res.blocks, true);
                                } else {
                                  const withoutBlock = blocksRef.current.filter(b => b.id !== block.id);
                                  const res = ensureTextBetween(withoutBlock, blockIndex - 1, makeTextBlock);
                                  pendingFocusRef.current = { blockId: res.textBlockId, cursorOffset: 0 };
                                  commitBlocks(res.blocks, true);
                                }
                                return;
                              }
                              const nextItemId = makeId();
                              pendingFocusRef.current = { blockId: block.id, itemId: nextItemId };
                              updateBlock(
                                block.id,
                                b => {
                                  if (b.type !== 'bullet') return b;
                                  const next = [...b.items];
                                  next.splice(idx + 1, 0, { id: nextItemId, text: '' });
                                  return { ...b, items: next };
                                },
                                true
                              );
                            } else if (e.key === 'Backspace' && !item.text && block.items.length > 1) {
                              e.preventDefault();
                              const prevItem = block.items[Math.max(0, idx - 1)];
                              if (prevItem && prevItem.id !== item.id) {
                                pendingFocusRef.current = { blockId: block.id, itemId: prevItem.id };
                              }
                              updateBlock(block.id, b => (b.type === 'bullet' ? { ...b, items: b.items.filter(it => it.id !== item.id) } : b), true);
                            }
                          }}
                          placeholder="List item…"
                          className="flex-1 bg-transparent text-[15px] text-ink focus:outline-none"
                        />
                      </div>
                    ))}
                    <button
                      type="button"
                      data-keep-keyboard="true"
                      onClick={() => {
                        const nextItemId = makeId();
                        pendingFocusRef.current = { blockId: block.id, itemId: nextItemId };
                        updateBlock(block.id, b => (b.type === 'bullet' ? { ...b, items: [...b.items, { id: nextItemId, text: '' }] } : b), true);
                      }}
                      className="inline-flex items-center gap-1 pt-0.5 text-xs font-semibold text-accent hover:underline"
                    >
                      <Plus className="h-3.5 w-3.5" /> Add bullet
                    </button>
                  </div>
                );
              } else if (block.type === 'code') {
                rendered = (
                  <div data-block-id={block.id} className="nf-card">
                    <div
                      className="flex items-center justify-between rounded-t-lg border-b px-2.5 py-1.5 text-xs"
                      style={{ borderColor: 'var(--border-subtle)', backgroundColor: 'var(--bg-elevated)' }}
                    >
                      <Select
                        ariaLabel="Code language"
                        size="sm"
                        value={block.language || 'plaintext'}
                        options={CODE_LANGUAGES.map(l => ({ value: l, label: l }))}
                        onChange={lang => updateBlock(block.id, b => (b.type === 'code' ? { ...b, language: lang } : b), true)}
                        icon={<Code2 className="h-3.5 w-3.5 text-accent" />}
                      />
                      <button type="button" onClick={() => requestRemoveBlock(block)} className="nf-icon-btn h-6 w-6" aria-label="Remove code block">
                        <X className="h-3.5 w-3.5" />
                      </button>
                    </div>
                    <textarea
                      ref={el => {
                        if (el) blockFocusRefs.current.set(block.id, el);
                        else blockFocusRefs.current.delete(block.id);
                      }}
                      value={block.code}
                      onFocus={() => recordNonTextFocus(block.id)}
                      onChange={e => {
                        const val = e.target.value;
                        updateBlock(block.id, b => (b.type === 'code' ? { ...b, code: val } : b));
                      }}
                      rows={Math.max(3, block.code.split('\n').length + 1)}
                      spellCheck={false}
                      placeholder="// Paste or write code…"
                      className="w-full resize-y bg-transparent p-3 font-mono text-[13.5px] leading-relaxed text-ink focus:outline-none"
                    />
                  </div>
                );
              } else if (block.type === 'photo') {
                const resolved = resolveFileUrl(block.url);
                rendered = (
                  <div data-block-id={block.id} onClick={() => recordNonTextFocus(block.id)} className="nf-card overflow-hidden">
                    {resolved && (
                      <div className="relative">
                        <button
                          type="button"
                          onClick={() => setViewerStart(Math.max(0, viewerPhotos.findIndex(p => p.id === block.id)))}
                          aria-label={block.caption ? `Open photo: ${block.caption}` : 'Open photo'}
                          className="nf-photo-open block w-full cursor-zoom-in"
                        >
                          <FadeImage src={resolved} alt={block.caption || 'Note photo'} className="max-h-[380px] w-full object-cover" />
                        </button>
                        <button
                          type="button"
                          onClick={e => {
                            e.stopPropagation();
                            requestRemoveBlock(block);
                          }}
                          aria-label="Remove photo"
                          className="absolute right-2.5 top-2.5 flex h-8 w-8 items-center justify-center rounded-md bg-black/55 text-white backdrop-blur-sm transition-colors hover:bg-black/75"
                        >
                          <X className="h-4 w-4" />
                        </button>
                      </div>
                    )}
                    <input
                      type="text"
                      value={block.caption}
                      onFocus={() => recordNonTextFocus(block.id)}
                      onChange={e => {
                        const cap = e.target.value;
                        updateBlock(block.id, b => (b.type === 'photo' ? { ...b, caption: cap } : b));
                      }}
                      placeholder="Add a caption…"
                      className="w-full bg-transparent px-3.5 py-2 text-xs text-muted placeholder:text-muted/60 focus:outline-none"
                    />
                  </div>
                );
              } else if (block.type === 'file') {
                const resolved = resolveFileUrl(block.url);
                rendered = (
                  <div
                    data-block-id={block.id}
                    onClick={() => recordNonTextFocus(block.id)}
                    className="nf-card flex items-center justify-between gap-3 p-3"
                  >
                    <div className="flex min-w-0 items-center gap-3">
                      <div className="nf-tile h-10 w-10">
                        <FileText className="h-5 w-5" />
                      </div>
                      <div className="min-w-0">
                        <p className="truncate text-sm font-semibold text-ink">{block.filename}</p>
                        <p className="text-xs text-muted">{formatFileSize(block.size)}</p>
                      </div>
                    </div>
                    <div className="flex items-center gap-1">
                      <a href={resolved} target="_blank" rel="noopener noreferrer" download={block.filename} className="nf-icon-btn" title="Download file">
                        <Download className="h-4 w-4" />
                      </a>
                      <button
                        type="button"
                        onClick={e => {
                          e.stopPropagation();
                          requestRemoveBlock(block);
                        }}
                        className="nf-icon-btn"
                        aria-label="Remove attachment"
                      >
                        <X className="h-4 w-4" />
                      </button>
                    </div>
                  </div>
                );
              }

              return (
                <Fragment key={block.id}>
                  {rendered}
                  {showSlotAfter && <InsertTextSlot onInsert={() => handleInsertTextBetween(blockIndex)} />}
                </Fragment>
              );
            })}
          </div>
        </div>
      </div>

      {/* Floating glass format & block bar */}
      <div className="pointer-events-none absolute inset-x-0 bottom-3 z-20 flex justify-center px-3 pb-[env(safe-area-inset-bottom)] md:bottom-4">
        <div className="nf-glass nf-sheen nf-rise-in pointer-events-auto flex max-w-full items-center rounded-xl p-1.5">
          <div className="nf-no-scrollbar flex min-w-0 items-center gap-0.5 overflow-x-auto">
            <ToolbarButton label="Heading" onClick={() => applyMarkdownSnippet('## ')}>
              <Heading2 className="h-4 w-4" />
            </ToolbarButton>
            <ToolbarButton label="Bold" onClick={() => applyMarkdownSnippet('**', '**')}>
              <Bold className="h-4 w-4" />
            </ToolbarButton>
            <ToolbarButton label="Italic" onClick={() => applyMarkdownSnippet('*', '*')}>
              <Italic className="h-4 w-4" />
            </ToolbarButton>
            <ToolbarButton label="Quote" onClick={() => applyMarkdownSnippet('> ')}>
              <Quote className="h-4 w-4" />
            </ToolbarButton>

            <span className="mx-1 h-5 w-px shrink-0" style={{ backgroundColor: 'var(--border-strong)' }} />

            <ToolbarButton
              wide
              label="Checklist"
              onClick={() => insertBlock({ id: makeId(), type: 'checklist', items: [{ id: makeId(), text: '', checked: false }] })}
            >
              <CheckSquare className="h-4 w-4 text-accent" />
              <span>Checklist</span>
            </ToolbarButton>
            <ToolbarButton wide label="Bullets" onClick={() => insertBlock({ id: makeId(), type: 'bullet', items: [{ id: makeId(), text: '' }] })}>
              <List className="h-4 w-4 text-accent" />
              <span className="hidden sm:inline">Bullets</span>
            </ToolbarButton>
            <ToolbarButton wide label="Code" onClick={() => insertBlock({ id: makeId(), type: 'code', code: '', language: 'typescript' })}>
              <Code2 className="h-4 w-4 text-accent" />
              <span className="hidden sm:inline">Code</span>
            </ToolbarButton>
            <ToolbarButton
              wide
              label="Photo"
              disabled={uploading}
              onClick={() => {
                captureUploadAnchor();
                photoInputRef.current?.click();
              }}
            >
              {uploading ? <Loader2 className="h-4 w-4 animate-spin text-accent" /> : <ImageIcon className="h-4 w-4 text-accent" />}
              <span className="hidden sm:inline">Photo</span>
            </ToolbarButton>
            <ToolbarButton
              wide
              label="File"
              disabled={uploading}
              onClick={() => {
                captureUploadAnchor();
                fileInputRef.current?.click();
              }}
            >
              <Paperclip className="h-4 w-4 text-accent" />
              <span className="hidden sm:inline">File</span>
            </ToolbarButton>
          </div>

          <span className="mx-1 h-5 w-px shrink-0" style={{ backgroundColor: 'var(--border-strong)' }} />

          <button
            type="button"
            onClick={handleHideKeyboard}
            aria-label="Hide keyboard"
            title="Hide keyboard"
            className={`nf-icon-btn shrink-0 transition-opacity ${
              hasEditorFocus ? 'text-ink opacity-100' : 'text-muted opacity-65 hover:opacity-100'
            }`}
          >
            <KeyboardOff className="h-4 w-4" />
          </button>
        </div>
      </div>

      <input ref={photoInputRef} type="file" accept="image/*" multiple className="hidden" onChange={e => void handlePhotoUpload(e.target.files)} />
      <input ref={fileInputRef} type="file" multiple className="hidden" onChange={e => void handleFileUpload(e.target.files)} />

      {viewerStart !== null && viewerPhotos.length > 0 && (
        <PhotoViewer photos={viewerPhotos} initialIndex={viewerStart} onClose={() => setViewerStart(null)} />
      )}

      {pendingConfirm && (
        <ConfirmDialog
          title={pendingConfirm.title}
          message={pendingConfirm.message}
          confirmLabel={pendingConfirm.confirmLabel}
          onConfirm={pendingConfirm.onConfirm}
          onCancel={() => setPendingConfirm(null)}
        />
      )}
    </div>
  );
}
