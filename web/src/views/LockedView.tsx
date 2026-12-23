import { Lock, LockOpen, Plus, ShieldCheck } from 'lucide-react';
import { Reveal } from '../components/BubbleReveal';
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

function VaultHero({
  icon,
  title,
  body,
  action,
  onAction,
}: {
  icon: React.ReactNode;
  title: string;
  body: string;
  action: string;
  onAction: () => void;
}) {
  return (
    <div className="nf-card nf-float-in flex flex-col items-center gap-3 p-8 text-center">
      <div className="nf-tile h-14 w-14 rounded-lg" style={{ background: 'color-mix(in srgb, var(--vault) 15%, transparent)', color: 'var(--vault)' }}>
        {icon}
      </div>
      <h3 className="text-lg font-bold text-ink">{title}</h3>
      <p className="max-w-[300px] text-xs leading-relaxed text-muted">{body}</p>
      <button type="button" onClick={onAction} className="nf-btn nf-btn-primary mt-1 h-10 px-5 text-sm">
        {action}
      </button>
    </div>
  );
}

export function LockedView({ onSelectNote, onRequestUnlock, onRequestPinSetup, onCreateLockedNote }: LockedViewProps) {
  const { hasPinCode, pinUnlocked, lockNotes } = useAuth();
  const { lockedNotes, sections, activeNoteId } = useNotes();
  const { resolvedDark } = useTheme();

  if (!hasPinCode) {
    return (
      <VaultHero
        icon={<ShieldCheck className="h-7 w-7" />}
        title="Set up your Vault PIN"
        body="Lock sensitive notes behind a 4 or 6-digit PIN synced with your account across iOS, Android, and Web."
        action="Create Vault PIN"
        onAction={onRequestPinSetup}
      />
    );
  }

  if (!pinUnlocked) {
    return (
      <VaultHero
        icon={<Lock className="h-7 w-7" />}
        title="Vault is locked"
        body={`${lockedNotes.length} protected ${lockedNotes.length === 1 ? 'note' : 'notes'} hidden until unlocked.`}
        action="Unlock vault"
        onAction={onRequestUnlock}
      />
    );
  }

  return (
    <div className="space-y-3">
      <div className="nf-card flex items-center justify-between gap-2 p-2.5 pl-3.5">
        <div className="flex items-center gap-2 text-xs font-semibold" style={{ color: 'var(--success)' }}>
          <LockOpen className="h-4 w-4" />
          <span>Vault unlocked · {lockedNotes.length} notes</span>
        </div>
        <div className="flex items-center gap-1.5">
          <button type="button" onClick={onCreateLockedNote} className="nf-btn nf-btn-primary h-8 px-3 text-xs">
            <Plus className="h-3.5 w-3.5" /> New
          </button>
          <button type="button" onClick={lockNotes} className="nf-btn nf-btn-secondary h-8 px-3 text-xs">
            <Lock className="h-3.5 w-3.5" /> Lock
          </button>
        </div>
      </div>

      {lockedNotes.length === 0 ? (
        <div className="nf-card nf-float-in p-6 text-center text-sm text-muted">No locked notes yet. Tap the lock icon on any note or press New.</div>
      ) : (
        <div className="space-y-2.5">
          {lockedNotes.map((note, i) => (
            <Reveal key={note.id} itemKey={note.id} order={i} exitKey={`note:${note.id}`}>
              <NoteCard
                note={note}
                section={sections.find(s => s.id === note.sectionId)}
                selected={note.id === activeNoteId}
                dark={resolvedDark}
                vaultUnlocked
                onSelect={() => onSelectNote(note.id)}
              />
            </Reveal>
          ))}
        </div>
      )}
    </div>
  );
}
