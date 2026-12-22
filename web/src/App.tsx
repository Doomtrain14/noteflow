import { useEffect, useRef, useState } from 'react';
import {
  ArrowDownUp,
  CheckSquare,
  CloudOff,
  FilePlus2,
  Paperclip,
  Pin,
  Plus,
  Search,
  StickyNote,
  Trash2,
  X,
} from 'lucide-react';
import { DesktopNavRail, FloatingNavBar } from './components/FloatingNavBar';
import { NoteCard } from './components/NoteCard';
import { NoteEditor } from './components/NoteEditor';
import { PinModal } from './components/PinModal';
import { AuthProvider, useAuth } from './context/AuthContext';
import { NotesProvider, useNotes } from './context/NotesContext';
import { ThemeProvider, useTheme } from './context/ThemeContext';
import type { NoteFlowTab, QuickFilter } from './types';
import { AuthScreen } from './views/AuthScreen';
import { FoldersView } from './views/FoldersView';
import { LockedView } from './views/LockedView';
import { SettingsView } from './views/SettingsView';
import { ShareView } from './views/ShareView';
import { TagsView } from './views/TagsView';

function NoteFlowShell() {
  const { user, pinCodeLength, pinUnlocked, unlockWithPin, setPinCode } = useAuth();
  const {
    filteredNotes,
    sections,
    trashedNotes,
    lockedNotes,
    activeNote,
    activeNoteId,
    isLoading,
    isOffline,
    pendingOpsCount,
    searchQuery,
    quickFilter,
    sortOrder,
    activeSectionId,
    activeTag,
    setActiveNoteId,
    setSearchQuery,
    setQuickFilter,
    setSortOrder,
    setActiveSectionId,
    setActiveTag,
    createNote,
    restoreNote,
    permanentlyDeleteNote,
    emptyTrash,
  } = useNotes();
  const { resolvedDark } = useTheme();

  const [activeTab, setActiveTab] = useState<NoteFlowTab>('notes');
  const [navMinimized, setNavMinimized] = useState(false);
  const [mobileEditing, setMobileEditing] = useState(false);
  const [pinModal, setPinModal] = useState<{ mode: 'unlock' | 'setup'; afterSuccess?: () => void } | null>(null);
  const lastScrollTop = useRef(0);

  // Global Ctrl/Cmd+N shortcut for instant note creation
  useEffect(() => {
    if (!user) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'n') {
        e.preventDefault();
        void handleQuickCreate();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  });

  if (!user) {
    return <AuthScreen />;
  }

  async function handleQuickCreate(opts?: { locked?: boolean }) {
    setActiveTab('notes');
    if (quickFilter === 'trash') setQuickFilter('all');
    await createNote(opts);
    setMobileEditing(true);
  }

  function handleSelectNote(id: string) {
    setActiveNoteId(id);
    setMobileEditing(true);
  }

  function handleListScroll(e: React.UIEvent<HTMLDivElement>) {
    const top = e.currentTarget.scrollTop;
    const delta = top - lastScrollTop.current;
    if (delta > 32 && top > 48) {
      setNavMinimized(true);
    } else if (delta < -24 || top < 24) {
      setNavMinimized(false);
    }
    lastScrollTop.current = top;
  }

  const activeSection = sections.find(s => s.id === activeSectionId);

  const filterChips: { id: QuickFilter; label: string; Icon?: typeof Pin }[] = [
    { id: 'all', label: 'All' },
    { id: 'pinned', label: 'Pinned', Icon: Pin },
    { id: 'checklists', label: 'Checklists', Icon: CheckSquare },
    { id: 'attachments', label: 'Files', Icon: Paperclip },
    { id: 'trash', label: `Trash${trashedNotes.length ? ` (${trashedNotes.length})` : ''}`, Icon: Trash2 },
  ];

  const tabTitle: Record<NoteFlowTab, string> = {
    notes: activeSection ? activeSection.name : activeTag ? `#${activeTag}` : 'Notes',
    folders: 'Folders',
    tags: 'Tags',
    locked: 'Locked Vault',
    settings: 'Settings',
  };

  return (
    <div className="flex h-screen w-screen overflow-hidden bg-canvas text-ink">
      {/* Tablet & Desktop Left Navigation Rail (Sanka Parity) */}
      <DesktopNavRail
        activeTab={activeTab}
        badges={{ locked: lockedNotes.length > 0 && !pinUnlocked ? lockedNotes.length : 0 }}
        onSelect={tab => {
          setActiveTab(tab);
          setMobileEditing(false);
        }}
        onQuickCreate={() => void handleQuickCreate()}
      />

      {/* Primary Column (Notes List / Folders / Tags / Locked / Settings) */}
      <main
        className={`relative flex h-full flex-col bg-canvas ${
          activeTab === 'settings'
            ? 'flex-1'
            : mobileEditing
            ? 'hidden md:flex md:w-[360px] lg:w-[390px] md:shrink-0 md:border-r'
            : 'flex-1 md:w-[360px] lg:w-[390px] md:flex-none md:shrink-0 md:border-r'
        }`}
        style={{ borderColor: 'var(--border-subtle)' }}
      >
        {/* Screen Header */}
        <header className="shrink-0 px-4 pb-3 pt-[max(16px,env(safe-area-inset-top))]">
          <div className="flex items-center justify-between gap-2">
            <div className="min-w-0">
              <h1 className="truncate text-[26px] font-bold tracking-[-0.03em] text-ink">{tabTitle[activeTab]}</h1>
              {(activeSection || activeTag) && activeTab === 'notes' && (
                <button
                  type="button"
                  onClick={() => {
                    setActiveSectionId(null);
                    setActiveTag(null);
                  }}
                  className="mt-0.5 inline-flex items-center gap-1 text-xs font-semibold text-accent hover:underline"
                >
                  Clear filter <X className="h-3 w-3" />
                </button>
              )}
            </div>

            <div className="flex items-center gap-2">
              {(isOffline || pendingOpsCount > 0) && (
                <span className="inline-flex items-center gap-1 rounded-full bg-[#F59E0B]/15 px-2.5 py-1 text-[11px] font-semibold text-[#F59E0B]">
                  <CloudOff className="h-3 w-3" />
                  {pendingOpsCount > 0 ? pendingOpsCount : 'Offline'}
                </span>
              )}
              {activeTab === 'notes' && (
                <button
                  type="button"
                  onClick={() =>
                    setSortOrder(
                      sortOrder === 'updatedAt' ? 'createdAt' : sortOrder === 'createdAt' ? 'title' : 'updatedAt'
                    )
                  }
                  title={`Sort: ${sortOrder}`}
                  className="flex h-9 w-9 items-center justify-center rounded-full bg-elevated text-muted hover:text-ink"
                >
                  <ArrowDownUp className="h-4 w-4" />
                </button>
              )}
            </div>
          </div>

          {activeTab === 'notes' && (
            <div className="mt-3 space-y-2.5">
              <div className="relative">
                <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
                <input
                  type="search"
                  value={searchQuery}
                  onChange={e => setSearchQuery(e.target.value)}
                  placeholder="Search notes, checklists, tags…"
                  className="nf-input h-10 w-full pl-10 pr-8 text-sm"
                />
                {searchQuery && (
                  <button
                    type="button"
                    onClick={() => setSearchQuery('')}
                    aria-label="Clear search"
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 text-muted hover:text-ink"
                  >
                    <X className="h-4 w-4" />
                  </button>
                )}
              </div>

              <div className="flex items-center gap-1.5 overflow-x-auto pb-0.5">
                {filterChips.map(({ id, label, Icon }) => {
                  const active = quickFilter === id;
                  return (
                    <button
                      key={id}
                      type="button"
                      onClick={() => setQuickFilter(id)}
                      className="inline-flex shrink-0 items-center gap-1 rounded-full px-3 py-1.5 text-xs font-semibold transition-colors"
                      style={{
                        backgroundColor: active ? 'var(--accent)' : 'var(--bg-elevated)',
                        color: active ? '#FFFFFF' : 'var(--muted)',
                      }}
                    >
                      {Icon && <Icon className="h-3.5 w-3.5" />}
                      {label}
                    </button>
                  );
                })}
              </div>
            </div>
          )}
        </header>

        {/* Scrollable Content */}
        <div
          onScroll={handleListScroll}
          className="flex-1 overflow-y-auto px-4 pb-28 md:pb-6"
        >
          {activeTab === 'notes' && (
            <div className="space-y-2.5">
              {quickFilter === 'trash' && trashedNotes.length > 0 && (
                <div className="nf-card flex items-center justify-between p-3 text-xs">
                  <span className="text-muted">Items in Trash auto-purge after 30 days.</span>
                  <button
                    type="button"
                    onClick={() => void emptyTrash()}
                    className="font-semibold text-[#EA4335] hover:underline"
                  >
                    Empty Trash
                  </button>
                </div>
              )}

              {isLoading && filteredNotes.length === 0 ? (
                <div className="space-y-2.5">
                  {[1, 2, 3].map(n => (
                    <div key={n} className="h-24 animate-pulse rounded-[14px] bg-elevated" />
                  ))}
                </div>
              ) : filteredNotes.length === 0 ? (
                <div className="nf-card flex flex-col items-center gap-2.5 p-8 text-center">
                  <span
                    className="flex h-12 w-12 items-center justify-center rounded-[16px]"
                    style={{ backgroundColor: 'var(--accent-soft)', color: 'var(--accent)' }}
                  >
                    <StickyNote className="h-6 w-6" />
                  </span>
                  <h3 className="text-base font-semibold text-ink">
                    {quickFilter === 'trash' ? 'Trash is empty' : 'No notes here yet'}
                  </h3>
                  <p className="max-w-[240px] text-xs text-muted">
                    {quickFilter === 'trash'
                      ? 'Deleted notes will appear here for 30 days.'
                      : 'Tap + to capture a quick thought, checklist, or markdown note.'}
                  </p>
                  {quickFilter !== 'trash' && (
                    <button
                      type="button"
                      onClick={() => void handleQuickCreate()}
                      className="nf-btn-primary mt-1 inline-flex items-center gap-1.5 rounded-[12px] px-4 py-2 text-xs font-semibold"
                    >
                      <Plus className="h-4 w-4" /> New Note
                    </button>
                  )}
                </div>
              ) : (
                filteredNotes.map(note => (
                  <NoteCard
                    key={note.id}
                    note={note}
                    section={sections.find(s => s.id === note.sectionId)}
                    selected={note.id === activeNoteId}
                    dark={resolvedDark}
                    vaultUnlocked={pinUnlocked}
                    isTrash={quickFilter === 'trash'}
                    onSelect={() => {
                      if (quickFilter !== 'trash') handleSelectNote(note.id);
                    }}
                    onRestore={() => restoreNote(note.id)}
                    onPermanentDelete={() => void permanentlyDeleteNote(note.id)}
                  />
                ))
              )}
            </div>
          )}

          {activeTab === 'folders' && (
            <FoldersView
              onOpenFolder={sectionId => {
                setActiveSectionId(sectionId);
                setActiveTag(null);
                setQuickFilter('all');
                setActiveTab('notes');
              }}
            />
          )}

          {activeTab === 'tags' && (
            <TagsView
              onOpenTag={tag => {
                setActiveTag(tag);
                setActiveSectionId(null);
                setQuickFilter('all');
                setActiveTab('notes');
              }}
            />
          )}

          {activeTab === 'locked' && (
            <LockedView
              onSelectNote={handleSelectNote}
              onRequestUnlock={() => setPinModal({ mode: 'unlock' })}
              onRequestPinSetup={() => setPinModal({ mode: 'setup' })}
              onCreateLockedNote={() => void handleQuickCreate({ locked: true })}
            />
          )}

          {activeTab === 'settings' && (
            <SettingsView onRequestPinSetup={() => setPinModal({ mode: 'setup' })} />
          )}
        </div>

        {/* Floating Quick-Add Glass Button (Phones, always within thumb reach above glass tab bar) */}
        {!mobileEditing && activeTab !== 'settings' && (
          <button
            type="button"
            onClick={() => void handleQuickCreate()}
            aria-label="New note"
            className="nf-btn-primary fixed bottom-[88px] right-5 z-30 flex h-14 w-14 items-center justify-center rounded-full shadow-lg md:hidden"
          >
            <Plus className="h-6 w-6" strokeWidth={2.5} />
          </button>
        )}
      </main>

      {/* Right Detail Pane: Live Note Editor (Desktop/Tablet split or Mobile full-screen) */}
      {activeTab !== 'settings' && (
        <section className={`flex-1 h-full overflow-hidden ${mobileEditing ? 'flex flex-col' : 'hidden md:flex md:flex-col'}`}>
          {activeNote && !activeNote.deletedAt ? (
            <NoteEditor
              note={activeNote}
              onBack={() => setMobileEditing(false)}
              onRequestUnlock={() => setPinModal({ mode: 'unlock' })}
              onRequestPinSetup={afterSetup => setPinModal({ mode: 'setup', afterSuccess: afterSetup })}
            />
          ) : (
            <div className="flex h-full flex-col items-center justify-center gap-3 p-8 text-center">
              <div
                className="flex h-16 w-16 items-center justify-center rounded-[20px]"
                style={{ backgroundColor: 'var(--accent-soft)', color: 'var(--accent)' }}
              >
                <FilePlus2 className="h-8 w-8" />
              </div>
              <h2 className="text-xl font-bold tracking-[-0.02em] text-ink">Capture anything instantly</h2>
              <p className="max-w-[320px] text-sm text-muted">
                Select a note on the left or start a fresh markdown note, checklist, or photo collection.
              </p>
              <button
                type="button"
                onClick={() => void handleQuickCreate()}
                className="nf-btn-primary mt-1 inline-flex items-center gap-2 rounded-[12px] px-5 py-2.5 text-sm font-semibold"
              >
                <Plus className="h-4 w-4" /> New Note
              </button>
            </div>
          )}
        </section>
      )}

      {/* Mobile Frosted Glass-Blur Floating Tab Bar (Sanka Signature Chrome) */}
      {!mobileEditing && (
        <FloatingNavBar
          activeTab={activeTab}
          badges={{ locked: lockedNotes.length > 0 && !pinUnlocked ? lockedNotes.length : 0 }}
          minimized={navMinimized}
          onSelect={tab => {
            if (tab === activeTab) {
              setNavMinimized(false);
            } else {
              setActiveTab(tab);
              setNavMinimized(false);
            }
          }}
          onExpand={() => setNavMinimized(false)}
        />
      )}

      {/* PIN Unlock / Setup Modal */}
      {pinModal && (
        <PinModal
          mode={pinModal.mode}
          expectedLength={pinCodeLength}
          onSubmit={async pin => {
            if (pinModal.mode === 'setup') {
              await setPinCode(pin);
              pinModal.afterSuccess?.();
              return true;
            }
            return unlockWithPin(pin);
          }}
          onClose={() => setPinModal(null)}
        />
      )}
    </div>
  );
}

export function App() {
  const shareMatch =
    typeof window !== 'undefined' ? window.location.pathname.match(/^\/share\/([^/]+)\/?$/) : null;

  return (
    <ThemeProvider>
      {shareMatch ? (
        <ShareView token={decodeURIComponent(shareMatch[1])} />
      ) : (
        <AuthProvider>
          <NotesProvider>
            <NoteFlowShell />
          </NotesProvider>
        </AuthProvider>
      )}
    </ThemeProvider>
  );
}

export default App;
