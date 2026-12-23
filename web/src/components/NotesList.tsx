import { useEffect, useRef, useState, type ReactNode } from 'react';
import { CalendarDays, ChevronDown, Folder, Pin } from 'lucide-react';
import type { GroupBy, Note, NotesLayout, Section, SortOrder } from '../types';
import { formatTimelineCaption } from '../utils/dates';
import { extractPlainText, getFirstPhotoUrl } from '../utils/markdown';
import { distributeColumns, groupNotes, groupNotesByDay, type NoteGroup } from '../utils/noteGrouping';
import { NOTE_TINTS } from '../utils/theme';
import { Reveal, useFlip, useRevealKey } from './BubbleReveal';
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
  /** Off while a search is being typed (the reveal replays once typing pauses). */
  placementAnimations?: boolean;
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
  placementAnimations = true,
  onSelect,
  onRestore,
  onPermanentDelete,
}: NotesListProps) {
  const now = useNow();
  const containerRef = useRef<HTMLDivElement>(null);
  const revealKey = useRevealKey();
  const isGrid = layout === 'grid2' || layout === 'grid3';

  const groups =
    layout === 'timeline' && groupBy === 'none'
      ? groupNotesByDay(notes, sortOrder, now)
      : groupNotes(notes, groupBy, { sortOrder, sections, hideTags: n => n.isLocked && !vaultUnlocked });

  // Reading order across groups drives the reveal stagger; grid columns are split from it afterwards.
  const orderOf = new Map<string, number>();
  const firstOrder = new Map<string, number>();
  let nextOrder = 0;
  for (const group of groups) {
    firstOrder.set(group.key, nextOrder);
    for (const note of group.notes) orderOf.set(`${group.key}:${note.id}`, nextOrder++);
  }
  const columnsOf = new Map<string, Note[][]>(
    isGrid
      ? groups.map(g => [g.key, distributeColumns(g.notes, layout === 'grid2' ? 2 : 3, n => estimateHeight(n, layout, vaultUnlocked))])
      : []
  );
  const placement = groups
    .map(g => {
      const cols = columnsOf.get(g.key);
      const items = cols ? cols.flatMap((col, ci) => col.map(n => `${n.id}@${ci}`)) : g.notes.map(n => n.id);
      return `${g.key}[${items.join(',')}]`;
    })
    .join('|');
  useFlip(containerRef, placement, revealKey, placementAnimations);

  const sectionById = new Map(sections.map(s => [s.id, s]));

  const noteCard = (note: Note, variant: NotesLayout) => (
    <NoteCard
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

  const card = (note: Note, variant: NotesLayout, groupKey: string) => {
    const key = `${groupKey}:${note.id}`;
    return (
      <Reveal key={key} itemKey={key} order={orderOf.get(key) ?? 0} exitKey={`note:${note.id}`} flipKey={key} className="min-w-0">
        {noteCard(note, variant)}
      </Reveal>
    );
  };

  const header = (group: NoteGroup, children: ReactNode) => (
    <Reveal variant="header" itemKey={`header:${group.key}`} order={firstOrder.get(group.key) ?? 0} flipKey={`header:${group.key}`}>
      {children}
    </Reveal>
  );

  function renderBody(group: NoteGroup) {
    const columns = columnsOf.get(group.key);
    if (columns) {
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
            const key = `${group.key}:${note.id}`;
            return (
              <Reveal key={key} itemKey={key} order={orderOf.get(key) ?? 0} exitKey={`note:${note.id}`} flipKey={key} className="nf-timeline-item">
                {note.isPinned ? (
                  <span aria-hidden="true" className="nf-timeline-node nf-timeline-node-pin" style={{ background: nodeColor }}>
                    <Pin className="h-2.5 w-2.5" strokeWidth={2.8} />
                  </span>
                ) : (
                  <span aria-hidden="true" className="nf-timeline-node" style={{ background: nodeColor }} />
                )}
                <p className="mb-1.5 text-[11.5px] font-semibold leading-[18px] text-muted">{caption || 'No date'}</p>
                {noteCard(note, 'timeline')}
              </Reveal>
            );
          })}
        </div>
      );
    }
    return <div className="flex flex-col gap-2.5">{group.notes.map(note => card(note, 'list', group.key))}</div>;
  }

  if (layout === 'timeline') {
    return (
      <div ref={containerRef} className="nf-timeline flex flex-col gap-2">
        {groups.map((group, gi) => {
          const open = !collapsed.has(group.key);
          const bodyId = `nf-group-${gi}`;
          return (
            <section key={group.key} aria-label={groupTitle(group)}>
              {group.kind !== 'all' &&
                header(
                  group,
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
    <div ref={containerRef} className="flex flex-col gap-2.5">
      {groups.map((group, gi) => {
        if (group.kind === 'all') return <div key={group.key}>{renderBody(group)}</div>;
        const open = !collapsed.has(group.key);
        const bodyId = `nf-group-${gi}`;
        return (
          <section key={group.key} aria-label={groupTitle(group)}>
            {header(
              group,
              <button type="button" onClick={() => toggle(group.key)} aria-expanded={open} aria-controls={bodyId} className="nf-group-header">
                <GroupGlyph group={group} />
                <span className="min-w-0 truncate text-[13.5px] font-bold tracking-[-0.01em]">{groupTitle(group)}</span>
                <span className="nf-count-badge">{group.notes.length}</span>
                <span className="flex-1" />
                <ChevronDown className="nf-group-chevron h-4 w-4" />
              </button>
            )}
            <Collapsible open={open} id={bodyId}>
              <div className="pb-1 pt-1.5">{renderBody(group)}</div>
            </Collapsible>
          </section>
        );
      })}
    </div>
  );
}
