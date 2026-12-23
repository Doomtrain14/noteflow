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
    <span className="nf-badge nf-rise-in" aria-label={`${count} new`}>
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
 * Phone tab bar ported from Sanka's FloatingNavBar.kt: a 64px frosted glass bar (30px radius) whose
 * 22px-radius indicator springs between tabs, collapsing into a circular glass pill while scrolling
 * down and sliding away while a note is open.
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
              width: `${100 / NAV_ITEMS.length}%`,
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
                      className="nf-tab-icon h-[23px] w-[23px]"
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
        <span className="relative flex">
          <span className="flex h-9 w-9 items-center justify-center rounded-full bg-accent text-white">
            <ActiveIcon className="h-[19px] w-[19px]" strokeWidth={2.3} />
          </span>
          {anyBadge && (
            <span
              className="absolute -right-0.5 -top-0.5 h-[11px] w-[11px] rounded-full"
              style={{ background: 'var(--danger)', border: '2px solid var(--glass-solid)' }}
            />
          )}
        </span>
        <span className="ml-[9px] text-[14px] font-semibold tracking-[-0.01em]">{activeItem.label}</span>
        <ChevronUp className="ml-1 h-5 w-5 text-muted" />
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

/** Tablet/desktop navigation in the shape of a Material 3 NavigationRail (Sanka's tablet shell). */
export function DesktopNavRail({ activeTab, badges = {}, onSelect, onQuickCreate }: DesktopNavRailProps) {
  return (
    <aside
      aria-label="Workspace navigation"
      className="hidden w-[80px] shrink-0 flex-col items-center border-r bg-chrome py-4 md:flex"
      style={{ borderColor: 'var(--border-subtle)' }}
    >
      <img src="/noteflow-icon.svg" alt="NoteFlow" className="h-10 w-10" />

      <button
        type="button"
        onClick={onQuickCreate}
        title="New note (Ctrl+N)"
        aria-label="New note"
        className="nf-btn nf-btn-primary mt-4 h-12 w-12 rounded-[14px] p-0"
      >
        <Plus className="h-6 w-6" strokeWidth={2.4} />
      </button>

      <nav className="flex w-full flex-1 flex-col items-center justify-center gap-3">
        {NAV_ITEMS.map(({ id, label, Icon }) => {
          const selected = id === activeTab;
          return (
            <button
              key={id}
              type="button"
              onClick={() => onSelect(id)}
              aria-current={selected ? 'page' : undefined}
              data-active={selected}
              className="nf-rail-item"
            >
              <span className="nf-rail-pill">
                <Icon className="h-[22px] w-[22px]" strokeWidth={selected ? 2.3 : 1.85} />
                <Badge count={badges[id] ?? 0} />
              </span>
              <span className={`text-[12px] leading-4 ${selected ? 'font-semibold' : 'font-medium'}`}>{label}</span>
            </button>
          );
        })}
      </nav>
    </aside>
  );
}
