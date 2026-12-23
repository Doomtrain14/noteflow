import { useEffect, useRef, useState } from 'react';
import { ArrowDownUp, CheckSquare, CloudOff, FilePlus2, Paperclip, Pin, Plus, Search, StickyNote, Trash2, X } from 'lucide-react';
import { DesktopNavRail, FloatingNavBar } from './components/FloatingNavBar';
import { NoteCard } from './components/NoteCard';
import { NoteEditor } from './components/NoteEditor';
import { PinModal } from './components/PinModal';
import { AuthProvider, useAuth } from './context/AuthContext';
import { NotesProvider, useNotes } from './context/NotesContext';
import { ThemeProvider, useTheme } from './context/ThemeContext';
import type { NoteFlowTab, QuickFilter, SortOrder } from './types';
import { AuthScreen } from './views/AuthScreen';
import { FoldersView } from './views/FoldersView';
import { LockedView } from './views/LockedView';
import { SettingsView } from './views/SettingsView';
import { ShareView } from './views/ShareView';
import { TagsView } from './views/TagsView';

const SORT_LABELS: Record<SortOrder, string> = { updatedAt: 'Updated', createdAt: 'Created', title: 'Title' };
const NEXT_SORT: Record<SortOrder, SortOrder> = { updatedAt: 'createdAt', createdAt: 'title', title: 'updatedAt' };

function NoteFlowShell() {
  const { user, pinCodeLength, pinUnlocked, unlockWithPin, setPinCode } = useAuth();
  const {
    filteredNotes,
    sections,
    notes,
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
  const scrollAccum = useRef(0);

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

  useEffect(() => {
    setNavMinimized(false);
    scrollAccum.current = 0;
  }, [activeTab]);

  if (!user) return <AuthScreen />;

  async function handleQuickCreate(opts?: { locked?: boolean }) {
    if (!opts?.locked) setActiveTab('notes');
    if (quickFilter === 'trash') setQuickFilter('all');
    await createNote(opts);
    setMobileEditing(true);
  }

  function handleSelectNote(id: string) {
    setActiveNoteId(id);
    setMobileEditing(true);
  }

  function selectTab(tab: NoteFlowTab) {
    if (tab === activeTab) setNavMinimized(false);
    else setActiveTab(tab);
    setMobileEditing(false);
  }

  // Reddit-style: scrolling down collapses the glass bar, scrolling up restores it.
  function handleListScroll(e: React.UIEvent<HTMLDivElement>) {
    const top = e.currentTarget.scrollTop;
    const delta = top - lastScrollTop.current;
    lastScrollTop.current = top;
    if (top < 24) {
      scrollAccum.current = 0;
      setNavMinimized(false);
      return;
    }
    if (delta > 0 !== scrollAccum.current > 0) scrollAccum.current = 0;
    scrollAccum.current += delta;
    if (scrollAccum.current > 42) {
      setNavMinimized(true);
      scrollAccum.current = 0;
    } else if (scrollAccum.current < -42) {
      setNavMinimized(false);
      scrollAccum.current = 0;
    }
  }

  const activeSection = sections.find(s => s.id === activeSectionId);
  const lockedBadge = lockedNotes.length > 0 && !pinUnlocked ? lockedNotes.length : 0;

  const filterChips: { id: QuickFilter; label: string; Icon?: typeof Pin }[] = [
    { id: 'all', label: 'All' },
    { id: 'pinned', label: 'Pinned', Icon: Pin },
    { id: 'checklists', label: 'Checklists', Icon: CheckSquare },
    { id: 'attachments', label: 'Files', Icon: Paperclip },
    { id: 'trash', label: trashedNotes.length ? `Trash ${trashedNotes.length}` : 'Trash', Icon: Trash2 },
  ];

  const tabTitle: Record<NoteFlowTab, string> = {
    notes: activeSection ? activeSection.name : activeTag ? `#${activeTag}` : 'Notes',
    folders: 'Folders',
    tags: 'Tags',
    locked: 'Locked Vault',
    settings: 'Settings',
  };

  const tabSubtitle: Partial<Record<NoteFlowTab, string>> = {
    notes: `${filteredNotes.length} of ${quickFilter === 'trash' ? trashedNotes.length : notes.length} notes`,
    folders: `${sections.length} folders`,
    locked: `${lockedNotes.length} protected`,
  };

  const showFab = !mobileEditing && activeTab !== 'settings';

  return (
    <div className="flex h-[100dvh] w-screen overflow-hidden bg-canvas text-ink">
      <DesktopNavRail activeTab={activeTab} badges={{ locked: lockedBadge }} onSelect={selectTab} onQuickCreate={() => void handleQuickCreate()} />

      <main
        className={`relative flex h-full min-w-0 flex-col bg-canvas ${
          activeTab === 'settings'
            ? 'flex-1'
            : mobileEditing
              ? 'hidden md:flex md:w-[360px] md:shrink-0 md:border-r lg:w-[390px]'
              : 'flex-1 md:w-[360px] md:flex-none md:shrink-0 md:border-r lg:w-[390px]'
        }`}
        style={{ borderColor: 'var(--border-subtle)' }}
      >
        <header className="shrink-0 px-4 pb-3 pt-[max(16px,env(safe-area-inset-top))]">
          <div className="flex items-end justify-between gap-2">
            <div key={tabTitle[activeTab]} className="nf-view-in min-w-0">
              <h1 className="truncate text-[26px] font-bold leading-tight tracking-[-0.03em] text-ink">{tabTitle[activeTab]}</h1>
              {(activeSection || activeTag) && activeTab === 'notes' ? (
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
              ) : (
                tabSubtitle[activeTab] && <p className="mt-0.5 text-xs font-medium text-muted">{tabSubtitle[activeTab]}</p>
              )}
            </div>

            <div className="flex items-center gap-1.5 pb-0.5">
              {(isOffline || pendingOpsCount > 0) && (
                <span className="nf-chip nf-rise-in h-7" style={{ background: 'color-mix(in srgb, var(--warning) 15%, transparent)', color: 'var(--warning)' }}>
                  <CloudOff className="h-3 w-3" />
                  {pendingOpsCount > 0 ? pendingOpsCount : 'Offline'}
                </span>
              )}
              {activeTab === 'notes' && (
                <button
                  type="button"
                  onClick={() => setSortOrder(NEXT_SORT[sortOrder])}
                  title="Change sort order"
                  className="nf-chip h-7 px-2.5 text-xs transition-colors hover:text-ink"
                  style={{ border: '1px solid var(--border-subtle)' }}
                >
                  <ArrowDownUp className="h-3.5 w-3.5" />
                  <span key={sortOrder} className="nf-view-in">
                    {SORT_LABELS[sortOrder]}
                  </span>
                </button>
              )}
            </div>
          </div>

          {activeTab === 'notes' && (
            <div className="mt-3 space-y-2.5">
              <div className="relative">
                <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
                <input
                  type="text"
                  inputMode="search"
                  value={searchQuery}
                  onChange={e => setSearchQuery(e.target.value)}
                  placeholder="Search notes, checklists, tags…"
                  className="nf-input h-10 w-full pl-9 pr-9 text-sm"
                />
                {searchQuery && (
                  <button
                    type="button"
                    onClick={() => setSearchQuery('')}
                    aria-label="Clear search"
                    className="nf-icon-btn absolute right-1 top-1/2 h-8 w-8 -translate-y-1/2"
                  >
                    <X className="h-4 w-4" />
                  </button>
                )}
              </div>

              <div className="nf-no-scrollbar -mx-4 flex items-center gap-1.5 overflow-x-auto px-4 pb-0.5">
                {filterChips.map(({ id, label, Icon }) => {
                  const active = quickFilter === id;
                  return (
                    <button
                      key={id}
                      type="button"
                      onClick={() => setQuickFilter(id)}
                      className="nf-btn h-8 shrink-0 rounded-sm px-3 text-xs"
                      style={{
                        backgroundColor: active ? 'var(--accent)' : 'var(--bg-elevated)',
                        color: active ? '#FFFFFF' : 'var(--muted)',
                        border: `1px solid ${active ? 'transparent' : 'var(--border-subtle)'}`,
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

        <div onScroll={handleListScroll} className="flex-1 overflow-y-auto px-4 pb-32 md:pb-6">
          <div key={activeTab} className="nf-view-in">
            {activeTab === 'notes' && (
              <div className="space-y-2.5">
                {quickFilter === 'trash' && trashedNotes.length > 0 && (
                  <div className="nf-card flex items-center justify-between p-3 text-xs">
                    <span className="text-muted">Trash empties automatically after 30 days.</span>
                    <button type="button" onClick={() => void emptyTrash()} className="font-semibold hover:underline" style={{ color: 'var(--danger)' }}>
                      Empty trash
                    </button>
                  </div>
                )}

                {isLoading && filteredNotes.length === 0 ? (
                  <div className="space-y-2.5">
                    {[1, 2, 3].map(n => (
                      <div key={n} className="h-24 animate-pulse rounded-lg bg-elevated" />
                    ))}
                  </div>
                ) : filteredNotes.length === 0 ? (
                  <div className="nf-card flex flex-col items-center gap-2.5 p-8 text-center">
                    <span className="nf-tile h-12 w-12 rounded-lg">
                      <StickyNote className="h-6 w-6" />
                    </span>
                    <h3 className="text-base font-semibold text-ink">{quickFilter === 'trash' ? 'Trash is empty' : 'No notes here yet'}</h3>
                    <p className="max-w-[240px] text-xs text-muted">
                      {quickFilter === 'trash'
                        ? 'Deleted notes stay here for 30 days.'
                        : 'Tap + to capture a quick thought, checklist, or markdown note.'}
                    </p>
                    {quickFilter !== 'trash' && (
                      <button type="button" onClick={() => void handleQuickCreate()} className="nf-btn nf-btn-primary mt-1 h-9 px-4 text-xs">
                        <Plus className="h-4 w-4" /> New note
                      </button>
                    )}
                  </div>
                ) : (
                  filteredNotes.map((note, i) => (
                    <div key={note.id} className="nf-view-in" style={{ animationDelay: `${Math.min(i, 8) * 28}ms` }}>
                      <NoteCard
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
                    </div>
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

            {activeTab === 'settings' && <SettingsView onRequestPinSetup={() => setPinModal({ mode: 'setup' })} />}
          </div>
        </div>
      </main>

      {activeTab !== 'settings' && (
        <section className={`h-full min-w-0 flex-1 overflow-hidden ${mobileEditing ? 'flex flex-col' : 'hidden md:flex md:flex-col'}`}>
          {activeNote && !activeNote.deletedAt ? (
            <div key={activeNote.id} className="nf-editor-in h-full">
              <NoteEditor
                note={activeNote}
                onBack={() => setMobileEditing(false)}
                onRequestUnlock={() => setPinModal({ mode: 'unlock' })}
                onRequestPinSetup={afterSetup => setPinModal({ mode: 'setup', afterSuccess: afterSetup })}
              />
            </div>
          ) : (
            <div className="nf-view-in flex h-full flex-col items-center justify-center gap-3 p-8 text-center">
              <div className="nf-tile h-16 w-16 rounded-xl">
                <FilePlus2 className="h-8 w-8" />
              </div>
              <h2 className="text-xl font-bold tracking-[-0.02em] text-ink">Capture anything instantly</h2>
              <p className="max-w-[320px] text-sm text-muted">Pick a note on the left or start a fresh markdown note, checklist, or photo collection.</p>
              <button type="button" onClick={() => void handleQuickCreate()} className="nf-btn nf-btn-primary mt-1 h-10 px-5 text-sm">
                <Plus className="h-4 w-4" /> New note
                <kbd className="ml-1 rounded-xs bg-white/20 px-1.5 py-0.5 text-[10px] font-semibold">Ctrl N</kbd>
              </button>
            </div>
          )}
        </section>
      )}

      <button
        type="button"
        onClick={() => void handleQuickCreate({ locked: activeTab === 'locked' && pinUnlocked })}
        aria-label="New note"
        data-hidden={!showFab}
        tabIndex={showFab ? 0 : -1}
        className="nf-fab nf-btn nf-btn-primary md:hidden"
        style={{ bottom: `calc(max(10px, env(safe-area-inset-bottom)) + ${navMinimized ? 62 : 76}px)` }}
      >
        <Plus className="h-6 w-6" strokeWidth={2.6} />
      </button>

      <FloatingNavBar
        activeTab={activeTab}
        badges={{ locked: lockedBadge }}
        minimized={navMinimized}
        hidden={mobileEditing}
        onSelect={selectTab}
        onExpand={() => setNavMinimized(false)}
      />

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
  const shareMatch = typeof window !== 'undefined' ? window.location.pathname.match(/^\/share\/([^/]+)\/?$/) : null;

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
