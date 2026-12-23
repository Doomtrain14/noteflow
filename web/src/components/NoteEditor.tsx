import { useEffect, useLayoutEffect, useRef, useState } from 'react';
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
import { formatFileSize, renderMarkdownHtml } from '../utils/markdown';
import { NfMotion, prefersReducedMotion } from '../utils/motion';
import { extractViewerPhotos } from '../utils/photoViewer';
import { NOTE_TINTS, getNoteTintStyle } from '../utils/theme';
import { animateExit, useFlip } from './BubbleReveal';
import { Checkbox, Select, Switch } from './Controls';
import { FadeImage } from './FadeImage';
import { PhotoViewer } from './PhotoViewer';

interface NoteEditorProps {
  note: Note;
  onBack?: () => void;
  onRequestUnlock: () => void;
  onRequestPinSetup: (afterSetup: () => void) => void;
}

const CODE_LANGUAGES = ['plaintext', 'typescript', 'javascript', 'python', 'swift', 'kotlin', 'go', 'sql', 'bash', 'json', 'html', 'css'];

function makeId() {
  return crypto.randomUUID();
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
      title={label}
      aria-label={label}
      disabled={disabled}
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
  const [focusedTextBlockId, setFocusedTextBlockId] = useState<string | null>(null);

  const saveTimerRef = useRef<number | null>(null);
  const titleInputRef = useRef<HTMLInputElement>(null);
  const photoInputRef = useRef<HTMLInputElement>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const blocksRef = useRef(blocks);
  blocksRef.current = blocks;
  const blockListRef = useRef<HTMLDivElement>(null);
  const knownIds = useRef<Set<string> | null>(null);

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

  function scheduleSave(nextTitle: string, nextBlocks: Block[]) {
    if (saveTimerRef.current) window.clearTimeout(saveTimerRef.current);
    const id = note.id;
    saveTimerRef.current = window.setTimeout(() => {
      updateNote(id, { title: nextTitle, blocks: nextBlocks });
    }, 320);
  }

  function handleTitleChange(val: string) {
    setTitle(val);
    scheduleSave(val, blocks);
  }

  function commitBlocks(next: Block[], immediate = false) {
    setBlocks(next);
    if (immediate) {
      if (saveTimerRef.current) window.clearTimeout(saveTimerRef.current);
      updateNote(note.id, { title, blocks: next });
    } else {
      scheduleSave(title, next);
    }
  }

  function updateBlock(blockId: string, updater: (b: Block) => Block, immediate = false) {
    commitBlocks(
      blocks.map(b => (b.id === blockId ? updater(b) : b)),
      immediate
    );
  }

  function removeBlock(blockId: string) {
    const next = blocksRef.current.filter(b => b.id !== blockId);
    commitBlocks(next.length > 0 ? next : [{ id: makeId(), type: 'text', content: '' }], true);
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

  function addBlock(block: Block) {
    commitBlocks([...blocks, block], true);
  }

  function applyMarkdownSnippet(prefix: string, suffix = '') {
    const target =
      blocks.find((b): b is TextBlock => b.type === 'text' && b.id === focusedTextBlockId) ??
      [...blocks].reverse().find((b): b is TextBlock => b.type === 'text');
    if (!target) {
      addBlock({ id: makeId(), type: 'text', content: `${prefix}${suffix}` });
      return;
    }
    const inline = prefix.startsWith('*');
    const joiner = target.content && !target.content.endsWith('\n') && !inline ? '\n' : '';
    updateBlock(target.id, b => (b.type === 'text' ? { ...b, content: `${target.content}${joiner}${prefix}${suffix}` } : b), true);
    setPreviewMode(false);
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
    if (!files || files.length === 0) return;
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
      if (added.length > 0) commitBlocks([...blocks, ...added], true);
    } catch (err) {
      setUploadError(err instanceof Error ? err.message : 'Photo upload failed.');
    } finally {
      setUploading(false);
      if (photoInputRef.current) photoInputRef.current.value = '';
    }
  }

  async function handleFileUpload(files: FileList | null) {
    if (!files || files.length === 0) return;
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
      if (added.length > 0) commitBlocks([...blocks, ...added], true);
    } catch (err) {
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
            onClick={() => void animateExit([`note:${note.id}`]).then(() => deleteNote(note.id))}
            title="Move to trash"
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
      <div className="flex-1 overflow-y-auto px-4 pb-32 pt-5 md:px-10 md:pb-28">
        <div className="mx-auto max-w-[780px] space-y-4">
          <input
            ref={titleInputRef}
            type="text"
            value={title}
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

          <div ref={blockListRef} className="space-y-3 pt-1">
            {blocks.map(block => {
              if (block.type === 'text') {
                return (
                  <div key={block.id} data-block-id={block.id} className="group relative">
                    {previewMode ? (
                      <div
                        className="min-h-[40px] p-1 text-[15px] text-ink"
                        dangerouslySetInnerHTML={{
                          __html: block.content.trim()
                            ? renderMarkdownHtml(block.content)
                            : '<p class="text-sm text-muted">Empty block</p>',
                        }}
                      />
                    ) : (
                      <textarea
                        value={block.content}
                        onFocus={() => setFocusedTextBlockId(block.id)}
                        onChange={e => {
                          const val = e.target.value;
                          updateBlock(block.id, b => (b.type === 'text' ? { ...b, content: val } : b));
                        }}
                        rows={Math.max(3, block.content.split('\n').length + 1)}
                        placeholder="Start typing Markdown, ideas, or meeting notes…"
                        className="w-full resize-none bg-transparent py-1 text-[15.5px] leading-[1.65] text-ink placeholder:text-muted/60 focus:outline-none"
                      />
                    )}
                    {blocks.length > 1 && (
                      <button
                        type="button"
                        onClick={() => removeBlockAnimated(block.id)}
                        title="Remove block"
                        className="nf-icon-btn absolute -right-1 top-1 hidden h-7 w-7 group-hover:inline-flex"
                      >
                        <X className="h-3.5 w-3.5" />
                      </button>
                    )}
                  </div>
                );
              }

              if (block.type === 'checklist') {
                const doneCount = block.items.filter(i => i.checked).length;
                const pct = block.items.length ? (doneCount / block.items.length) * 100 : 0;
                return (
                  <div key={block.id} data-block-id={block.id} className="nf-card space-y-2 p-3.5">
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
                        <button type="button" onClick={() => removeBlockAnimated(block.id)} className="nf-icon-btn h-6 w-6" aria-label="Remove checklist">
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
                          type="text"
                          value={item.text}
                          onChange={e => {
                            const val = e.target.value;
                            updateBlock(block.id, b =>
                              b.type === 'checklist' ? { ...b, items: b.items.map(it => (it.id === item.id ? { ...it, text: val } : it)) } : b
                            );
                          }}
                          onKeyDown={e => {
                            if (e.key === 'Enter') {
                              e.preventDefault();
                              updateBlock(
                                block.id,
                                b => {
                                  if (b.type !== 'checklist') return b;
                                  const next = [...b.items];
                                  next.splice(idx + 1, 0, { id: makeId(), text: '', checked: false });
                                  return { ...b, items: next };
                                },
                                true
                              );
                            } else if (e.key === 'Backspace' && !item.text && block.items.length > 1) {
                              e.preventDefault();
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
                      onClick={() =>
                        updateBlock(
                          block.id,
                          b => (b.type === 'checklist' ? { ...b, items: [...b.items, { id: makeId(), text: '', checked: false }] } : b),
                          true
                        )
                      }
                      className="inline-flex items-center gap-1 pt-1 text-xs font-semibold text-accent hover:underline"
                    >
                      <Plus className="h-3.5 w-3.5" /> Add item
                    </button>
                  </div>
                );
              }

              if (block.type === 'bullet') {
                return (
                  <div key={block.id} data-block-id={block.id} className="nf-card space-y-2 p-3.5">
                    <div className="flex items-center justify-between text-xs font-semibold text-muted">
                      <span className="inline-flex items-center gap-1.5">
                        <List className="h-3.5 w-3.5 text-accent" /> Bullet list
                      </span>
                      <button type="button" onClick={() => removeBlockAnimated(block.id)} className="nf-icon-btn h-6 w-6" aria-label="Remove bullet list">
                        <X className="h-3.5 w-3.5" />
                      </button>
                    </div>
                    {block.items.map((item, idx) => (
                      <div key={item.id} data-block-id={item.id} className="flex items-center gap-2.5">
                        <span className="h-1.5 w-1.5 shrink-0 rounded-[2px] bg-accent" />
                        <input
                          type="text"
                          value={item.text}
                          onChange={e => {
                            const val = e.target.value;
                            updateBlock(block.id, b =>
                              b.type === 'bullet' ? { ...b, items: b.items.map(it => (it.id === item.id ? { ...it, text: val } : it)) } : b
                            );
                          }}
                          onKeyDown={e => {
                            if (e.key === 'Enter') {
                              e.preventDefault();
                              updateBlock(
                                block.id,
                                b => {
                                  if (b.type !== 'bullet') return b;
                                  const next = [...b.items];
                                  next.splice(idx + 1, 0, { id: makeId(), text: '' });
                                  return { ...b, items: next };
                                },
                                true
                              );
                            } else if (e.key === 'Backspace' && !item.text && block.items.length > 1) {
                              e.preventDefault();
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
                      onClick={() =>
                        updateBlock(block.id, b => (b.type === 'bullet' ? { ...b, items: [...b.items, { id: makeId(), text: '' }] } : b), true)
                      }
                      className="inline-flex items-center gap-1 pt-1 text-xs font-semibold text-accent hover:underline"
                    >
                      <Plus className="h-3.5 w-3.5" /> Add bullet
                    </button>
                  </div>
                );
              }

              if (block.type === 'code') {
                return (
                  <div key={block.id} data-block-id={block.id} className="nf-card">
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
                      <button type="button" onClick={() => removeBlockAnimated(block.id)} className="nf-icon-btn h-6 w-6" aria-label="Remove code block">
                        <X className="h-3.5 w-3.5" />
                      </button>
                    </div>
                    <textarea
                      value={block.code}
                      onChange={e => {
                        const val = e.target.value;
                        updateBlock(block.id, b => (b.type === 'code' ? { ...b, code: val } : b));
                      }}
                      rows={Math.max(4, block.code.split('\n').length + 1)}
                      spellCheck={false}
                      placeholder="// Paste or write code…"
                      className="w-full resize-y bg-transparent p-3 font-mono text-[13.5px] leading-relaxed text-ink focus:outline-none"
                    />
                  </div>
                );
              }

              if (block.type === 'photo') {
                const resolved = resolveFileUrl(block.url);
                return (
                  <div key={block.id} data-block-id={block.id} className="nf-card overflow-hidden">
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
                          onClick={() => removeBlockAnimated(block.id)}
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
                      onChange={e => {
                        const cap = e.target.value;
                        updateBlock(block.id, b => (b.type === 'photo' ? { ...b, caption: cap } : b));
                      }}
                      placeholder="Add a caption…"
                      className="w-full bg-transparent px-3.5 py-2 text-xs text-muted placeholder:text-muted/60 focus:outline-none"
                    />
                  </div>
                );
              }

              if (block.type === 'file') {
                const resolved = resolveFileUrl(block.url);
                return (
                  <div key={block.id} data-block-id={block.id} className="nf-card flex items-center justify-between gap-3 p-3">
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
                      <button type="button" onClick={() => removeBlockAnimated(block.id)} className="nf-icon-btn" aria-label="Remove attachment">
                        <X className="h-4 w-4" />
                      </button>
                    </div>
                  </div>
                );
              }

              return null;
            })}
          </div>
        </div>
      </div>

      {/* Floating glass format & block bar */}
      <div className="pointer-events-none absolute inset-x-0 bottom-3 z-20 flex justify-center px-3 pb-[env(safe-area-inset-bottom)] md:bottom-4">
        <div className="nf-glass nf-sheen nf-rise-in nf-no-scrollbar pointer-events-auto flex max-w-full items-center gap-0.5 overflow-x-auto rounded-xl px-1.5 py-1.5">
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
            onClick={() => addBlock({ id: makeId(), type: 'checklist', items: [{ id: makeId(), text: '', checked: false }] })}
          >
            <CheckSquare className="h-4 w-4 text-accent" />
            <span>Checklist</span>
          </ToolbarButton>
          <ToolbarButton wide label="Bullets" onClick={() => addBlock({ id: makeId(), type: 'bullet', items: [{ id: makeId(), text: '' }] })}>
            <List className="h-4 w-4 text-accent" />
            <span className="hidden sm:inline">Bullets</span>
          </ToolbarButton>
          <ToolbarButton wide label="Code" onClick={() => addBlock({ id: makeId(), type: 'code', code: '', language: 'typescript' })}>
            <Code2 className="h-4 w-4 text-accent" />
            <span className="hidden sm:inline">Code</span>
          </ToolbarButton>
          <ToolbarButton wide label="Photo" disabled={uploading} onClick={() => photoInputRef.current?.click()}>
            {uploading ? <Loader2 className="h-4 w-4 animate-spin text-accent" /> : <ImageIcon className="h-4 w-4 text-accent" />}
            <span className="hidden sm:inline">Photo</span>
          </ToolbarButton>
          <ToolbarButton wide label="File" disabled={uploading} onClick={() => fileInputRef.current?.click()}>
            <Paperclip className="h-4 w-4 text-accent" />
            <span className="hidden sm:inline">File</span>
          </ToolbarButton>
        </div>
      </div>

      <input ref={photoInputRef} type="file" accept="image/*" multiple className="hidden" onChange={e => void handlePhotoUpload(e.target.files)} />
      <input ref={fileInputRef} type="file" multiple className="hidden" onChange={e => void handleFileUpload(e.target.files)} />

      {viewerStart !== null && viewerPhotos.length > 0 && (
        <PhotoViewer photos={viewerPhotos} initialIndex={viewerStart} onClose={() => setViewerStart(null)} />
      )}
    </div>
  );
}
