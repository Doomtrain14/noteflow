import { CheckSquare, FileText, Folder, Image, Lock, Pin, RotateCcw, Trash2 } from 'lucide-react';
import { resolveFileUrl } from '../lib/pocketbase';
import type { Note, Section } from '../types';
import {
  extractPlainText,
  formatRelativeTime,
  getChecklistProgress,
  getFirstPhotoUrl,
  hasAttachments,
} from '../utils/markdown';
import { getNoteTintStyle } from '../utils/theme';

interface NoteCardProps {
  note: Note;
  section?: Section;
  selected?: boolean;
  dark: boolean;
  vaultUnlocked: boolean;
  isTrash?: boolean;
  onSelect: () => void;
  onRestore?: () => void;
  onPermanentDelete?: () => void;
}

export function NoteCard({
  note,
  section,
  selected = false,
  dark,
  vaultUnlocked,
  isTrash = false,
  onSelect,
  onRestore,
  onPermanentDelete,
}: NoteCardProps) {
  const lockedHidden = note.isLocked && !vaultUnlocked;
  const tint = getNoteTintStyle(note.color, dark);
  const progress = lockedHidden ? { done: 0, total: 0 } : getChecklistProgress(note.blocks);
  const firstPhoto = lockedHidden ? null : getFirstPhotoUrl(note);
  const excerpt = lockedHidden ? '' : extractPlainText(note.blocks);
  const hasFiles = !lockedHidden && hasAttachments(note);

  return (
    <div
      role="button"
      tabIndex={0}
      onClick={onSelect}
      onKeyDown={e => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onSelect();
        }
      }}
      className="group relative flex flex-col gap-2 rounded-[14px] border p-3.5 text-left transition-all duration-150 cursor-pointer"
      style={{
        backgroundColor: tint.backgroundColor,
        borderColor: selected ? 'var(--accent)' : tint.borderColor,
        boxShadow: selected ? '0 0 0 2px var(--accent-soft)' : undefined,
      }}
    >
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-1.5">
            {note.isPinned && <Pin className="h-3.5 w-3.5 shrink-0 text-accent" />}
            {note.isLocked && <Lock className="h-3.5 w-3.5 shrink-0 text-[#7C3AED]" />}
            <h3 className="truncate text-[15.5px] font-semibold tracking-[-0.015em] text-ink">
              {note.title.trim() || 'Untitled Note'}
            </h3>
          </div>
          <p className="mt-0.5 text-[11.5px] font-medium text-muted">
            {formatRelativeTime(note.updatedAt)}
            {section ? ` · ${section.name}` : ''}
          </p>
        </div>

        {firstPhoto && (
          <img
            src={resolveFileUrl(firstPhoto)}
            alt=""
            loading="lazy"
            className="h-12 w-12 shrink-0 rounded-[10px] object-cover border"
            style={{ borderColor: 'var(--border-subtle)' }}
          />
        )}
      </div>

      {lockedHidden ? (
        <div className="flex items-center gap-2 rounded-[10px] bg-elevated/80 px-2.5 py-2 text-[12.5px] font-medium text-muted">
          <Lock className="h-3.5 w-3.5 text-[#7C3AED]" />
          <span>Locked note — enter PIN to view</span>
        </div>
      ) : (
        excerpt && <p className="line-clamp-2 text-[13.5px] leading-[1.45] text-muted">{excerpt}</p>
      )}

      <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
        {progress.total > 0 && (
          <span
            className="inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-semibold"
            style={{
              backgroundColor: progress.done === progress.total ? 'rgba(16, 185, 129, 0.14)' : 'var(--accent-soft)',
              color: progress.done === progress.total ? '#10B981' : 'var(--accent)',
            }}
          >
            <CheckSquare className="h-3 w-3" />
            {progress.done}/{progress.total}
          </span>
        )}
        {hasFiles && !firstPhoto && (
          <span className="inline-flex items-center gap-1 rounded-full bg-elevated px-2 py-0.5 text-[11px] font-medium text-muted">
            <FileText className="h-3 w-3" />
            File
          </span>
        )}
        {firstPhoto && (
          <span className="inline-flex items-center gap-1 rounded-full bg-elevated px-2 py-0.5 text-[11px] font-medium text-muted">
            <Image className="h-3 w-3" />
            Photo
          </span>
        )}
        {section && (
          <span className="inline-flex items-center gap-1 rounded-full bg-elevated px-2 py-0.5 text-[11px] font-medium text-muted">
            <Folder className="h-3 w-3" />
            {section.name}
          </span>
        )}
        {!lockedHidden &&
          note.tags.slice(0, 3).map(tag => (
            <span
              key={tag}
              className="rounded-full px-2 py-0.5 text-[11px] font-medium text-muted bg-elevated"
            >
              #{tag}
            </span>
          ))}
        {!lockedHidden && note.tags.length > 3 && (
          <span className="text-[11px] font-medium text-muted">+{note.tags.length - 3}</span>
        )}
      </div>

      {isTrash && (
        <div className="mt-1 flex items-center gap-2 border-t pt-2" style={{ borderColor: 'var(--border-subtle)' }}>
          <button
            type="button"
            onClick={e => {
              e.stopPropagation();
              onRestore?.();
            }}
            className="nf-btn-secondary flex flex-1 items-center justify-center gap-1.5 rounded-[10px] py-1.5 text-xs font-semibold"
          >
            <RotateCcw className="h-3.5 w-3.5" /> Restore
          </button>
          <button
            type="button"
            onClick={e => {
              e.stopPropagation();
              onPermanentDelete?.();
            }}
            className="flex flex-1 items-center justify-center gap-1.5 rounded-[10px] border border-[#EA4335]/35 bg-[#EA4335]/10 py-1.5 text-xs font-semibold text-[#EA4335]"
          >
            <Trash2 className="h-3.5 w-3.5" /> Delete Forever
          </button>
        </div>
      )}
    </div>
  );
}
