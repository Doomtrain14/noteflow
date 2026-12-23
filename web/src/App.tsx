import { useCallback, useEffect, useLayoutEffect, useRef, useState, type CSSProperties } from 'react';
import {
  ArrowDownAZ,
  ArrowUpDown,
  CalendarClock,
  CalendarDays,
  CheckSquare,
  Clock3,
  CloudOff,
  FilePlus2,
  Folder,
  GitCommitVertical,
  Grid3x3,
  Hash,
  LayoutGrid,
  ListX,
  Paperclip,
  Pin,
  Plus,
  Rows3,
  Search,
  StickyNote,
  Trash2,
  X,
} from 'lucide-react';
import { RevealScope, animateExit } from './components/BubbleReveal';
import { ConfirmDialog } from './components/ConfirmDialog';
import { DropdownMenu } from './components/Controls';
import { DesktopNavRail, FloatingNavBar, NAV_ITEMS } from './components/FloatingNavBar';
import { Collapsible } from './components/Collapsible';
import { NotesList } from './components/NotesList';
import { NoteEditor } from './components/NoteEditor';
import { PinModal } from './components/PinModal';
import { AuthProvider, useAuth } from './context/AuthContext';
import { NotesProvider, useNotes } from './context/NotesContext';
import { ThemeProvider, useTheme } from './context/ThemeContext';
import type { GroupBy, NoteFlowTab, NotesLayout, QuickFilter, SortOrder } from './types';
import { NF_SPRINGS, NfMotion, nextRevealKey, prefersReducedMotion, revealSignature, springEase, type RevealKeyState } from './utils/motion';
import { fadeOutSnapshot, isWideLayout } from './utils/motionDom';
import { AuthScreen } from './views/AuthScreen';
import { FoldersView } from './views/FoldersView';
import { LockedView } from './views/LockedView';
import { SettingsView } from './views/SettingsView';
import { ShareView } from './views/ShareView';
import { TagsView } from './views/TagsView';

const LAYOUT_OPTIONS: { value: NotesLayout; label: string; Icon: typeof Rows3 }[] = [
  { value: 'list', label: 'List', Icon: Rows3 },
  { value: 'grid2', label: 'Grid · 2 columns', Icon: LayoutGrid },
  { value: 'grid3', label: 'Grid · 3 columns', Icon: Grid3x3 },
  { value: 'timeline', label: 'Timeline', Icon: GitCommitVertical },
];

const GROUP_OPTIONS: { value: GroupBy; label: string; Icon: typeof Rows3 }[] = [
  { value: 'none', label: 'No grouping', Icon: ListX },
  { value: 'folder', label: 'Folder', Icon: Folder },
  { value: 'tag', label: 'Tag', Icon: Hash },
  { value: 'month', label: 'Month', Icon: CalendarDays },
];

const SORT_OPTIONS: { value: SortOrder; label: string; Icon: typeof Rows3 }[] = [
  { value: 'updatedAt', label: 'Last updated', Icon: Clock3 },
  { value: 'createdAt', label: 'Date created', Icon: CalendarClock },
  { value: 'title', label: 'Title', Icon: ArrowDownAZ },
];

// List pane width on tablet/desktop; the editor takes the rest.
const PANE_WIDTH: Record<NotesLayout, number> = { list: 360, timeline: 360, grid2: 480, grid3: 600 };

const SCROLL_INTENT_PX = 40;

function usePersistentChoice<T extends string>(key: string, allowed: readonly T[], fallback: T): [T, (v: T) => void] {
  const [value, setValue] = useState<T>(() => {
    try {
      const stored = localStorage.getItem(key) as T | null;
      if (stored && allowed.includes(stored)) return stored;
    } catch {
      // ignore storage errors
    }
    return fallback;
  });
  const update = useCallback(
    (next: T) => {
      setValue(next);
      try {
        localStorage.setItem(key, next);
      } catch {
        // ignore storage errors
      }
    },
    [key]
  );
  return [value, update];
}

function useDebouncedValue<T>(value: T, delayMs: number): T {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const t = window.setTimeout(() => setDebounced(value), delayMs);
    return () => window.clearTimeout(t);
  }, [value, delayMs]);
  return debounced;
}

function tabIndex(tab: NoteFlowTab): number {
  return NAV_ITEMS.findIndex(item => item.id === tab);
}

function isEditableElement(el: Element | null): el is HTMLElement {
  if (!(el instanceof HTMLElement)) return false;
  if (el.tagName === 'TEXTAREA') return true;
  if (el.tagName === 'INPUT') {
    const type = (el as HTMLInputElement).type.toLowerCase();
    return !['button', 'submit', 'reset', 'checkbox', 'radio', 'file', 'range', 'color'].includes(type);
  }
  return el.isContentEditable;
}

function useAutoHideKeyboard() {
  useEffect(() => {
    const onPointerDown = (e: PointerEvent) => {
      if (e.pointerType === 'mouse' && e.button !== 0) return;
      const active = document.activeElement;
      if (!isEditableElement(active)) return;
      const target = e.target instanceof Element ? e.target : null;
      if (!target) return;
      if (
        target.closest(
          'input, textarea, select, label, [contenteditable="true"], [contenteditable=""], [data-keep-keyboard="true"]'
        )
      ) {
        return;
      }
      active.blur();
    };
    document.addEventListener('pointerdown', onPointerDown, true);
    return () => document.removeEventListener('pointerdown', onPointerDown, true);
  }, []);
}

function NoteFlowShell({ enteringFromAuth }: { enteringFromAuth: boolean }) {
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
    syncStatus,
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
    syncNow,
  } = useNotes();
  const { resolvedDark } = useTheme();

  const [activeTab, setActiveTab] = useState<NoteFlowTab>('notes');
  const [layout, setLayout] = usePersistentChoice<NotesLayout>('nf_notes_layout', ['list', 'grid2', 'grid3', 'timeline'], 'list');
  const [groupBy, setGroupBy] = usePersistentChoice<GroupBy>('nf_notes_group', ['none', 'folder', 'tag', 'month'], 'none');
  const [collapsedGroups, setCollapsedGroups] = useState<Set<string>>(() => new Set());
  const [navMinimized, setNavMinimized] = useState(false);
  const [headerCollapsed, setHeaderCollapsed] = useState(false);
  const [mobileEditing, setMobileEditing] = useState(false);
  const [editorLeaving, setEditorLeaving] = useState(false);
  const [pinModal, setPinModal] = useState<{ mode: 'unlock' | 'setup'; afterSuccess?: () => void } | null>(null);
  const [pendingConfirm, setPendingConfirm] = useState<{
    title: string;
    message: string;
    confirmLabel: string;
    onConfirm: () => void;
  } | null>(null);
  const scrollRef = useRef<HTMLDivElement>(null);
  const searchInputRef = useRef<HTMLInputElement>(null);
  const mainRef = useRef<HTMLElement>(null);
  const editorPaneRef = useRef<HTMLElement>(null);
  const listWrapRef = useRef<HTMLDivElement>(null);
  const pendingTabDir = useRef<number | null>(null);
  const titleRef = useRef<HTMLDivElement>(null);
  const titleSeen = useRef<{ tab: NoteFlowTab; filter: string } | null>(null);
  const editorLeaveAnim = useRef<Animation | null>(null);
  const layoutShown = useRef(false);
  const revealState = useRef<RevealKeyState | null>(null);
  const lastScrollTop = useRef(0);
  const scrollAccum = useRef(0);
  const headerCollapsedRef = useRef(false);
  const settleUntil = useRef(0);
  const settleTimer = useRef(0);

  const setHeaderCollapsedSettled = useCallback((next: boolean) => {
    if (headerCollapsedRef.current === next) return;
    headerCollapsedRef.current = next;
    setHeaderCollapsed(next);
    scrollAccum.current = 0;
    // The list grows/shrinks while the header animates; ignore the scroll jitter that causes.
    settleUntil.current = performance.now() + 420;
    window.clearTimeout(settleTimer.current);
    settleTimer.current = window.setTimeout(() => {
      // Reaching the top during the settle window produced no further scroll events.
      const el = scrollRef.current;
      if (headerCollapsedRef.current && el && el.scrollTop <= 2) {
        headerCollapsedRef.current = false;
        setHeaderCollapsed(false);
        setNavMinimized(false);
      }
    }, 440);
  }, []);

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
    setHeaderCollapsedSettled(false);
    scrollAccum.current = 0;
    lastScrollTop.current = 0;
  }, [activeTab, setHeaderCollapsedSettled]);

  // A new session (sign-in or server switch) always starts on the notes list.
  const userId = user?.id ?? null;
  useEffect(() => {
    setActiveTab('notes');
    setMobileEditing(false);
  }, [userId]);

  // On phones, trashing the open note returns to the list instead of an empty editor pane.
  const editingGone = !activeNote || !!activeNote.deletedAt;
  useEffect(() => {
    if (editingGone) setMobileEditing(false);
  }, [editingGone]);

  // If the results no longer scroll, a collapsed header could never be expanded again.
  useEffect(() => {
    const el = scrollRef.current;
    if (el && el.scrollHeight <= el.clientHeight + 4) setHeaderCollapsedSettled(false);
  }, [filteredNotes.length, layout, groupBy, quickFilter, collapsedGroups, setHeaderCollapsedSettled]);

  // Card reveal generation: bumps (and replays the Piks reveal) when the visible list is reshaped.
  const revealSearch = useDebouncedValue(searchQuery.trim(), 250);
  revealState.current = nextRevealKey(
    revealState.current,
    revealSignature({
      tab: activeTab,
      layout,
      groupBy,
      sortOrder,
      quickFilter,
      sectionId: activeSectionId,
      tag: activeTag,
      search: revealSearch,
      userId,
    })
  );
  const revealKey = String(revealState.current.generation);

  // Incoming tab content slides 24px from the side of the tapped tab (the outgoing copy fades separately).
  useLayoutEffect(() => {
    const dir = pendingTabDir.current;
    pendingTabDir.current = null;
    const el = mainRef.current;
    if (dir === null || !el || typeof el.animate !== 'function') return;
    el.animate([{ translate: `${dir * NfMotion.tabSlidePx}px 0px` }, { translate: '0px 0px' }], {
      duration: NF_SPRINGS.snappy.durationMs,
      easing: springEase('snappy'),
    });
    el.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 200, easing: NfMotion.easeOut });
  }, [activeTab]);

  // Folder / tag / Trash filter changes swap the Notes title in place.
  useLayoutEffect(() => {
    const prev = titleSeen.current;
    const next = {
      tab: activeTab,
      filter: `${quickFilter === 'trash' ? 'trash' : ''}|${activeSectionId ?? ''}|${activeTag ?? ''}`,
    };
    titleSeen.current = next;
    const el = titleRef.current;
    if (!prev || prev.tab !== next.tab || prev.filter === next.filter || !el || prefersReducedMotion()) return;
    el.animate(
      [
        { opacity: 0, translate: '0px 8px' },
        { opacity: 1, translate: '0px 0px' },
      ],
      { duration: NfMotion.standardMs, easing: NfMotion.easeOut }
    );
  }, [activeTab, quickFilter, activeSectionId, activeTag]);

  // Layout / grouping switches cross-fade the list container while the cards replay their reveal.
  useLayoutEffect(() => {
    const el = listWrapRef.current;
    if (!el) return;
    if (!layoutShown.current) {
      layoutShown.current = true;
      return;
    }
    if (!prefersReducedMotion() && typeof el.animate === 'function') {
      el.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 180, easing: NfMotion.easeOut });
    }
  }, [layout, groupBy]);

  // Phone pop: the editor slides 30% to the right and fades over the list, then hides.
  useLayoutEffect(() => {
    if (!editorLeaving) return;
    const el = editorPaneRef.current;
    if (!el || typeof el.animate !== 'function') {
      setMobileEditing(false);
      setEditorLeaving(false);
      return;
    }
    const anim = el.animate(
      [
        { translate: '0px 0px', opacity: 1 },
        { translate: '30% 0px', opacity: 0 },
      ],
      { duration: NfMotion.popMs, easing: 'cubic-bezier(0.3, 0, 0.8, 0.15)', fill: 'forwards' }
    );
    editorLeaveAnim.current = anim;
    anim.finished.then(
      () => {
        setMobileEditing(false);
        setEditorLeaving(false);
      },
      () => {}
    );
  }, [editorLeaving]);

  useLayoutEffect(() => {
    if (mobileEditing) return;
    editorLeaveAnim.current?.cancel();
    editorLeaveAnim.current = null;
    setEditorLeaving(false);
  }, [mobileEditing]);

  if (!user) return null;

  function blurSearchIfFocused() {
    if (searchInputRef.current && document.activeElement === searchInputRef.current) {
      searchInputRef.current.blur();
    }
  }

  function switchTab(next: NoteFlowTab) {
    if (next === activeTab) return;
    blurSearchIfFocused();
    const el = mainRef.current;
    if (el && !prefersReducedMotion()) {
      fadeOutSnapshot(el, NfMotion.tabOutMs);
      pendingTabDir.current = Math.sign(tabIndex(next) - tabIndex(activeTab)) || 1;
    }
    setActiveTab(next);
  }

  function closeEditor() {
    if (prefersReducedMotion() || isWideLayout() || !editorPaneRef.current) {
      setMobileEditing(false);
      return;
    }
    setEditorLeaving(true);
  }

  async function handleQuickCreate(opts?: { locked?: boolean }) {
    if (!opts?.locked) switchTab('notes');
    if (quickFilter === 'trash') setQuickFilter('all');
    await createNote(opts);
    setEditorLeaving(false);
    setMobileEditing(true);
  }

  function handleSelectNote(id: string) {
    setActiveNoteId(id);
    setEditorLeaving(false);
    setMobileEditing(true);
  }

  function selectTab(tab: NoteFlowTab) {
    if (tab === activeTab) setNavMinimized(false);
    else switchTab(tab);
    setMobileEditing(false);
  }

  function toggleGroup(key: string) {
    setCollapsedGroups(prev => {
      const next = new Set(prev);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      return next;
    });
  }

  // Scrolling into the list (≥ 40px) collapses the header to [+] · search · sort and minimizes the
  // phone tab bar; scrolling back ≥ 40px or reaching the top restores both.
  function handleListScroll(e: React.UIEvent<HTMLDivElement>) {
    blurSearchIfFocused();
    const el = e.currentTarget;
    const top = el.scrollTop;
    const delta = top - lastScrollTop.current;
    lastScrollTop.current = top;
    if (performance.now() < settleUntil.current) return;
    if (top <= 2) {
      scrollAccum.current = 0;
      setNavMinimized(false);
      setHeaderCollapsedSettled(false);
      return;
    }
    if (delta === 0) return;
    if (delta > 0 !== scrollAccum.current > 0) scrollAccum.current = 0;
    scrollAccum.current += delta;
    if (scrollAccum.current >= SCROLL_INTENT_PX) {
      scrollAccum.current = 0;
      setNavMinimized(true);
      if (activeTab === 'notes' && el.scrollHeight - el.clientHeight > 220) setHeaderCollapsedSettled(true);
    } else if (scrollAccum.current <= -SCROLL_INTENT_PX) {
      scrollAccum.current = 0;
      setNavMinimized(false);
      setHeaderCollapsedSettled(false);
    }
  }

  const activeSection = sections.find(s => s.id === activeSectionId);
  const lockedBadge = lockedNotes.length > 0 && !pinUnlocked ? lockedNotes.length : 0;
  const isNotes = activeTab === 'notes';
  const collapsed = isNotes && headerCollapsed;
  const currentLayout = LAYOUT_OPTIONS.find(o => o.value === layout) ?? LAYOUT_OPTIONS[0];
  const LayoutIcon = currentLayout.Icon;
  const paneWidth = isNotes ? PANE_WIDTH[layout] : 360;

  const filterChips: { id: QuickFilter; label: string; Icon?: typeof Pin }[] = [
    { id: 'all', label: 'All' },
    { id: 'pinned', label: 'Pinned', Icon: Pin },
    { id: 'checklists', label: 'Checklists', Icon: CheckSquare },
    { id: 'attachments', label: 'Files', Icon: Paperclip },
    { id: 'trash', label: trashedNotes.length ? `Trash ${trashedNotes.length}` : 'Trash', Icon: Trash2 },
  ];

  const tabTitle: Record<NoteFlowTab, string> = {
    notes: quickFilter === 'trash' ? 'Trash' : activeSection ? activeSection.name : activeTag ? `#${activeTag}` : 'Notes',
    folders: 'Folders',
    tags: 'Tags',
    locked: 'Locked Vault',
    settings: 'Settings',
  };

  const tabSubtitle: Partial<Record<NoteFlowTab, string>> = {
    notes: `${filteredNotes.length} ${filteredNotes.length === 1 ? 'note' : 'notes'}`,
    folders: `${sections.length} folders`,
    locked: `${lockedNotes.length} protected`,
  };

  const titleBlock = (
    <div ref={titleRef} className="min-w-0">
      <h1 className="truncate text-[28px] font-bold leading-tight tracking-[-0.03em] text-ink">{tabTitle[activeTab]}</h1>
      {tabSubtitle[activeTab] && <p className="mt-0.5 text-[13px] font-medium text-muted">{tabSubtitle[activeTab]}</p>}
    </div>
  );

  const syncChip = (isOffline || pendingOpsCount > 0) && (
    <button
      type="button"
      onClick={() => void syncNow()}
      title="Sync now"
      className="nf-chip nf-rise-in h-8 px-2.5 text-xs"
      style={{ background: 'color-mix(in srgb, var(--warning) 15%, transparent)', color: 'var(--warning)' }}
    >
      <CloudOff className={`h-3.5 w-3.5 ${syncStatus === 'syncing' ? 'animate-pulse' : ''}`} />
      {pendingOpsCount > 0 ? `${pendingOpsCount} pending` : 'Offline'}
    </button>
  );

  return (
    <div className={`flex h-[100dvh] w-screen overflow-hidden bg-canvas text-ink ${enteringFromAuth ? 'nf-shell-in' : ''}`}>
      <DesktopNavRail activeTab={activeTab} badges={{ locked: lockedBadge }} onSelect={selectTab} onQuickCreate={() => void handleQuickCreate()} />

      <main
        ref={mainRef}
        className={`relative flex h-full min-w-0 flex-col bg-canvas ${
          activeTab === 'settings'
            ? 'flex-1'
            : mobileEditing && !editorLeaving
              ? 'nf-list-pane hidden md:flex md:flex-none md:border-r'
              : 'nf-list-pane flex-1 md:flex-none md:border-r'
        }`}
        style={{ borderColor: 'var(--border-subtle)', '--list-pane-w': `${paneWidth}px` } as CSSProperties}
      >
        {isNotes ? (
          <header className="nf-notes-header shrink-0 pb-3 pt-[max(14px,env(safe-area-inset-top))]" data-collapsed={collapsed}>
            <Collapsible open={!collapsed} slide>
              <div className="flex items-end justify-between gap-2 px-4 pb-3">
                {titleBlock}
                <div className="flex shrink-0 items-center gap-1.5 pb-0.5">
                  {syncChip}
                  <DropdownMenu
                    ariaLabel="Layout and grouping"
                    title="Layout and grouping"
                    align="end"
                    minWidth={220}
                    triggerClassName="nf-square-btn nf-square-btn-sm"
                    sections={[
                      {
                        title: 'Layout',
                        items: LAYOUT_OPTIONS.map(o => ({
                          id: `layout-${o.value}`,
                          label: o.label,
                          icon: <o.Icon className="h-[18px] w-[18px]" />,
                          checked: layout === o.value,
                          onSelect: () => setLayout(o.value),
                        })),
                      },
                      {
                        title: 'Group by',
                        items: GROUP_OPTIONS.map(o => ({
                          id: `group-${o.value}`,
                          label: o.label,
                          icon: <o.Icon className="h-[18px] w-[18px]" />,
                          checked: groupBy === o.value,
                          onSelect: () => setGroupBy(o.value),
                        })),
                      },
                    ]}
                  >
                    <LayoutIcon key={layout} className="nf-rise-in h-[18px] w-[18px]" />
                  </DropdownMenu>
                </div>
              </div>
            </Collapsible>

            <div className="flex items-center gap-2 px-4">
              <button
                type="button"
                onClick={() => void handleQuickCreate()}
                aria-label="New note"
                title="New note (Ctrl+N)"
                className="nf-btn nf-btn-primary h-11 w-11 shrink-0 rounded-[12px] p-0"
              >
                <Plus className="h-[22px] w-[22px]" strokeWidth={2.4} />
              </button>
              <div className="nf-search relative min-w-0 flex-1">
                <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
                <input
                  ref={searchInputRef}
                  type="text"
                  inputMode="search"
                  aria-label="Search notes"
                  value={searchQuery}
                  onChange={e => setSearchQuery(e.target.value)}
                  placeholder="Search notes…"
                  className="nf-input h-11 w-full rounded-[12px] pl-9 pr-9 text-sm"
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
              <DropdownMenu
                ariaLabel="Sort notes"
                title="Sort notes"
                align="end"
                triggerClassName="nf-square-btn"
                sections={[
                  {
                    title: 'Sort by',
                    items: SORT_OPTIONS.map(o => ({
                      id: o.value,
                      label: o.label,
                      icon: <o.Icon className="h-[18px] w-[18px]" />,
                      checked: sortOrder === o.value,
                      onSelect: () => setSortOrder(o.value),
                    })),
                  },
                ]}
              >
                <ArrowUpDown className="h-[18px] w-[18px]" />
              </DropdownMenu>
            </div>

            <Collapsible open={!collapsed} slide>
              <div className="nf-no-scrollbar flex items-center gap-1.5 overflow-x-auto px-4 pt-3">
                {(activeSection || activeTag) && quickFilter !== 'trash' && (
                  <button
                    type="button"
                    onClick={() => {
                      blurSearchIfFocused();
                      setActiveSectionId(null);
                      setActiveTag(null);
                    }}
                    className="nf-filter-chip nf-rise-in"
                    style={{ color: 'var(--accent)', borderColor: 'var(--accent-ring)' }}
                  >
                    <X className="h-3.5 w-3.5" /> Clear filter
                  </button>
                )}
                {filterChips.map(({ id, label, Icon }) => {
                  const active = quickFilter === id;
                  return (
                    <button
                      key={id}
                      type="button"
                      onClick={() => {
                        blurSearchIfFocused();
                        setQuickFilter(id);
                      }}
                      aria-pressed={active}
                      data-selected={active}
                      className="nf-filter-chip"
                    >
                      {Icon && <Icon className="h-3.5 w-3.5" />}
                      {label}
                    </button>
                  );
                })}
              </div>
            </Collapsible>
          </header>
        ) : (
          <header className="shrink-0 px-4 pb-3 pt-[max(16px,env(safe-area-inset-top))]">{titleBlock}</header>
        )}

        <div
          ref={scrollRef}
          data-nf-scroll
          onScroll={handleListScroll}
          onTouchMove={blurSearchIfFocused}
          onWheel={blurSearchIfFocused}
          className="flex-1 overflow-y-auto px-4 pb-32 pt-1 md:pb-6"
        >
          <RevealScope revealKey={revealKey}>
            <div key={activeTab}>
              {isNotes && (
                <div className="space-y-2.5 pt-1">
                  {quickFilter === 'trash' && trashedNotes.length > 0 && (
                    <div className="nf-card flex items-center justify-between p-3 text-xs">
                      <span className="text-muted">Trash empties automatically after 30 days.</span>
                      <button
                        type="button"
                        onClick={() => {
                          const count = trashedNotes.length;
                          const ids = trashedNotes.map(n => `note:${n.id}`);
                          setPendingConfirm({
                            title: 'Empty Trash?',
                            message: `Permanently delete all ${count} ${count === 1 ? 'note' : 'notes'} in Trash? This can't be undone.`,
                            confirmLabel: 'Empty Trash',
                            onConfirm: () => {
                              setPendingConfirm(null);
                              void animateExit(ids).then(() => emptyTrash());
                            },
                          });
                        }}
                        className="font-semibold hover:underline"
                        style={{ color: 'var(--danger)' }}
                      >
                        Empty trash
                      </button>
                    </div>
                  )}

                  {isLoading && filteredNotes.length === 0 ? (
                    <div className="space-y-2.5">
                      {[1, 2, 3].map(n => (
                        <div key={n} className="h-24 animate-pulse rounded-xl bg-elevated" />
                      ))}
                    </div>
                  ) : filteredNotes.length === 0 ? (
                    <div className="nf-card nf-float-in flex flex-col items-center gap-2.5 p-8 text-center">
                      <span className="nf-tile h-12 w-12 rounded-xl">
                        <StickyNote className="h-6 w-6" />
                      </span>
                      <h3 className="text-base font-semibold text-ink">
                        {quickFilter === 'trash' ? 'Trash is empty' : searchQuery ? 'No matching notes' : 'No notes here yet'}
                      </h3>
                      <p className="max-w-[240px] text-xs text-muted">
                        {quickFilter === 'trash'
                          ? 'Deleted notes stay here for 30 days.'
                          : 'Tap + to capture a quick thought, checklist, or markdown note.'}
                      </p>
                      {quickFilter !== 'trash' && (
                        <button type="button" onClick={() => void handleQuickCreate()} className="nf-btn nf-btn-primary nf-btn-sm mt-1">
                          <Plus className="h-4 w-4" /> New note
                        </button>
                      )}
                    </div>
                  ) : (
                    <div key={`${layout}-${groupBy}`} ref={listWrapRef}>
                      <NotesList
                        notes={filteredNotes}
                        layout={layout}
                        groupBy={groupBy}
                        sortOrder={sortOrder}
                        sections={sections}
                        activeNoteId={activeNoteId}
                        dark={resolvedDark}
                        vaultUnlocked={pinUnlocked}
                        isTrash={quickFilter === 'trash'}
                        collapsedGroups={collapsedGroups}
                        onToggleGroup={toggleGroup}
                        onSelect={id => {
                          if (quickFilter !== 'trash') handleSelectNote(id);
                        }}
                        placementAnimations={searchQuery.trim() === revealSearch}
                        onRestore={id => void animateExit([`note:${id}`]).then(() => restoreNote(id))}
                        onPermanentDelete={id => {
                          const target = trashedNotes.find(n => n.id === id);
                          const label = target?.title.trim() || 'Untitled';
                          setPendingConfirm({
                            title: 'Delete note forever?',
                            message: `"${label}" will be permanently deleted. This can't be undone.`,
                            confirmLabel: 'Delete forever',
                            onConfirm: () => {
                              setPendingConfirm(null);
                              void animateExit([`note:${id}`]).then(() => permanentlyDeleteNote(id));
                            },
                          });
                        }}
                      />
                    </div>
                  )}
                </div>
              )}

              {activeTab === 'folders' && (
                <FoldersView
                  onOpenFolder={sectionId => {
                    setActiveSectionId(sectionId);
                    setActiveTag(null);
                    setQuickFilter('all');
                    switchTab('notes');
                  }}
                />
              )}

              {activeTab === 'tags' && (
                <TagsView
                  onOpenTag={tag => {
                    setActiveTag(tag);
                    setActiveSectionId(null);
                    setQuickFilter('all');
                    switchTab('notes');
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
          </RevealScope>
        </div>
      </main>

      {activeTab !== 'settings' && (
        <section
          ref={editorPaneRef}
          className={`h-full min-w-0 flex-1 overflow-hidden ${
            editorLeaving
              ? 'pointer-events-none fixed inset-0 z-30 flex flex-col'
              : mobileEditing
                ? 'flex flex-col'
                : 'hidden md:flex md:flex-col'
          }`}
        >
          {activeNote && !activeNote.deletedAt ? (
            <div key={activeNote.id} className="nf-editor-in h-full">
              <NoteEditor
                note={activeNote}
                onBack={closeEditor}
                onRequestUnlock={() => setPinModal({ mode: 'unlock' })}
                onRequestPinSetup={afterSetup => setPinModal({ mode: 'setup', afterSuccess: afterSetup })}
              />
            </div>
          ) : (
            <div className="nf-float-in flex h-full flex-col items-center justify-center gap-3 p-8 text-center">
              <div className="nf-tile h-16 w-16 rounded-2xl">
                <FilePlus2 className="h-8 w-8" />
              </div>
              <h2 className="text-xl font-bold tracking-[-0.02em] text-ink">Capture anything instantly</h2>
              <p className="max-w-[320px] text-sm text-muted">Pick a note on the left or start a fresh markdown note, checklist, or photo collection.</p>
              <button type="button" onClick={() => void handleQuickCreate()} className="nf-btn nf-btn-primary mt-1 px-5">
                <Plus className="h-4 w-4" /> New note
                <kbd className="ml-1 rounded-xs bg-white/20 px-1.5 py-0.5 text-[10px] font-semibold">Ctrl N</kbd>
              </button>
            </div>
          )}
        </section>
      )}

      <FloatingNavBar
        activeTab={activeTab}
        badges={{ locked: lockedBadge }}
        minimized={navMinimized}
        hidden={mobileEditing && !editorLeaving}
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

      {pendingConfirm && (
        <ConfirmDialog
          title={pendingConfirm.title}
          message={pendingConfirm.message}
          confirmLabel={pendingConfirm.confirmLabel}
          onConfirm={pendingConfirm.onConfirm}
          onCancel={() => setPendingConfirm(null)}
        />
      )}
    </div>
  );
}

type AuthPhase = 'shown' | 'leaving' | 'gone';

/** Sign-in fades/scales the auth screen out over the shell fading in; signing out fades the auth screen back in. */
function SessionRoot() {
  const { user } = useAuth();
  const signedIn = !!user;
  const [authPhase, setAuthPhase] = useState<AuthPhase>(signedIn ? 'gone' : 'shown');

  useLayoutEffect(() => {
    if (!signedIn) setAuthPhase('shown');
    else setAuthPhase(p => (p === 'shown' ? (prefersReducedMotion() ? 'gone' : 'leaving') : p));
  }, [signedIn]);

  useEffect(() => {
    if (authPhase !== 'leaving') return;
    const t = window.setTimeout(() => setAuthPhase('gone'), 600);
    return () => window.clearTimeout(t);
  }, [authPhase]);

  return (
    <>
      {signedIn && <NoteFlowShell enteringFromAuth={authPhase === 'leaving'} />}
      {authPhase !== 'gone' && (
        <div
          className={`nf-auth-layer ${authPhase === 'leaving' ? 'nf-auth-out' : 'nf-auth-in'}`}
          aria-hidden={authPhase === 'leaving'}
          onAnimationEnd={e => {
            if (e.target === e.currentTarget && authPhase === 'leaving') setAuthPhase('gone');
          }}
        >
          <AuthScreen />
        </div>
      )}
    </>
  );
}

export function App() {
  useAutoHideKeyboard();
  const shareMatch = typeof window !== 'undefined' ? window.location.pathname.match(/^\/share\/([^/]+)\/?$/) : null;

  return (
    <ThemeProvider>
      {shareMatch ? (
        <ShareView token={decodeURIComponent(shareMatch[1])} />
      ) : (
        <AuthProvider>
          <NotesProvider>
            <SessionRoot />
          </NotesProvider>
        </AuthProvider>
      )}
    </ThemeProvider>
  );
}

export default App;
