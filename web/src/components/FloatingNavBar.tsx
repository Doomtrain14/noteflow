import { ChevronUp, Folder, Lock, Settings, StickyNote, Tag } from 'lucide-react';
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

interface FloatingNavBarProps {
  activeTab: NoteFlowTab;
  badges?: Partial<Record<NoteFlowTab, number>>;
  minimized: boolean;
  onSelect: (tab: NoteFlowTab) => void;
  onExpand: () => void;
}

/**
 * Matches Sanka's FloatingNavBar.kt and iOS 26 Liquid Glass tab bar:
 * 64px frosted glass pill (30px radius) with animated sliding active indicator
 * and scroll-down minimize to a compact circular glass pill.
 */
export function FloatingNavBar({ activeTab, badges = {}, minimized, onSelect, onExpand }: FloatingNavBarProps) {
  const activeIndex = Math.max(
    0,
    NAV_ITEMS.findIndex(item => item.id === activeTab)
  );
  const activeItem = NAV_ITEMS[activeIndex] ?? NAV_ITEMS[0];
  const hasAnyBadge = Object.values(badges).some(v => (v ?? 0) > 0);

  if (minimized) {
    const ActiveIcon = activeItem.Icon;
    return (
      <div className="fixed inset-x-0 bottom-0 z-40 flex justify-center pb-[max(12px,env(safe-area-inset-bottom))] pointer-events-none md:hidden">
        <button
          type="button"
          onClick={onExpand}
          aria-label="Expand navigation bar"
          className="nf-glass pointer-events-auto flex h-[50px] items-center gap-2 rounded-full pl-[7px] pr-3.5 text-ink transition-transform duration-200 active:scale-95"
        >
          <span className="relative flex h-9 w-9 items-center justify-center rounded-full bg-accent text-white shadow-sm">
            <ActiveIcon className="h-[19px] w-[19px]" strokeWidth={2.2} />
            {hasAnyBadge && (
              <span className="absolute -right-0.5 -top-0.5 h-2.5 w-2.5 rounded-full bg-[#EA4335] ring-2 ring-surface" />
            )}
          </span>
          <span className="text-[13.5px] font-semibold tracking-[-0.01em]">{activeItem.label}</span>
          <ChevronUp className="h-4 w-4 text-muted" />
        </button>
      </div>
    );
  }

  return (
    <nav
      aria-label="Primary navigation"
      className="fixed inset-x-0 bottom-0 z-40 flex justify-center px-4 pb-[max(10px,env(safe-area-inset-bottom))] pointer-events-none md:hidden"
    >
      <div className="nf-glass pointer-events-auto relative h-[64px] w-full max-w-[560px] rounded-[30px] px-1.5">
        {/* Sliding active indicator pill */}
        <div
          aria-hidden="true"
          className="pointer-events-none absolute bottom-[7px] top-[7px] left-1.5 rounded-[22px] transition-transform duration-300 ease-[cubic-bezier(0.22,1,0.36,1)]"
          style={{
            width: `calc((100% - 12px) / ${NAV_ITEMS.length})`,
            transform: `translateX(${activeIndex * 100}%)`,
            padding: '0 3px',
          }}
        >
          <div className="h-full w-full rounded-[22px]" style={{ backgroundColor: 'var(--accent-soft)' }} />
        </div>

        <div className="relative grid h-full" style={{ gridTemplateColumns: `repeat(${NAV_ITEMS.length}, minmax(0, 1fr))` }}>
          {NAV_ITEMS.map(({ id, label, Icon }) => {
            const selected = id === activeTab;
            const badge = badges[id] ?? 0;
            return (
              <button
                key={id}
                type="button"
                onClick={() => onSelect(id)}
                aria-current={selected ? 'page' : undefined}
                className="flex flex-col items-center justify-center gap-0.5 rounded-[22px] transition-colors"
                style={{ color: selected ? 'var(--accent)' : 'var(--muted)' }}
              >
                <span className="relative flex items-center justify-center">
                  <Icon
                    className={`h-[22px] w-[22px] transition-transform duration-200 ${selected ? 'scale-110' : 'scale-100'}`}
                    strokeWidth={selected ? 2.3 : 1.85}
                  />
                  {badge > 0 && (
                    <span className="absolute -right-2.5 -top-1.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-[#EA4335] px-1 text-[9.5px] font-bold text-white ring-2 ring-surface">
                      {badge > 99 ? '99+' : badge}
                    </span>
                  )}
                </span>
                <span className={`text-[10.5px] leading-none ${selected ? 'font-semibold' : 'font-medium'}`}>
                  {label}
                </span>
              </button>
            );
          })}
        </div>
      </div>
    </nav>
  );
}

interface DesktopNavRailProps {
  activeTab: NoteFlowTab;
  badges?: Partial<Record<NoteFlowTab, number>>;
  onSelect: (tab: NoteFlowTab) => void;
  onQuickCreate: () => void;
}

/**
 * Matches Sanka's Android Tablet NavigationRail & iPad NavigationSplitView sidebar.
 */
export function DesktopNavRail({ activeTab, badges = {}, onSelect, onQuickCreate }: DesktopNavRailProps) {
  return (
    <aside
      aria-label="Workspace navigation"
      className="hidden md:flex w-[84px] shrink-0 flex-col items-center border-r bg-chrome py-4"
      style={{ borderColor: 'var(--border-subtle)' }}
    >
      <button
        type="button"
        onClick={() => onSelect('notes')}
        className="mb-4 flex h-11 w-11 items-center justify-center rounded-[14px] transition-transform hover:scale-105"
        title="NoteFlow"
      >
        <img src="/noteflow-icon.svg" alt="NoteFlow" className="h-10 w-10 rounded-[12px]" />
      </button>

      <button
        type="button"
        onClick={onQuickCreate}
        title="New note (Ctrl+N)"
        className="nf-btn-primary mb-5 flex h-11 w-11 items-center justify-center rounded-[14px] text-xl font-semibold"
      >
        +
      </button>

      <nav className="flex flex-1 flex-col items-center gap-1.5">
        {NAV_ITEMS.map(({ id, label, Icon }) => {
          const selected = id === activeTab;
          const badge = badges[id] ?? 0;
          return (
            <button
              key={id}
              type="button"
              onClick={() => onSelect(id)}
              aria-current={selected ? 'page' : undefined}
              className="group flex w-[66px] flex-col items-center gap-1 rounded-[16px] py-2 transition-colors"
              style={{
                color: selected ? 'var(--accent)' : 'var(--muted)',
                backgroundColor: selected ? 'var(--accent-soft)' : 'transparent',
              }}
            >
              <span className="relative">
                <Icon className="h-[21px] w-[21px]" strokeWidth={selected ? 2.3 : 1.85} />
                {badge > 0 && (
                  <span className="absolute -right-2 -top-1.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-[#EA4335] px-1 text-[9.5px] font-bold text-white">
                    {badge > 99 ? '99+' : badge}
                  </span>
                )}
              </span>
              <span className={`text-[11px] leading-none ${selected ? 'font-semibold' : 'font-medium'}`}>{label}</span>
            </button>
          );
        })}
      </nav>
    </aside>
  );
}
