import { ChevronUp, Folder, Lock, Plus, Settings, StickyNote, Tag } from 'lucide-react';
import type { NoteFlowTab } from '../types';

export interface NavItemDef {
  id: NoteFlowTab;
  label: string;
  Icon: typeof StickyNote;
}

export const NAV_ITEMS: NavItemDef[] = [
  { id: 'notes', label: 'Notes', Icon: StickyNote },
  { id: 'folders', label: 'Folders', Icon: Folder },
  { id: 'tags', label: 'Tags', Icon: Tag },
  { id: 'locked', label: 'Locked', Icon: Lock },
  { id: 'settings', label: 'Settings', Icon: Settings },
];

function Badge({ count }: { count: number }) {
  if (count <= 0) return null;
  return (
    <span
      className="nf-rise-in absolute -right-2.5 -top-1.5 flex h-4 min-w-4 items-center justify-center rounded-xs px-1 text-[9.5px] font-bold text-white"
      style={{ background: 'var(--danger)', boxShadow: '0 0 0 2px var(--bg-chrome)' }}
    >
      {count > 99 ? '99+' : count}
    </span>
  );
}

interface FloatingNavBarProps {
  activeTab: NoteFlowTab;
  badges?: Partial<Record<NoteFlowTab, number>>;
  minimized: boolean;
  hidden: boolean;
  onSelect: (tab: NoteFlowTab) => void;
  onExpand: () => void;
}

/**
 * Phone tab bar matching Sanka's FloatingNavBar.kt: a 64px frosted glass bar whose active pill
 * springs (and briefly stretches) between tabs, collapsing into a compact glass pill while
 * scrolling down and sliding away while a note is open.
 */
export function FloatingNavBar({ activeTab, badges = {}, minimized, hidden, onSelect, onExpand }: FloatingNavBarProps) {
  const activeIndex = Math.max(0, NAV_ITEMS.findIndex(item => item.id === activeTab));
  const activeItem = NAV_ITEMS[activeIndex];
  const ActiveIcon = activeItem.Icon;
  const anyBadge = Object.values(badges).some(v => (v ?? 0) > 0);
  const state = hidden ? 'hidden' : minimized ? 'minimized' : 'expanded';

  return (
    <div className="nf-tabbar-wrap md:hidden" data-state={state} aria-hidden={hidden}>
      <nav aria-label="Primary navigation" className="nf-glass nf-sheen nf-tabbar">
        <div className="relative h-full">
          <div
            aria-hidden="true"
            className="nf-tabbar-indicator"
            style={{
              width: `calc((100% - 0px) / ${NAV_ITEMS.length})`,
              left: 0,
              transform: `translateX(${activeIndex * 100}%)`,
            }}
          >
            <span key={activeIndex} />
          </div>
          <div className="relative grid h-full" style={{ gridTemplateColumns: `repeat(${NAV_ITEMS.length}, minmax(0, 1fr))` }}>
            {NAV_ITEMS.map(({ id, label, Icon }) => {
              const selected = id === activeTab;
              return (
                <button
                  key={id}
                  type="button"
                  tabIndex={hidden || minimized ? -1 : 0}
                  onClick={() => onSelect(id)}
                  aria-current={selected ? 'page' : undefined}
                  data-active={selected}
                  className="nf-tab-btn"
                >
                  <span className="relative flex">
                    <Icon
                      key={selected ? `${id}-on` : `${id}-off`}
                      className="nf-tab-icon h-[22px] w-[22px]"
                      strokeWidth={selected ? 2.3 : 1.85}
                    />
                    <Badge count={badges[id] ?? 0} />
                  </span>
                  <span className={`text-[10.5px] leading-none ${selected ? 'font-semibold' : 'font-medium'}`}>{label}</span>
                </button>
              );
            })}
          </div>
        </div>
      </nav>

      <button
        type="button"
        tabIndex={minimized && !hidden ? 0 : -1}
        onClick={onExpand}
        aria-label={`Show tabs (current: ${activeItem.label})`}
        className="nf-glass nf-sheen nf-tabbar-mini"
      >
        <span className="relative flex h-9 w-9 items-center justify-center rounded-lg bg-accent text-white">
          <ActiveIcon className="h-[18px] w-[18px]" strokeWidth={2.3} />
          {anyBadge && (
            <span
              className="absolute -right-1 -top-1 h-2.5 w-2.5 rounded-xs"
              style={{ background: 'var(--danger)', boxShadow: '0 0 0 2px var(--bg-chrome)' }}
            />
          )}
        </span>
        <span className="text-[13.5px] font-semibold tracking-[-0.01em]">{activeItem.label}</span>
        <ChevronUp className="h-4 w-4 text-muted" />
      </button>
    </div>
  );
}

interface DesktopNavRailProps {
  activeTab: NoteFlowTab;
  badges?: Partial<Record<NoteFlowTab, number>>;
  onSelect: (tab: NoteFlowTab) => void;
  onQuickCreate: () => void;
}

const RAIL_ITEM = 58;
const RAIL_GAP = 6;

/** Tablet/desktop rail matching the Android NavigationRail and iPad sidebar, with a sliding indicator. */
export function DesktopNavRail({ activeTab, badges = {}, onSelect, onQuickCreate }: DesktopNavRailProps) {
  const activeIndex = Math.max(0, NAV_ITEMS.findIndex(item => item.id === activeTab));
  return (
    <aside
      aria-label="Workspace navigation"
      className="hidden w-[84px] shrink-0 flex-col items-center border-r bg-chrome py-4 md:flex"
      style={{ borderColor: 'var(--border-subtle)' }}
    >
      <img src="/noteflow-icon.svg" alt="NoteFlow" className="mb-4 h-10 w-10" />

      <button
        type="button"
        onClick={onQuickCreate}
        title="New note (Ctrl+N)"
        aria-label="New note"
        className="nf-btn nf-btn-primary mb-6 h-11 w-11"
      >
        <Plus className="h-5 w-5" strokeWidth={2.6} />
      </button>

      <nav className="relative flex w-full flex-1 flex-col" style={{ gap: RAIL_GAP }}>
        <span
          aria-hidden="true"
          className="nf-rail-indicator"
          style={{ transform: `translateY(${activeIndex * (RAIL_ITEM + RAIL_GAP)}px)` }}
        >
          <span key={activeIndex} className="block h-full w-full rounded-lg" style={{ animation: 'nf-stretch 420ms var(--ease-out)' }} />
        </span>
        {NAV_ITEMS.map(({ id, label, Icon }) => {
          const selected = id === activeTab;
          return (
            <button
              key={id}
              type="button"
              onClick={() => onSelect(id)}
              aria-current={selected ? 'page' : undefined}
              data-active={selected}
              className="nf-tab-btn relative mx-[9px]"
              style={{ height: RAIL_ITEM }}
            >
              <span className="relative flex">
                <Icon
                  key={selected ? `${id}-on` : `${id}-off`}
                  className="nf-tab-icon h-[21px] w-[21px]"
                  strokeWidth={selected ? 2.3 : 1.85}
                />
                <Badge count={badges[id] ?? 0} />
              </span>
              <span className={`text-[11px] leading-none ${selected ? 'font-semibold' : 'font-medium'}`}>{label}</span>
            </button>
          );
        })}
      </nav>
    </aside>
  );
}
