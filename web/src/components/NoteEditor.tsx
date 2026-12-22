import { useEffect, useRef, useState } from 'react';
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
import type {
  Block,
  BulletBlock,
  ChecklistBlock,
  CodeBlock,
  FileBlock,
  Note,
  NoteColor,
  PhotoBlock,
  TextBlock,
} from '../types';
import { formatFileSize, formatRelativeTime, renderMarkdownHtml } from '../utils/markdown';
import { NOTE_TINTS, getNoteTintStyle } from '../utils/theme';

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
  const [blocks, setBlocks] = useState<Block[]>(note.blocks);
  const [tags, setTags] = useState<string[]>(note.tags);
  const [tagInput, setTagInput] = useState('');
  const [previewMode, setPreviewMode] = useState(false);
  const [showColors, setShowColors] = useState(false);
  const [showShare, setShowShare] = useState(false);
  const [copiedShare, setCopiedShare] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState('');
  const [lightboxUrl, setLightboxUrl] = useState<string | null>(null);
  const [focusedTextBlockId, setFocusedTextBlockId] = useState<string | null>(null);

  const saveTimerRef = useRef<number | null>(null);
  const titleInputRef = useRef<HTMLInputElement>(null);
  const photoInputRef = useRef<HTMLInputElement>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const noteIdRef = useRef(note.id);

  // Sync local state when switching to a different note
  useEffect(() => {
    if (noteIdRef.current !== note.id) {
      if (saveTimerRef.current) window.clearTimeout(saveTimerRef.current);
      noteIdRef.current = note.id;
      setTitle(note.title);
      setBlocks(note.blocks.length > 0 ? note.blocks : [{ id: makeId(), type: 'text', content: '' }]);
      setTags(note.tags);
      setShowColors(false);
      setShowShare(false);
      setUploadError('');
      setPreviewMode(false);
      if (!note.title && note.blocks.every(b => b.type === 'text' && !b.content)) {
        setTimeout(() => titleInputRef.current?.focus(), 40);
      }
    }
  }, [note]);

  // Keep external updates (pin/lock/color/section/share) in sync cleanly
  useEffect(() => {
    if (note.id === noteIdRef.current) {
      setTags(note.tags);
    }
  }, [note.id, note.tags]);

  function scheduleSave(nextTitle: string, nextBlocks: Block[], nextTags: string[] = tags) {
    if (saveTimerRef.current) window.clearTimeout(saveTimerRef.current);
    const id = note.id;
    saveTimerRef.current = window.setTimeout(() => {
      updateNote(id, { title: nextTitle, blocks: nextBlocks, tags: nextTags });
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
      updateNote(note.id, { title, blocks: next, tags });
    } else {
      scheduleSave(title, next);
    }
  }

  function updateBlock(blockId: string, updater: (b: Block) => Block, immediate = false) {
    const next = blocks.map(b => (b.id === blockId ? updater(b) : b));
    commitBlocks(next, immediate);
  }

  function removeBlock(blockId: string) {
    const next = blocks.filter(b => b.id !== blockId);
    commitBlocks(next.length > 0 ? next : [{ id: makeId(), type: 'text', content: '' }], true);
  }

  function addBlock(block: Block) {
    commitBlocks([...blocks, block], true);
  }

  function applyMarkdownSnippet(prefix: string, suffix = '') {
    const target =
      blocks.find((b): b is TextBlock => b.type === 'text' && b.id === focusedTextBlockId) ??
      [...blocks].reverse().find((b): b is TextBlock => b.type === 'text');
    if (target) {
      const updatedContent = target.content
        ? `${target.content}${target.content.endsWith('\n') || prefix.startsWith('*') ? '' : '\n'}${prefix}${suffix}`
        : `${prefix}${suffix}`;
      updateBlock(target.id, b => (b.type === 'text' ? { ...b, content: updatedContent } : b), true);
      setPreviewMode(false);
    } else {
      addBlock({ id: makeId(), type: 'text', content: `${prefix}${suffix}` });
    }
  }

  function handleAddTag() {
    const clean = tagInput.trim().replace(/^#/, '');
    if (!clean || tags.includes(clean)) {
      setTagInput('');
      return;
    }
    const next = [...tags, clean];
    setTags(next);
    setTagInput('');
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

  async function handleEnableShare() {
    const token = note.shareToken ?? (await shareNote(note.id));
    const url = `${window.location.origin}/share/${token}`;
    await navigator.clipboard?.writeText(url).catch(() => {});
    setCopiedShare(true);
    setTimeout(() => setCopiedShare(false), 2000);
  }

  if (note.isLocked && !pinUnlocked) {
    return (
      <div className="flex h-full flex-col items-center justify-center gap-4 p-8 text-center">
        {onBack && (
          <button
            type="button"
            onClick={onBack}
            className="nf-btn-secondary absolute left-4 top-4 flex h-10 w-10 items-center justify-center rounded-full"
          >
            <ArrowLeft className="h-4 w-4" />
          </button>
        )}
        <div className="flex h-16 w-16 items-center justify-center rounded-[20px] bg-[#7C3AED]/15 text-[#7C3AED]">
          <Lock className="h-8 w-8" />
        </div>
        <div>
          <h2 className="text-xl font-bold text-ink">{note.title || 'Locked Note'}</h2>
          <p className="mt-1 text-sm text-muted">This note is protected with your Vault PIN.</p>
        </div>
        <button
          type="button"
          onClick={onRequestUnlock}
          className="nf-btn-primary rounded-[12px] px-6 py-2.5 text-sm font-semibold"
        >
          Unlock with PIN
        </button>
      </div>
    );
  }

  const tint = getNoteTintStyle(note.color, resolvedDark);
  const shareUrl = note.shareToken ? `${window.location.origin}/share/${note.shareToken}` : '';

  return (
    <div
      className="relative flex h-full flex-col overflow-hidden"
      style={{ backgroundColor: note.color === 'default' ? 'var(--bg-canvas)' : tint.backgroundColor }}
    >
      {/* Top Editor Header */}
      <header
        className="flex shrink-0 items-center justify-between gap-2 border-b px-3 py-2.5 md:px-5"
        style={{ borderColor: 'var(--border-subtle)', backgroundColor: 'var(--bg-chrome)' }}
      >
        <div className="flex items-center gap-2 min-w-0">
          {onBack && (
            <button
              type="button"
              onClick={onBack}
              aria-label="Back to notes"
              className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-elevated text-ink md:hidden"
            >
              <ArrowLeft className="h-4 w-4" />
            </button>
          )}
          <span
            className="inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-[11.5px] font-semibold"
            style={{
              backgroundColor: syncStatus === 'offline' ? 'rgba(245, 158, 11, 0.14)' : 'var(--bg-elevated)',
              color: syncStatus === 'offline' ? '#F59E0B' : 'var(--muted)',
            }}
          >
            {syncStatus === 'syncing' ? (
              <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />
            ) : syncStatus === 'offline' ? (
              <CloudOff className="h-3.5 w-3.5" />
            ) : (
              <Cloud className="h-3.5 w-3.5 text-[#10B981]" />
            )}
            {syncStatus === 'syncing'
              ? 'Saving…'
              : syncStatus === 'offline'
              ? `Offline${pendingOpsCount > 0 ? ` · ${pendingOpsCount} queued` : ''}`
              : `Saved · ${formatRelativeTime(note.updatedAt)}`}
          </span>
        </div>

        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={() => setPreviewMode(p => !p)}
            title={previewMode ? 'Edit Markdown' : 'Preview Markdown'}
            className="flex h-9 items-center gap-1.5 rounded-[10px] px-2.5 text-xs font-semibold transition-colors"
            style={{
              backgroundColor: previewMode ? 'var(--accent-soft)' : 'var(--bg-elevated)',
              color: previewMode ? 'var(--accent)' : 'var(--ink)',
            }}
          >
            {previewMode ? <Pencil className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
            <span className="hidden sm:inline">{previewMode ? 'Edit' : 'Preview'}</span>
          </button>

          <button
            type="button"
            onClick={() => togglePin(note.id)}
            title={note.isPinned ? 'Unpin note' : 'Pin note'}
            className="flex h-9 w-9 items-center justify-center rounded-[10px] transition-colors"
            style={{
              backgroundColor: note.isPinned ? 'var(--accent-soft)' : 'transparent',
              color: note.isPinned ? 'var(--accent)' : 'var(--muted)',
            }}
          >
            <Pin className="h-4 w-4" />
          </button>

          <button
            type="button"
            onClick={handleLockAction}
            title={note.isLocked ? 'Unlock note' : 'Lock note'}
            className="flex h-9 w-9 items-center justify-center rounded-[10px] transition-colors"
            style={{
              backgroundColor: note.isLocked ? 'rgba(124, 58, 237, 0.16)' : 'transparent',
              color: note.isLocked ? '#7C3AED' : 'var(--muted)',
            }}
          >
            {note.isLocked ? <Lock className="h-4 w-4" /> : <LockOpen className="h-4 w-4" />}
          </button>

          <button
            type="button"
            onClick={() => {
              setShowColors(s => !s);
              setShowShare(false);
            }}
            title="Note color"
            className="flex h-9 w-9 items-center justify-center rounded-[10px] text-muted hover:bg-elevated hover:text-ink"
          >
            <Palette className="h-4 w-4" />
          </button>

          <button
            type="button"
            onClick={() => {
              setShowShare(s => !s);
              setShowColors(false);
            }}
            title="Share note"
            className="flex h-9 w-9 items-center justify-center rounded-[10px] transition-colors"
            style={{
              backgroundColor: note.shareToken ? 'var(--accent-soft)' : 'transparent',
              color: note.shareToken ? 'var(--accent)' : 'var(--muted)',
            }}
          >
            <Share2 className="h-4 w-4" />
          </button>

          <button
            type="button"
            onClick={() => void deleteNote(note.id)}
            title="Move to trash"
            className="flex h-9 w-9 items-center justify-center rounded-[10px] text-muted hover:bg-[#EA4335]/10 hover:text-[#EA4335]"
          >
            <Trash2 className="h-4 w-4" />
          </button>
        </div>
      </header>

      {/* Color picker popover */}
      {showColors && (
        <div
          className="flex flex-wrap items-center gap-2 border-b px-4 py-2.5"
          style={{ borderColor: 'var(--border-subtle)', backgroundColor: 'var(--bg-surface)' }}
        >
          <span className="text-xs font-semibold text-muted mr-1">Tint:</span>
          {NOTE_TINTS.map(t => (
            <button
              key={t.value}
              type="button"
              onClick={() => {
                updateNote(note.id, { color: t.value as NoteColor });
                setShowColors(false);
              }}
              title={t.label}
              className="flex h-7 w-7 items-center justify-center rounded-full border-2 transition-transform hover:scale-110"
              style={{
                backgroundColor: t.swatch,
                borderColor: note.color === t.value ? 'var(--ink)' : 'transparent',
              }}
            >
              {note.color === t.value && <Check className="h-3.5 w-3.5 text-white" />}
            </button>
          ))}
        </div>
      )}

      {/* Share popover */}
      {showShare && (
        <div
          className="flex flex-wrap items-center justify-between gap-3 border-b px-4 py-3 text-sm"
          style={{ borderColor: 'var(--border-subtle)', backgroundColor: 'var(--bg-surface)' }}
        >
          {note.shareToken ? (
            <>
              <div className="min-w-0 flex-1">
                <p className="text-xs font-semibold text-muted">Public Share Link</p>
                <p className="truncate text-xs font-mono text-ink">{shareUrl}</p>
              </div>
              <div className="flex items-center gap-2">
                <label className="flex items-center gap-1.5 text-xs font-medium text-ink">
                  <input
                    type="checkbox"
                    checked={note.shareCanEdit}
                    onChange={e => setShareCanEdit(note.id, e.target.checked)}
                    className="accent-[var(--accent)]"
                  />
                  Allow edits
                </label>
                <button
                  type="button"
                  onClick={() => void handleEnableShare()}
                  className="nf-btn-secondary inline-flex items-center gap-1 rounded-[10px] px-2.5 py-1.5 text-xs font-semibold"
                >
                  {copiedShare ? <Check className="h-3.5 w-3.5 text-[#10B981]" /> : <Copy className="h-3.5 w-3.5" />}
                  {copiedShare ? 'Copied' : 'Copy'}
                </button>
                <button
                  type="button"
                  onClick={() => unshareNote(note.id)}
                  className="rounded-[10px] bg-[#EA4335]/12 px-2.5 py-1.5 text-xs font-semibold text-[#EA4335]"
                >
                  Stop sharing
                </button>
              </div>
            </>
          ) : (
            <div className="flex w-full items-center justify-between gap-3">
              <span className="text-xs text-muted">Create a public link anyone can view (and optionally edit).</span>
              <button
                type="button"
                onClick={() => void handleEnableShare()}
                className="nf-btn-primary rounded-[10px] px-3.5 py-1.5 text-xs font-semibold"
              >
                Create Share Link
              </button>
            </div>
          )}
        </div>
      )}

      {/* Scrollable Editor Surface */}
      <div className="flex-1 overflow-y-auto px-4 pb-28 pt-5 md:px-10 md:pb-24">
        <div className="mx-auto max-w-[780px] space-y-4">
          {/* Title */}
          <input
            ref={titleInputRef}
            type="text"
            value={title}
            onChange={e => handleTitleChange(e.target.value)}
            placeholder="Note title…"
            className="w-full bg-transparent text-[24px] font-bold tracking-[-0.025em] text-ink placeholder:text-muted/60 focus:outline-none"
          />

          {/* Metadata row: Folder selector + inline tag chips */}
          <div className="flex flex-wrap items-center gap-2">
            <div className="inline-flex items-center gap-1.5 rounded-full bg-elevated px-2.5 py-1 text-xs font-medium text-ink">
              <Folder className="h-3.5 w-3.5 text-accent" />
              <select
                aria-label="Folder"
                value={note.sectionId ?? ''}
                onChange={e => updateNote(note.id, { sectionId: e.target.value || null })}
                className="bg-transparent pr-1 text-xs font-semibold text-ink focus:outline-none"
              >
                <option value="">Unfiled</option>
                {sections.map(s => (
                  <option key={s.id} value={s.id}>
                    {s.name}
                  </option>
                ))}
              </select>
            </div>

            {tags.map(t => (
              <span
                key={t}
                className="inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-semibold"
                style={{ backgroundColor: 'var(--accent-soft)', color: 'var(--accent)' }}
              >
                #{t}
                <button
                  type="button"
                  onClick={() => handleRemoveTag(t)}
                  aria-label={`Remove tag ${t}`}
                  className="hover:opacity-75"
                >
                  <X className="h-3 w-3" />
                </button>
              </span>
            ))}

            <form
              onSubmit={e => {
                e.preventDefault();
                handleAddTag();
              }}
              className="inline-flex items-center gap-1 rounded-full bg-elevated px-2.5 py-1"
            >
              <Tag className="h-3 w-3 text-muted" />
              <input
                type="text"
                value={tagInput}
                onChange={e => setTagInput(e.target.value)}
                placeholder="Add tag…"
                className="w-20 bg-transparent text-xs text-ink placeholder:text-muted focus:w-28 focus:outline-none transition-all"
              />
            </form>
          </div>

          {uploadError && (
            <div className="rounded-[12px] bg-[#EA4335]/12 px-3 py-2 text-xs font-semibold text-[#EA4335]">
              {uploadError}
            </div>
          )}

          {/* Ordered Blocks */}
          <div className="space-y-3 pt-1">
            {blocks.map(block => {
              if (block.type === 'text') {
                return (
                  <div key={block.id} className="group relative">
                    {previewMode ? (
                      <div
                        className="min-h-[40px] rounded-[12px] p-1 text-[15px] text-ink"
                        dangerouslySetInnerHTML={{
                          __html: block.content.trim()
                            ? renderMarkdownHtml(block.content)
                            : '<p class="text-sm text-muted">Empty note block</p>',
                        }}
                      />
                    ) : (
                      <textarea
                        value={block.content}
                        onFocus={() => setFocusedTextBlockId(block.id)}
                        onChange={e => {
                          const val = e.target.value;
                          e.target.style.height = 'auto';
                          e.target.style.height = `${e.target.scrollHeight}px`;
                          updateBlock(block.id, b => (b.type === 'text' ? { ...b, content: val } : b));
                        }}
                        rows={Math.max(3, block.content.split('\n').length + 1)}
                        placeholder="Start typing Markdown, ideas, or meeting notes…"
                        className="w-full resize-none rounded-[12px] bg-transparent py-1 text-[15.5px] leading-[1.65] text-ink placeholder:text-muted/60 focus:outline-none"
                      />
                    )}
                    {blocks.length > 1 && (
                      <button
                        type="button"
                        onClick={() => removeBlock(block.id)}
                        title="Remove block"
                        className="absolute -right-1 top-1 hidden h-7 w-7 items-center justify-center rounded-full bg-elevated text-muted hover:text-[#EA4335] group-hover:flex"
                      >
                        <X className="h-3.5 w-3.5" />
                      </button>
                    )}
                  </div>
                );
              }

              if (block.type === 'checklist') {
                const doneCount = block.items.filter(i => i.checked).length;
                return (
                  <div
                    key={block.id}
                    className="nf-card p-3.5 space-y-2"
                  >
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
                              updateBlock(
                                block.id,
                                b =>
                                  b.type === 'checklist'
                                    ? { ...b, items: b.items.filter(i => !i.checked) }
                                    : b,
                                true
                              )
                            }
                            className="text-[11px] text-accent hover:underline"
                          >
                            Clear done
                          </button>
                        )}
                        <button
                          type="button"
                          onClick={() => removeBlock(block.id)}
                          className="text-muted hover:text-[#EA4335]"
                          aria-label="Remove checklist"
                        >
                          <X className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    </div>

                    {block.items.map((item, idx) => (
                      <div key={item.id} className="flex items-center gap-2.5">
                        <button
                          type="button"
                          onClick={() =>
                            updateBlock(
                              block.id,
                              b =>
                                b.type === 'checklist'
                                  ? {
                                      ...b,
                                      items: b.items.map(it =>
                                        it.id === item.id ? { ...it, checked: !it.checked } : it
                                      ),
                                    }
                                  : b,
                              true
                            )
                          }
                          aria-label={item.checked ? 'Mark incomplete' : 'Mark complete'}
                          className="flex h-5 w-5 shrink-0 items-center justify-center rounded-[6px] border transition-colors"
                          style={{
                            backgroundColor: item.checked ? 'var(--accent)' : 'transparent',
                            borderColor: item.checked ? 'var(--accent)' : 'var(--border-strong)',
                          }}
                        >
                          {item.checked && <Check className="h-3.5 w-3.5 text-white" strokeWidth={3} />}
                        </button>
                        <input
                          type="text"
                          value={item.text}
                          onChange={e => {
                            const val = e.target.value;
                            updateBlock(block.id, b =>
                              b.type === 'checklist'
                                ? { ...b, items: b.items.map(it => (it.id === item.id ? { ...it, text: val } : it)) }
                                : b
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
                              updateBlock(
                                block.id,
                                b =>
                                  b.type === 'checklist'
                                    ? { ...b, items: b.items.filter(it => it.id !== item.id) }
                                    : b,
                                true
                              );
                            }
                          }}
                          placeholder="To-do item…"
                          className={`flex-1 bg-transparent text-[15px] focus:outline-none ${
                            item.checked ? 'line-through text-muted' : 'text-ink'
                          }`}
                        />
                      </div>
                    ))}

                    <button
                      type="button"
                      onClick={() =>
                        updateBlock(
                          block.id,
                          b =>
                            b.type === 'checklist'
                              ? { ...b, items: [...b.items, { id: makeId(), text: '', checked: false }] }
                              : b,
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
                  <div key={block.id} className="nf-card p-3.5 space-y-2">
                    <div className="flex items-center justify-between text-xs font-semibold text-muted">
                      <span className="inline-flex items-center gap-1.5">
                        <List className="h-3.5 w-3.5 text-accent" /> Bullet List
                      </span>
                      <button
                        type="button"
                        onClick={() => removeBlock(block.id)}
                        className="text-muted hover:text-[#EA4335]"
                        aria-label="Remove bullet list"
                      >
                        <X className="h-3.5 w-3.5" />
                      </button>
                    </div>
                    {block.items.map((item, idx) => (
                      <div key={item.id} className="flex items-center gap-2.5">
                        <span className="h-1.5 w-1.5 shrink-0 rounded-full bg-accent" />
                        <input
                          type="text"
                          value={item.text}
                          onChange={e => {
                            const val = e.target.value;
                            updateBlock(block.id, b =>
                              b.type === 'bullet'
                                ? { ...b, items: b.items.map(it => (it.id === item.id ? { ...it, text: val } : it)) }
                                : b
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
                              updateBlock(
                                block.id,
                                b =>
                                  b.type === 'bullet'
                                    ? { ...b, items: b.items.filter(it => it.id !== item.id) }
                                    : b,
                                true
                              );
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
                        updateBlock(
                          block.id,
                          b => (b.type === 'bullet' ? { ...b, items: [...b.items, { id: makeId(), text: '' }] } : b),
                          true
                        )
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
                  <div key={block.id} className="nf-card overflow-hidden">
                    <div
                      className="flex items-center justify-between border-b px-3 py-2 text-xs"
                      style={{ borderColor: 'var(--border-subtle)', backgroundColor: 'var(--bg-elevated)' }}
                    >
                      <select
                        value={block.language || 'plaintext'}
                        onChange={e => {
                          const lang = e.target.value;
                          updateBlock(block.id, b => (b.type === 'code' ? { ...b, language: lang } : b), true);
                        }}
                        className="bg-transparent font-semibold text-ink focus:outline-none"
                      >
                        {CODE_LANGUAGES.map(l => (
                          <option key={l} value={l}>
                            {l}
                          </option>
                        ))}
                      </select>
                      <button
                        type="button"
                        onClick={() => removeBlock(block.id)}
                        className="text-muted hover:text-[#EA4335]"
                        aria-label="Remove code block"
                      >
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
                  <div key={block.id} className="nf-card overflow-hidden">
                    {resolved ? (
                      <div className="relative">
                        <img
                          src={resolved}
                          alt={block.caption || 'Note photo'}
                          onClick={() => setLightboxUrl(resolved)}
                          className="max-h-[380px] w-full cursor-zoom-in object-cover"
                        />
                        <button
                          type="button"
                          onClick={() => removeBlock(block.id)}
                          aria-label="Remove photo"
                          className="absolute right-2.5 top-2.5 flex h-8 w-8 items-center justify-center rounded-full bg-black/55 text-white backdrop-blur-sm hover:bg-black/75"
                        >
                          <X className="h-4 w-4" />
                        </button>
                      </div>
                    ) : null}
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
                  <div key={block.id} className="nf-card flex items-center justify-between gap-3 p-3">
                    <div className="flex min-w-0 items-center gap-3">
                      <div
                        className="flex h-10 w-10 shrink-0 items-center justify-center rounded-[12px]"
                        style={{ backgroundColor: 'var(--accent-soft)', color: 'var(--accent)' }}
                      >
                        <FileText className="h-5 w-5" />
                      </div>
                      <div className="min-w-0">
                        <p className="truncate text-sm font-semibold text-ink">{block.filename}</p>
                        <p className="text-xs text-muted">{formatFileSize(block.size)}</p>
                      </div>
                    </div>
                    <div className="flex items-center gap-1.5">
                      <a
                        href={resolved}
                        target="_blank"
                        rel="noopener noreferrer"
                        download={block.filename}
                        className="nf-btn-secondary flex h-9 w-9 items-center justify-center rounded-[10px]"
                        title="Download file"
                      >
                        <Download className="h-4 w-4" />
                      </a>
                      <button
                        type="button"
                        onClick={() => removeBlock(block.id)}
                        className="flex h-9 w-9 items-center justify-center rounded-[10px] text-muted hover:bg-[#EA4335]/10 hover:text-[#EA4335]"
                        aria-label="Remove attachment"
                      >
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

      {/* Floating Glass Quick-Format & Block Insertion Bar */}
      <div className="pointer-events-none absolute inset-x-0 bottom-3 z-20 flex justify-center px-3 md:bottom-4">
        <div className="nf-glass pointer-events-auto flex max-w-full items-center gap-1 overflow-x-auto rounded-full px-2.5 py-1.5">
          <button
            type="button"
            onClick={() => applyMarkdownSnippet('## ')}
            title="Heading"
            className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-ink hover:bg-elevated"
          >
            <Heading2 className="h-4 w-4" />
          </button>
          <button
            type="button"
            onClick={() => applyMarkdownSnippet('**', '**')}
            title="Bold"
            className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-ink hover:bg-elevated"
          >
            <Bold className="h-4 w-4" />
          </button>
          <button
            type="button"
            onClick={() => applyMarkdownSnippet('*', '*')}
            title="Italic"
            className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-ink hover:bg-elevated"
          >
            <Italic className="h-4 w-4" />
          </button>
          <button
            type="button"
            onClick={() => applyMarkdownSnippet('> ')}
            title="Quote"
            className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-ink hover:bg-elevated"
          >
            <Quote className="h-4 w-4" />
          </button>

          <span className="mx-1 h-5 w-px shrink-0" style={{ backgroundColor: 'var(--border-strong)' }} />

          <button
            type="button"
            onClick={() =>
              addBlock({
                id: makeId(),
                type: 'checklist',
                items: [{ id: makeId(), text: '', checked: false }],
              } as ChecklistBlock)
            }
            className="flex h-9 shrink-0 items-center gap-1.5 rounded-full px-3 text-xs font-semibold text-ink hover:bg-elevated"
          >
            <CheckSquare className="h-4 w-4 text-accent" />
            <span>Checklist</span>
          </button>
          <button
            type="button"
            onClick={() =>
              addBlock({
                id: makeId(),
                type: 'bullet',
                items: [{ id: makeId(), text: '' }],
              } as BulletBlock)
            }
            className="flex h-9 shrink-0 items-center gap-1.5 rounded-full px-3 text-xs font-semibold text-ink hover:bg-elevated"
          >
            <List className="h-4 w-4 text-accent" />
            <span className="hidden sm:inline">Bullets</span>
          </button>
          <button
            type="button"
            onClick={() =>
              addBlock({
                id: makeId(),
                type: 'code',
                code: '',
                language: 'typescript',
              } as CodeBlock)
            }
            className="flex h-9 shrink-0 items-center gap-1.5 rounded-full px-3 text-xs font-semibold text-ink hover:bg-elevated"
          >
            <Code2 className="h-4 w-4 text-accent" />
            <span className="hidden sm:inline">Code</span>
          </button>
          <button
            type="button"
            disabled={uploading}
            onClick={() => photoInputRef.current?.click()}
            className="flex h-9 shrink-0 items-center gap-1.5 rounded-full px-3 text-xs font-semibold text-ink hover:bg-elevated disabled:opacity-50"
          >
            {uploading ? <Loader2 className="h-4 w-4 animate-spin text-accent" /> : <ImageIcon className="h-4 w-4 text-accent" />}
            <span className="hidden sm:inline">Photo</span>
          </button>
          <button
            type="button"
            disabled={uploading}
            onClick={() => fileInputRef.current?.click()}
            className="flex h-9 shrink-0 items-center gap-1.5 rounded-full px-3 text-xs font-semibold text-ink hover:bg-elevated disabled:opacity-50"
          >
            <Paperclip className="h-4 w-4 text-accent" />
            <span className="hidden sm:inline">File</span>
          </button>
        </div>
      </div>

      <input
        ref={photoInputRef}
        type="file"
        accept="image/*"
        multiple
        className="hidden"
        onChange={e => void handlePhotoUpload(e.target.files)}
      />
      <input
        ref={fileInputRef}
        type="file"
        multiple
        className="hidden"
        onChange={e => void handleFileUpload(e.target.files)}
      />

      {/* Fullscreen Photo Lightbox */}
      {lightboxUrl && (
        <div
          onClick={() => setLightboxUrl(null)}
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/85 p-4 backdrop-blur-sm"
        >
          <button
            type="button"
            onClick={() => setLightboxUrl(null)}
            className="absolute right-4 top-4 flex h-10 w-10 items-center justify-center rounded-full bg-white/15 text-white"
          >
            <X className="h-5 w-5" />
          </button>
          <img src={lightboxUrl} alt="Attachment preview" className="max-h-[90vh] max-w-[92vw] rounded-[16px] object-contain" />
        </div>
      )}
    </div>
  );
}
