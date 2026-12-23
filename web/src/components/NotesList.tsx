import { useEffect, useState } from 'react';
import { CalendarDays, ChevronDown, Folder, Pin } from 'lucide-react';
import type { GroupBy, Note, NotesLayout, Section, SortOrder } from '../types';
import { formatTimelineCaption } from '../utils/dates';
import { extractPlainText, getFirstPhotoUrl } from '../utils/markdown';
import { distributeColumns, groupNotes, groupNotesByDay, type NoteGroup } from '../utils/noteGrouping';
import { NOTE_TINTS } from '../utils/theme';
import { Collapsible } from './Collapsible';
import { NoteCard } from './NoteCard';

/** Re-renders periodically so relative labels ("5m ago") stay fresh. */
function useNow(intervalMs = 60_000): Date {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    const t = window.setInterval(() => setNow(new Date()), intervalMs);
    return () => window.clearInterval(t);
  }, [intervalMs]);
  return now;
}

interface NotesListProps {
  notes: Note[];
  layout: NotesLayout;
  groupBy: GroupBy;
  sortOrder: SortOrder;
  sections: Section[];
  activeNoteId: string | null;
  dark: boolean;
  vaultUnlocked: boolean;
  isTrash: boolean;
  /** Collapsed group keys (kept by the parent so they survive layout switches; memory only). */
  collapsedGroups: Set<string>;
  onToggleGroup: (key: string) => void;
  onSelect: (id: string) => void;
  onRestore: (id: string) => void;
  onPermanentDelete: (id: string) => void;
}

function estimateHeight(note: Note, layout: NotesLayout, vaultUnlocked: boolean): number {
  const hidden = note.isLocked && !vaultUnlocked;
  const grid3 = layout === 'grid3';
  let h = grid3 ? 70 : 78;
  if (!hidden && getFirstPhotoUrl(note)) h += grid3 ? 70 : 110;
  const excerpt = hidden ? 40 : extractPlainText(note.blocks).length;
  const charsPerLine = grid3 ? 18 : 26;
  h += Math.min(grid3 ? 3 : 5, Math.ceil(excerpt / charsPerLine)) * (grid3 ? 17 : 18);
  if (note.title.length > charsPerLine) h += 18;
  return h;
}

function GroupGlyph({ group }: { group: NoteGroup }) {
  if (group.kind === 'folder') return <Folder className="h-4 w-4 shrink-0 text-accent" />;
  if (group.kind === 'month') return <CalendarDays className="h-4 w-4 shrink-0 text-accent" />;
  return null;
}

function groupTitle(group: NoteGroup): string {
  return group.kind === 'tag' && group.key !== 'tag:__untagged' ? `#${group.label}` : group.label;
}

export function NotesList({
  notes,
  layout,
  groupBy,
  sortOrder,
  sections,
  activeNoteId,
  dark,
  vaultUnlocked,
  isTrash,
  collapsedGroups: collapsed,
  onToggleGroup: toggle,
  onSelect,
  onRestore,
  onPermanentDelete,
}: NotesListProps) {
  const now = useNow();

  const groups =
    layout === 'timeline' && groupBy === 'none'
      ? groupNotesByDay(notes, sortOrder, now)
      : groupNotes(notes, groupBy, { sortOrder, sections, hideTags: n => n.isLocked && !vaultUnlocked });

  const sectionById = new Map(sections.map(s => [s.id, s]));

  const card = (note: Note, variant: NotesLayout, groupKey: string) => (
    <NoteCard
      key={`${groupKey}:${note.id}`}
      note={note}
      section={note.sectionId ? sectionById.get(note.sectionId) : undefined}
      selected={note.id === activeNoteId}
      dark={dark}
      vaultUnlocked={vaultUnlocked}
      isTrash={isTrash}
      variant={variant}
      now={now}
      onSelect={() => onSelect(note.id)}
      onRestore={() => onRestore(note.id)}
      onPermanentDelete={() => onPermanentDelete(note.id)}
    />
  );

  function renderBody(group: NoteGroup) {
    if (layout === 'grid2' || layout === 'grid3') {
      const columns = distributeColumns(group.notes, layout === 'grid2' ? 2 : 3, n => estimateHeight(n, layout, vaultUnlocked));
      return (
        <div className={`grid items-start ${layout === 'grid2' ? 'grid-cols-2 gap-2.5' : 'grid-cols-3 gap-2'}`}>
          {columns.map((col, ci) => (
            <div key={ci} className={`flex min-w-0 flex-col ${layout === 'grid2' ? 'gap-2.5' : 'gap-2'}`}>
              {col.map(note => card(note, layout, group.key))}
            </div>
          ))}
        </div>
      );
    }
    if (layout === 'timeline') {
      return (
        <div className="flex flex-col gap-3.5 pb-1 pt-2">
          {group.notes.map(note => {
            const tint = NOTE_TINTS.find(t => t.value === note.color);
            const nodeColor = note.color === 'default' || !tint ? 'var(--accent)' : tint.swatch;
            const caption = formatTimelineCaption(sortOrder === 'createdAt' ? note.createdAt : note.updatedAt, now);
            return (
              <div key={`${group.key}:${note.id}`} className="nf-timeline-item">
                {note.isPinned ? (
                  <span aria-hidden="true" className="nf-timeline-node nf-timeline-node-pin" style={{ background: nodeColor }}>
                    <Pin className="h-2.5 w-2.5" strokeWidth={2.8} />
                  </span>
                ) : (
                  <span aria-hidden="true" className="nf-timeline-node" style={{ background: nodeColor }} />
                )}
                <p className="mb-1.5 text-[11.5px] font-semibold leading-[18px] text-muted">{caption || 'No date'}</p>
                {card(note, 'timeline', group.key)}
              </div>
            );
          })}
        </div>
      );
    }
    return <div className="flex flex-col gap-2.5">{group.notes.map(note => card(note, 'list', group.key))}</div>;
  }

  if (layout === 'timeline') {
    return (
      <div className="nf-timeline flex flex-col gap-2">
        {groups.map((group, gi) => {
          const open = !collapsed.has(group.key);
          const bodyId = `nf-group-${gi}`;
          return (
            <section key={group.key} aria-label={groupTitle(group)}>
              {group.kind !== 'all' && (
                <button
                  type="button"
                  onClick={() => toggle(group.key)}
                  aria-expanded={open}
                  aria-controls={bodyId}
                  className="nf-timeline-pill"
                >
                  <GroupGlyph group={group} />
                  <span className="max-w-[200px] truncate">{groupTitle(group)}</span>
                  <span className="text-[11px] font-semibold text-muted">{group.notes.length}</span>
                  <ChevronDown className="nf-group-chevron h-3.5 w-3.5" />
                </button>
              )}
              <Collapsible open={open} id={bodyId}>
                {renderBody(group)}
              </Collapsible>
            </section>
          );
        })}
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-2.5">
      {groups.map((group, gi) => {
        if (group.kind === 'all') return <div key={group.key}>{renderBody(group)}</div>;
        const open = !collapsed.has(group.key);
        const bodyId = `nf-group-${gi}`;
        return (
          <section key={group.key} aria-label={groupTitle(group)}>
            <button type="button" onClick={() => toggle(group.key)} aria-expanded={open} aria-controls={bodyId} className="nf-group-header">
              <GroupGlyph group={group} />
              <span className="min-w-0 truncate text-[13.5px] font-bold tracking-[-0.01em]">{groupTitle(group)}</span>
              <span className="nf-count-badge">{group.notes.length}</span>
              <span className="flex-1" />
              <ChevronDown className="nf-group-chevron h-4 w-4" />
            </button>
            <Collapsible open={open} id={bodyId}>
              <div className="pb-1 pt-1.5">{renderBody(group)}</div>
            </Collapsible>
          </section>
        );
      })}
    </div>
  );
}
