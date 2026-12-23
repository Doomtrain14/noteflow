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
  const complete = progress.total > 0 && progress.done === progress.total;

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
      className="nf-card nf-card-interactive group relative flex flex-col gap-2 overflow-hidden p-3.5 text-left"
      style={{
        backgroundColor: tint.backgroundColor,
        borderColor: selected ? 'var(--accent)' : tint.borderColor,
        boxShadow: selected ? '0 0 0 3px var(--accent-soft)' : undefined,
      }}
    >
      {note.color !== 'default' && (
        <span aria-hidden="true" className="absolute inset-y-0 left-0 w-[3px]" style={{ background: tint.borderColor }} />
      )}
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-1.5">
            {note.isPinned && <Pin className="h-3.5 w-3.5 shrink-0 text-accent" />}
            {note.isLocked && <Lock className="h-3.5 w-3.5 shrink-0" style={{ color: 'var(--vault)' }} />}
            <h3 className="truncate text-[15px] font-semibold tracking-[-0.015em] text-ink">
              {note.title.trim() || 'Untitled Note'}
            </h3>
          </div>
          <p className="mt-0.5 text-[11.5px] font-medium text-muted">{formatRelativeTime(note.updatedAt)}</p>
        </div>

        {firstPhoto && (
          <img
            src={resolveFileUrl(firstPhoto)}
            alt=""
            loading="lazy"
            className="h-12 w-12 shrink-0 rounded-sm border object-cover"
            style={{ borderColor: 'var(--border-subtle)' }}
          />
        )}
      </div>

      {lockedHidden ? (
        <div className="flex items-center gap-2 rounded-sm bg-elevated px-2.5 py-2 text-[12.5px] font-medium text-muted">
          <Lock className="h-3.5 w-3.5" style={{ color: 'var(--vault)' }} />
          <span>Locked note — enter PIN to view</span>
        </div>
      ) : (
        excerpt && <p className="line-clamp-2 text-[13.5px] leading-[1.45] text-muted">{excerpt}</p>
      )}

      {(progress.total > 0 || hasFiles || section || (!lockedHidden && note.tags.length > 0)) && (
        <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
          {progress.total > 0 && (
            <span
              className="nf-chip"
              style={{
                background: complete ? 'color-mix(in srgb, var(--success) 14%, transparent)' : 'var(--accent-soft)',
                color: complete ? 'var(--success)' : 'var(--accent)',
              }}
            >
              <CheckSquare className="h-3 w-3" />
              {progress.done}/{progress.total}
            </span>
          )}
          {firstPhoto ? (
            <span className="nf-chip">
              <Image className="h-3 w-3" />
              Photo
            </span>
          ) : (
            hasFiles && (
              <span className="nf-chip">
                <FileText className="h-3 w-3" />
                File
              </span>
            )
          )}
          {section && (
            <span className="nf-chip">
              <Folder className="h-3 w-3" />
              {section.name}
            </span>
          )}
          {!lockedHidden &&
            note.tags.slice(0, 3).map(tag => (
              <span key={tag} className="nf-chip">
                #{tag}
              </span>
            ))}
          {!lockedHidden && note.tags.length > 3 && (
            <span className="text-[11px] font-medium text-muted">+{note.tags.length - 3}</span>
          )}
        </div>
      )}

      {isTrash && (
        <div className="mt-1 flex items-center gap-2 border-t pt-2.5" style={{ borderColor: 'var(--border-subtle)' }}>
          <button
            type="button"
            onClick={e => {
              e.stopPropagation();
              onRestore?.();
            }}
            className="nf-btn nf-btn-secondary h-8 flex-1 text-xs"
          >
            <RotateCcw className="h-3.5 w-3.5" /> Restore
          </button>
          <button
            type="button"
            onClick={e => {
              e.stopPropagation();
              onPermanentDelete?.();
            }}
            className="nf-btn nf-btn-danger h-8 flex-1 text-xs"
          >
            <Trash2 className="h-3.5 w-3.5" /> Delete Forever
          </button>
        </div>
      )}
    </div>
  );
}
