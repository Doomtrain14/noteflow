import { useState, type FormEvent } from 'react';
import { Folder, FolderPlus, Inbox, Pencil, Trash2, Check, X } from 'lucide-react';
import { useNotes } from '../context/NotesContext';

interface FoldersViewProps {
  onOpenFolder: (sectionId: string | null) => void;
}

export function FoldersView({ onOpenFolder }: FoldersViewProps) {
  const { sections, notes, createSection, renameSection, deleteSection } = useNotes();
  const [newName, setNewName] = useState('');
  const [editingId, setEditingId] = useState<string | null>(null);
  const [editDraft, setEditDraft] = useState('');

  const unfiledCount = notes.filter(n => !n.sectionId).length;

  async function handleCreate(e: FormEvent) {
    e.preventDefault();
    const trimmed = newName.trim();
    if (!trimmed) return;
    setNewName('');
    await createSection(trimmed);
  }

  return (
    <div className="space-y-4">
      <form onSubmit={e => void handleCreate(e)} className="flex gap-2">
        <input
          type="text"
          value={newName}
          onChange={e => setNewName(e.target.value)}
          placeholder="New folder name…"
          className="nf-input h-11 flex-1 px-3.5 text-sm"
        />
        <button
          type="submit"
          disabled={!newName.trim()}
          className="nf-btn-primary inline-flex h-11 items-center gap-1.5 rounded-[12px] px-4 text-sm font-semibold disabled:opacity-50"
        >
          <FolderPlus className="h-4 w-4" />
          <span>Add</span>
        </button>
      </form>

      <div className="space-y-2">
        <button
          type="button"
          onClick={() => onOpenFolder(null)}
          className="nf-card flex w-full items-center justify-between p-3.5 text-left"
        >
          <div className="flex items-center gap-3">
            <span
              className="flex h-10 w-10 items-center justify-center rounded-[12px]"
              style={{ backgroundColor: 'var(--accent-soft)', color: 'var(--accent)' }}
            >
              <Inbox className="h-5 w-5" />
            </span>
            <div>
              <p className="text-[15px] font-semibold text-ink">All Notes</p>
              <p className="text-xs text-muted">{unfiledCount} unfiled · {notes.length} total</p>
            </div>
          </div>
          <span className="rounded-full bg-elevated px-2.5 py-1 text-xs font-semibold text-muted">{notes.length}</span>
        </button>

        {sections.map(sec => {
          const count = notes.filter(n => n.sectionId === sec.id).length;
          const isEditing = editingId === sec.id;
          return (
            <div key={sec.id} className="nf-card flex items-center justify-between gap-2 p-3.5">
              {isEditing ? (
                <div className="flex flex-1 items-center gap-2">
                  <input
                    type="text"
                    value={editDraft}
                    autoFocus
                    onChange={e => setEditDraft(e.target.value)}
                    onKeyDown={e => {
                      if (e.key === 'Enter') {
                        renameSection(sec.id, editDraft);
                        setEditingId(null);
                      } else if (e.key === 'Escape') {
                        setEditingId(null);
                      }
                    }}
                    className="nf-input h-9 flex-1 px-3 text-sm"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      renameSection(sec.id, editDraft);
                      setEditingId(null);
                    }}
                    className="flex h-9 w-9 items-center justify-center rounded-[10px] bg-accent text-white"
                  >
                    <Check className="h-4 w-4" />
                  </button>
                  <button
                    type="button"
                    onClick={() => setEditingId(null)}
                    className="flex h-9 w-9 items-center justify-center rounded-[10px] bg-elevated text-muted"
                  >
                    <X className="h-4 w-4" />
                  </button>
                </div>
              ) : (
                <>
                  <button
                    type="button"
                    onClick={() => onOpenFolder(sec.id)}
                    className="flex flex-1 items-center gap-3 text-left min-w-0"
                  >
                    <span
                      className="flex h-10 w-10 shrink-0 items-center justify-center rounded-[12px]"
                      style={{ backgroundColor: 'var(--accent-soft)', color: 'var(--accent)' }}
                    >
                      <Folder className="h-5 w-5" />
                    </span>
                    <div className="min-w-0">
                      <p className="truncate text-[15px] font-semibold text-ink">{sec.name}</p>
                      <p className="text-xs text-muted">
                        {count} {count === 1 ? 'note' : 'notes'}
                      </p>
                    </div>
                  </button>
                  <div className="flex items-center gap-1">
                    <button
                      type="button"
                      onClick={() => {
                        setEditingId(sec.id);
                        setEditDraft(sec.name);
                      }}
                      title="Rename folder"
                      className="flex h-8 w-8 items-center justify-center rounded-[10px] text-muted hover:bg-elevated hover:text-ink"
                    >
                      <Pencil className="h-3.5 w-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => void deleteSection(sec.id)}
                      title="Delete folder"
                      className="flex h-8 w-8 items-center justify-center rounded-[10px] text-muted hover:bg-[#EA4335]/10 hover:text-[#EA4335]"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                </>
              )}
            </div>
          );
        })}

        {sections.length === 0 && (
          <div className="nf-card p-6 text-center text-sm text-muted">
            No folders yet. Create your first folder above to organize notes effortlessly.
          </div>
        )}
      </div>
    </div>
  );
}
