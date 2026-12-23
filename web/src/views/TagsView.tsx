import { ChevronRight, Hash, Tag } from 'lucide-react';
import { Reveal } from '../components/BubbleReveal';
import { useNotes } from '../context/NotesContext';

interface TagsViewProps {
  onOpenTag: (tag: string) => void;
}

export function TagsView({ onOpenTag }: TagsViewProps) {
  const { allTags } = useNotes();

  if (allTags.length === 0) {
    return (
      <div className="nf-card nf-float-in flex flex-col items-center gap-2 p-8 text-center">
        <span className="nf-tile h-12 w-12 rounded-lg">
          <Tag className="h-6 w-6" />
        </span>
        <h3 className="text-base font-semibold text-ink">No tags yet</h3>
        <p className="max-w-[280px] text-xs text-muted">Add tags inside any note to group ideas across folders.</p>
      </div>
    );
  }

  const max = Math.max(...allTags.map(t => t.count));

  return (
    <div className="space-y-2">
      {allTags.map(({ tag, count }, i) => (
        <Reveal key={tag} itemKey={`tag:${tag}`} order={i}>
          <button
            type="button"
            onClick={() => onOpenTag(tag)}
            className="nf-card nf-card-interactive relative flex w-full items-center justify-between overflow-hidden p-3 text-left"
          >
            <span
              aria-hidden="true"
              className="absolute inset-y-0 left-0 bg-accent opacity-[0.06]"
              style={{ width: `${Math.max(8, (count / max) * 100)}%` }}
            />
            <div className="relative flex min-w-0 items-center gap-3">
              <span className="nf-tile h-9 w-9 shrink-0">
                <Hash className="h-4 w-4" />
              </span>
              <span className="truncate text-[15px] font-semibold text-ink">{tag}</span>
            </div>
            <div className="relative flex items-center gap-2">
              <span className="nf-chip">{count}</span>
              <ChevronRight className="h-4 w-4 text-muted" />
            </div>
          </button>
        </Reveal>
      ))}
    </div>
  );
}
