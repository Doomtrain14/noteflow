import { Lock, LockOpen, Plus, ShieldCheck } from 'lucide-react';
import { NoteCard } from '../components/NoteCard';
import { useAuth } from '../context/AuthContext';
import { useNotes } from '../context/NotesContext';
import { useTheme } from '../context/ThemeContext';

interface LockedViewProps {
  onSelectNote: (id: string) => void;
  onRequestUnlock: () => void;
  onRequestPinSetup: () => void;
  onCreateLockedNote: () => void;
}

export function LockedView({
  onSelectNote,
  onRequestUnlock,
  onRequestPinSetup,
  onCreateLockedNote,
}: LockedViewProps) {
  const { hasPinCode, pinUnlocked, lockNotes } = useAuth();
  const { lockedNotes, sections, activeNoteId } = useNotes();
  const { resolvedDark } = useTheme();

  if (!hasPinCode) {
    return (
      <div className="nf-card flex flex-col items-center gap-3 p-8 text-center">
        <div className="flex h-14 w-14 items-center justify-center rounded-[18px] bg-[#7C3AED]/15 text-[#7C3AED]">
          <ShieldCheck className="h-7 w-7" />
        </div>
        <h3 className="text-lg font-bold text-ink">Set up your Vault PIN</h3>
        <p className="max-w-[300px] text-xs leading-relaxed text-muted">
          Lock sensitive notes behind a 4 or 6-digit PIN synced with your PocketBase account across iOS, Android, and Web.
        </p>
        <button
          type="button"
          onClick={onRequestPinSetup}
          className="nf-btn-primary mt-1 rounded-[12px] px-5 py-2.5 text-sm font-semibold"
        >
          Create Vault PIN
        </button>
      </div>
    );
  }

  if (!pinUnlocked) {
    return (
      <div className="nf-card flex flex-col items-center gap-3 p-8 text-center">
        <div className="flex h-14 w-14 items-center justify-center rounded-[18px] bg-[#7C3AED]/15 text-[#7C3AED]">
          <Lock className="h-7 w-7" />
        </div>
        <h3 className="text-lg font-bold text-ink">Vault is Locked</h3>
        <p className="max-w-[280px] text-xs leading-relaxed text-muted">
          {lockedNotes.length} protected {lockedNotes.length === 1 ? 'note' : 'notes'} hidden until unlocked.
        </p>
        <button
          type="button"
          onClick={onRequestUnlock}
          className="nf-btn-primary mt-1 rounded-[12px] px-6 py-2.5 text-sm font-semibold"
        >
          Unlock Vault
        </button>
      </div>
    );
  }

  return (
    <div className="space-y-3">
      <div className="nf-card flex items-center justify-between gap-2 p-3">
        <div className="flex items-center gap-2 text-xs font-semibold text-[#10B981]">
          <LockOpen className="h-4 w-4" />
          <span>Vault unlocked · {lockedNotes.length} notes</span>
        </div>
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={onCreateLockedNote}
            className="nf-btn-primary inline-flex items-center gap-1 rounded-[10px] px-3 py-1.5 text-xs font-semibold"
          >
            <Plus className="h-3.5 w-3.5" /> New
          </button>
          <button
            type="button"
            onClick={lockNotes}
            className="nf-btn-secondary inline-flex items-center gap-1 rounded-[10px] px-3 py-1.5 text-xs font-semibold"
          >
            <Lock className="h-3.5 w-3.5" /> Lock
          </button>
        </div>
      </div>

      {lockedNotes.length === 0 ? (
        <div className="nf-card p-6 text-center text-sm text-muted">
          No locked notes yet. Tap the lock icon on any note or press New above.
        </div>
      ) : (
        <div className="space-y-2.5">
          {lockedNotes.map(note => (
            <NoteCard
              key={note.id}
              note={note}
              section={sections.find(s => s.id === note.sectionId)}
              selected={note.id === activeNoteId}
              dark={resolvedDark}
              vaultUnlocked={true}
              onSelect={() => onSelectNote(note.id)}
            />
          ))}
        </div>
      )}
    </div>
  );
}
