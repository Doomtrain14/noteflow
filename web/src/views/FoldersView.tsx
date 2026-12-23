import { useRef, useState, type FormEvent } from 'react';
import { Check, ChevronRight, Folder, FolderPlus, Inbox, Pencil, Trash2, X } from 'lucide-react';
import { Reveal, animateExit, useFlip, useRevealKey } from '../components/BubbleReveal';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { useNotes } from '../context/NotesContext';
import type { Section } from '../types';

interface FoldersViewProps {
  onOpenFolder: (sectionId: string | null) => void;
}

export function FoldersView({ onOpenFolder }: FoldersViewProps) {
  const { sections, notes, createSection, renameSection, deleteSection } = useNotes();
  const [newName, setNewName] = useState('');
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editDraft, setEditDraft] = useState('');
  const [pendingDelete, setPendingDelete] = useState<Section | null>(null);
  const listRef = useRef<HTMLDivElement>(null);
  useFlip(listRef, sections.map(s => s.id).join(','), useRevealKey());

  const unfiledCount = notes.filter(n => !n.sectionId).length;

  async function handleCreate(e: FormEvent) {
    e.preventDefault();
    const trimmed = newName.trim();
    if (!trimmed) return;
    setNewName('');
    await createSection(trimmed);
  }

  function commitRename(id: string) {
    renameSection(id, editDraft);
    setEditingId(null);
  }

  return (
    <div className="space-y-4">
      <form onSubmit={e => void handleCreate(e)} className="flex gap-2">
        <input
          type="text"
          value={newName}
          onChange={e => setNewName(e.target.value)}
          placeholder="New folder name…"
          className="nf-input h-10 flex-1 px-3.5 text-sm"
        />
        <button type="submit" disabled={!newName.trim()} className="nf-btn nf-btn-primary h-10 px-4 text-sm">
          <FolderPlus className="h-4 w-4" />
          Add
        </button>
      </form>

      <div ref={listRef} className="space-y-2">
        <Reveal itemKey="folder:__all" order={0}>
          <button type="button" onClick={() => onOpenFolder(null)} className="nf-card nf-card-interactive flex w-full items-center justify-between p-3 text-left">
            <div className="flex items-center gap-3">
              <span className="nf-tile h-10 w-10">
                <Inbox className="h-5 w-5" />
              </span>
              <div>
                <p className="text-[15px] font-semibold text-ink">All notes</p>
                <p className="text-xs text-muted">
                  {unfiledCount} unfiled · {notes.length} total
                </p>
              </div>
            </div>
            <ChevronRight className="h-4 w-4 text-muted" />
          </button>
        </Reveal>

        {sections.map((sec, i) => {
          const count = notes.filter(n => n.sectionId === sec.id).length;
          const isEditing = editingId === sec.id;
          return (
            <Reveal
              key={sec.id}
              itemKey={`folder:${sec.id}`}
              order={i + 1}
              exitKey={`folder:${sec.id}`}
              flipKey={`folder:${sec.id}`}
              className="nf-card flex items-center justify-between gap-2 p-3"
            >
              {isEditing ? (
                <div className="flex flex-1 items-center gap-2">
                  <input
                    type="text"
                    value={editDraft}
                    autoFocus
                    onChange={e => setEditDraft(e.target.value)}
                    onKeyDown={e => {
                      if (e.key === 'Enter') commitRename(sec.id);
                      else if (e.key === 'Escape') setEditingId(null);
                    }}
                    className="nf-input h-9 flex-1 px-3 text-sm"
                  />
                  <button type="button" onClick={() => commitRename(sec.id)} className="nf-btn nf-btn-primary h-9 w-9" aria-label="Save name">
                    <Check className="h-4 w-4" />
                  </button>
                  <button type="button" onClick={() => setEditingId(null)} className="nf-btn nf-btn-secondary h-9 w-9" aria-label="Cancel">
                    <X className="h-4 w-4" />
                  </button>
                </div>
              ) : (
                <>
                  <button type="button" onClick={() => onOpenFolder(sec.id)} className="flex min-w-0 flex-1 items-center gap-3 text-left">
                    <span className="nf-tile h-10 w-10 shrink-0">
                      <Folder className="h-5 w-5" />
                    </span>
                    <div className="min-w-0">
                      <p className="truncate text-[15px] font-semibold text-ink">{sec.name}</p>
                      <p className="text-xs text-muted">
                        {count} {count === 1 ? 'note' : 'notes'}
                      </p>
                    </div>
                  </button>
                  <div className="flex items-center gap-0.5">
                    <button
                      type="button"
                      onClick={() => {
                        setEditingId(sec.id);
                        setEditDraft(sec.name);
                      }}
                      title="Rename folder"
                      className="nf-icon-btn"
                    >
                      <Pencil className="h-3.5 w-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => setPendingDelete(sec)}
                      title="Delete folder"
                      aria-label={`Delete folder ${sec.name}`}
                      className="nf-icon-btn hover:!text-[color:var(--danger)]"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                </>
              )}
            </Reveal>
          );
        })}

        {sections.length === 0 && (
          <div className="nf-card nf-float-in p-6 text-center text-sm text-muted">No folders yet. Create one above to organize notes.</div>
        )}
      </div>

      {pendingDelete && (
        <ConfirmDialog
          title="Delete folder?"
          message={`Delete "${pendingDelete.name}"? Notes inside will stay in Unfiled.`}
          confirmLabel="Delete"
          onConfirm={() => {
            const id = pendingDelete.id;
            setPendingDelete(null);
            void animateExit([`folder:${id}`]).then(() => deleteSection(id));
          }}
          onCancel={() => setPendingDelete(null)}
        />
      )}
    </div>
  );
}
