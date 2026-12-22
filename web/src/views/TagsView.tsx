import { Hash, Tag } from 'lucide-react';
import { useNotes } from '../context/NotesContext';

interface TagsViewProps {
  onOpenTag: (tag: string) => void;
}

export function TagsView({ onOpenTag }: TagsViewProps) {
  const { allTags } = useNotes();

  if (allTags.length === 0) {
    return (
      <div className="nf-card flex flex-col items-center gap-2 p-8 text-center">
        <span
          className="flex h-12 w-12 items-center justify-center rounded-[16px]"
          style={{ backgroundColor: 'var(--accent-soft)', color: 'var(--accent)' }}
        >
          <Tag className="h-6 w-6" />
        </span>
        <h3 className="text-base font-semibold text-ink">No tags yet</h3>
        <p className="max-w-[280px] text-xs text-muted">
          Add tags inside any note to quickly group ideas across folders.
        </p>
      </div>
    );
  }

  return (
    <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 md:grid-cols-1">
      {allTags.map(({ tag, count }) => (
        <button
          key={tag}
          type="button"
          onClick={() => onOpenTag(tag)}
          className="nf-card flex items-center justify-between p-3.5 text-left"
        >
          <div className="flex items-center gap-3 min-w-0">
            <span
              className="flex h-9 w-9 shrink-0 items-center justify-center rounded-[11px]"
              style={{ backgroundColor: 'var(--accent-soft)', color: 'var(--accent)' }}
            >
              <Hash className="h-4 w-4" />
            </span>
            <span className="truncate text-[15px] font-semibold text-ink">{tag}</span>
          </div>
          <span className="rounded-full bg-elevated px-2.5 py-1 text-xs font-semibold text-muted">{count}</span>
        </button>
      ))}
    </div>
  );
}
