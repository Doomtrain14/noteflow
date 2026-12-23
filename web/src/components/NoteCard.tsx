import { CheckSquare, FileText, Folder, Image, Lock, Pin, RotateCcw, Trash2 } from 'lucide-react';
import type { CSSProperties, ReactNode } from 'react';
import { resolveFileUrl } from '../lib/pocketbase';
import type { Note, NotesLayout, Section } from '../types';
import { formatRelativeTime } from '../utils/dates';
import { extractPlainText, getChecklistProgress, getFirstPhotoUrl, hasAttachments } from '../utils/markdown';
import { getNoteTintStyle } from '../utils/theme';
import { FadeImage } from './FadeImage';

interface NoteCardProps {
  note: Note;
  section?: Section;
  selected?: boolean;
  dark: boolean;
  vaultUnlocked: boolean;
  isTrash?: boolean;
  variant?: NotesLayout;
  now?: Date;
  onSelect: () => void;
  onRestore?: () => void;
  onPermanentDelete?: () => void;
}

function ProgressChip({ done, total }: { done: number; total: number }) {
  const complete = done === total;
  return (
    <span
      className="nf-chip"
      style={{
        background: complete ? 'color-mix(in srgb, var(--success) 14%, transparent)' : 'var(--accent-soft)',
        color: complete ? 'var(--success)' : 'var(--accent)',
      }}
    >
      <CheckSquare className="h-3 w-3" />
      {done}/{total}
    </span>
  );
}

function TrashActions({
  mode,
  onRestore,
  onPermanentDelete,
}: {
  mode: 'full' | 'compact' | 'icon';
  onRestore?: () => void;
  onPermanentDelete?: () => void;
}) {
  const size = mode === 'full' ? '' : 'h-8 px-2 text-xs';
  return (
    <div className="flex items-center gap-2 border-t pt-2.5" style={{ borderColor: 'var(--border-subtle)' }}>
      <button
        type="button"
        onClick={e => {
          e.stopPropagation();
          onRestore?.();
        }}
        aria-label="Restore note"
        title="Restore"
        className={`nf-btn nf-btn-secondary nf-btn-sm min-w-0 flex-1 ${size}`}
      >
        <RotateCcw className="h-3.5 w-3.5 shrink-0" /> {mode !== 'icon' && 'Restore'}
      </button>
      <button
        type="button"
        onClick={e => {
          e.stopPropagation();
          onPermanentDelete?.();
        }}
        aria-label="Delete forever"
        title="Delete forever"
        className={`nf-btn nf-btn-danger nf-btn-sm min-w-0 flex-1 ${size}`}
      >
        <Trash2 className="h-3.5 w-3.5 shrink-0" /> {mode === 'full' ? 'Delete Forever' : mode === 'compact' ? 'Delete' : null}
      </button>
    </div>
  );
}

export function NoteCard({
  note,
  section,
  selected = false,
  dark,
  vaultUnlocked,
  isTrash = false,
  variant = 'list',
  now,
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
  const updatedLabel = formatRelativeTime(note.updatedAt, now);
  const title = note.title.trim() || 'Untitled Note';
  const tags = lockedHidden ? [] : note.tags;
  const isGrid = variant === 'grid2' || variant === 'grid3';

  const frameStyle: CSSProperties = {
    backgroundColor: tint.backgroundColor,
    borderColor: selected ? 'var(--accent)' : tint.borderColor,
    boxShadow: selected ? '0 0 0 3px var(--accent-soft)' : undefined,
  };

  const frame = (className: string, children: ReactNode) => (
    <div
      role="button"
      tabIndex={0}
      aria-label={title}
      aria-current={selected ? 'true' : undefined}
      onClick={onSelect}
      onKeyDown={e => {
        if (e.target !== e.currentTarget) return;
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onSelect();
        }
      }}
      className={`nf-card nf-card-interactive group relative overflow-hidden text-left ${className}`}
      style={frameStyle}
    >
      {note.color !== 'default' && (
        <span aria-hidden="true" className="absolute inset-y-0 left-0 z-[1] w-[3px]" style={{ background: tint.borderColor }} />
      )}
      {children}
    </div>
  );

  const titleIcons = (
    <>
      {note.isPinned && <Pin className="h-3.5 w-3.5 shrink-0 text-accent" />}
      {note.isLocked && <Lock className="h-3.5 w-3.5 shrink-0" style={{ color: 'var(--vault)' }} />}
    </>
  );

  const lockedHint = (
    <div className="flex items-center gap-2 rounded-md bg-elevated px-2.5 py-2 text-[12.5px] font-medium text-muted">
      <Lock className="h-3.5 w-3.5 shrink-0" style={{ color: 'var(--vault)' }} />
      <span>Locked note — enter PIN to view</span>
    </div>
  );

  if (isGrid) {
    const grid3 = variant === 'grid3';
    return frame(
      'flex flex-col',
      <>
        {firstPhoto && (
          <FadeImage
            src={resolveFileUrl(firstPhoto)}
            alt=""
            loading="lazy"
            className="aspect-[16/10] w-full border-b object-cover"
            style={{ borderColor: 'var(--border-subtle)' }}
          />
        )}
        <div className={`flex flex-col ${grid3 ? 'gap-1.5 p-2.5' : 'gap-2 p-3'}`}>
          <div className="flex items-start gap-1.5">
            {(note.isPinned || note.isLocked) && <span className="mt-[3px] flex shrink-0 gap-1">{titleIcons}</span>}
            <h3 className={`line-clamp-2 font-semibold leading-snug tracking-[-0.01em] text-ink ${grid3 ? 'text-[13px]' : 'text-[14.5px]'}`}>
              {title}
            </h3>
          </div>
          {lockedHidden ? (
            <p className="flex items-start gap-1.5 text-[12px] font-medium leading-snug text-muted">
              <Lock className="mt-0.5 h-3 w-3 shrink-0" style={{ color: 'var(--vault)' }} />
              Locked note — enter PIN to view
            </p>
          ) : (
            excerpt && (
              <p className={`text-muted ${grid3 ? 'line-clamp-3 text-[12px] leading-[1.4]' : 'line-clamp-5 text-[12.5px] leading-[1.45]'}`}>
                {excerpt}
              </p>
            )
          )}
          {(progress.total > 0 || (!grid3 && tags.length > 0)) && (
            <div className="flex flex-wrap items-center gap-1">
              {progress.total > 0 && <ProgressChip {...progress} />}
              {!grid3 && tags[0] && <span className="nf-chip max-w-full truncate">#{tags[0]}</span>}
            </div>
          )}
          {updatedLabel && <p className="text-[11px] font-medium text-muted">{updatedLabel}</p>}
          {isTrash && <TrashActions mode="icon" onRestore={onRestore} onPermanentDelete={onPermanentDelete} />}
        </div>
      </>
    );
  }

  if (variant === 'timeline') {
    return frame(
      'flex flex-col gap-1.5 p-3',
      <>
        <div className="flex items-start gap-2.5">
          <div className="min-w-0 flex-1">
            <div className="flex items-center gap-1.5">
              {titleIcons}
              <h3 className="truncate text-[14.5px] font-semibold tracking-[-0.01em] text-ink">{title}</h3>
              {updatedLabel && <span className="ml-auto shrink-0 pl-1 text-[11px] font-medium text-muted">{updatedLabel}</span>}
            </div>
            {lockedHidden ? (
              <p className="mt-1 text-[12.5px] font-medium text-muted">Locked note — enter PIN to view</p>
            ) : (
              excerpt && <p className="mt-1 line-clamp-2 text-[13px] leading-[1.45] text-muted">{excerpt}</p>
            )}
          </div>
          {firstPhoto && (
            <FadeImage
              src={resolveFileUrl(firstPhoto)}
              alt=""
              loading="lazy"
              className="h-11 w-11 shrink-0 rounded-md border object-cover"
              style={{ borderColor: 'var(--border-subtle)' }}
            />
          )}
        </div>
        {(progress.total > 0 || section || tags.length > 0) && (
          <div className="flex flex-wrap items-center gap-1.5">
            {progress.total > 0 && <ProgressChip {...progress} />}
            {section && (
              <span className="nf-chip">
                <Folder className="h-3 w-3" />
                {section.name}
              </span>
            )}
            {tags.slice(0, 2).map(tag => (
              <span key={tag} className="nf-chip">
                #{tag}
              </span>
            ))}
          </div>
        )}
        {isTrash && <TrashActions mode="compact" onRestore={onRestore} onPermanentDelete={onPermanentDelete} />}
      </>
    );
  }

  return frame(
    'flex flex-col gap-2 p-3.5',
    <>
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0 flex-1">
          <div className="flex items-center gap-1.5">
            {titleIcons}
            <h3 className="truncate text-[15px] font-semibold tracking-[-0.015em] text-ink">{title}</h3>
          </div>
          {updatedLabel && <p className="mt-0.5 text-[11.5px] font-medium text-muted">{updatedLabel}</p>}
        </div>

        {firstPhoto && (
          <FadeImage
            src={resolveFileUrl(firstPhoto)}
            alt=""
            loading="lazy"
            className="h-12 w-12 shrink-0 rounded-md border object-cover"
            style={{ borderColor: 'var(--border-subtle)' }}
          />
        )}
      </div>

      {lockedHidden ? lockedHint : excerpt && <p className="line-clamp-2 text-[13.5px] leading-[1.45] text-muted">{excerpt}</p>}

      {(progress.total > 0 || hasFiles || section || tags.length > 0) && (
        <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
          {progress.total > 0 && <ProgressChip {...progress} />}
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
          {tags.slice(0, 3).map(tag => (
            <span key={tag} className="nf-chip">
              #{tag}
            </span>
          ))}
          {tags.length > 3 && <span className="text-[11px] font-medium text-muted">+{tags.length - 3}</span>}
        </div>
      )}

      {isTrash && <TrashActions mode="full" onRestore={onRestore} onPermanentDelete={onPermanentDelete} />}
    </>
  );
}
