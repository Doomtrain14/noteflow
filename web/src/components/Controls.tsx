import {
  useCallback,
  useEffect,
  useId,
  useLayoutEffect,
  useRef,
  useState,
  type CSSProperties,
  type KeyboardEvent as ReactKeyboardEvent,
  type ReactNode,
} from 'react';
import { createPortal } from 'react-dom';
import { Check, ChevronDown } from 'lucide-react';
import { NfMotion, prefersReducedMotion } from '../utils/motion';

/* ── Switch (Material 3) ─────────────────────────────────────────────────────────── */

interface SwitchProps {
  checked: boolean;
  onChange: (next: boolean) => void;
  label?: string;
  description?: string;
  disabled?: boolean;
}

export function Switch({ checked, onChange, label, description, disabled }: SwitchProps) {
  const id = useId();
  const control = (
    <button
      id={id}
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      disabled={disabled}
      data-checked={checked}
      onClick={() => onChange(!checked)}
      className="nf-switch"
    >
      <span className="nf-switch-thumb" />
    </button>
  );
  if (!label) return control;
  return (
    <div className="flex items-center justify-between gap-4">
      <label htmlFor={id} className="min-w-0 cursor-pointer">
        <span className="block text-[14px] font-medium text-ink">{label}</span>
        {description && <span className="block text-xs text-muted">{description}</span>}
      </label>
      {control}
    </div>
  );
}

/* ── Checkbox (Material 3) ───────────────────────────────────────────────────────── */

interface CheckboxProps {
  checked: boolean;
  onToggle: () => void;
  ariaLabel: string;
  size?: number;
}

export function Checkbox({ checked, onToggle, ariaLabel, size = 18 }: CheckboxProps) {
  const ref = useRef<HTMLButtonElement>(null);
  return (
    <button
      ref={ref}
      type="button"
      role="checkbox"
      aria-checked={checked}
      aria-label={ariaLabel}
      data-checked={checked}
      onClick={() => {
        const el = ref.current;
        if (el && typeof el.animate === 'function' && !prefersReducedMotion()) {
          el.animate([{ scale: '1' }, { scale: '1.18', offset: 0.4 }, { scale: '1' }], { duration: 220, easing: NfMotion.easeOut });
        }
        onToggle();
      }}
      className="nf-checkbox"
      style={{ width: size, height: size }}
    >
      <Check style={{ width: size * 0.78, height: size * 0.78 }} strokeWidth={3.4} />
    </button>
  );
}

/* ── Filter-chip row for single choices (replaces segmented controls) ───────────── */

export interface ChoiceOption<T extends string> {
  value: T;
  label: string;
  icon?: ReactNode;
}

interface ChoiceChipsProps<T extends string> {
  value: T;
  options: ChoiceOption<T>[];
  onChange: (value: T) => void;
  ariaLabel: string;
  className?: string;
}

export function ChoiceChips<T extends string>({ value, options, onChange, ariaLabel, className = '' }: ChoiceChipsProps<T>) {
  const refs = useRef<(HTMLButtonElement | null)[]>([]);

  function onKeyDown(e: ReactKeyboardEvent, index: number) {
    const step = e.key === 'ArrowRight' || e.key === 'ArrowDown' ? 1 : e.key === 'ArrowLeft' || e.key === 'ArrowUp' ? -1 : 0;
    if (!step) return;
    e.preventDefault();
    const next = (index + step + options.length) % options.length;
    onChange(options[next].value);
    refs.current[next]?.focus();
  }

  return (
    <div role="radiogroup" aria-label={ariaLabel} className={`flex flex-wrap gap-2 ${className}`}>
      {options.map((o, i) => {
        const selected = o.value === value;
        return (
          <button
            key={o.value}
            ref={el => {
              refs.current[i] = el;
            }}
            type="button"
            role="radio"
            aria-checked={selected}
            tabIndex={selected ? 0 : -1}
            data-selected={selected}
            onClick={() => onChange(o.value)}
            onKeyDown={e => onKeyDown(e, i)}
            className="nf-filter-chip"
          >
            {(selected || o.icon) && (
              <span className="nf-filter-chip-lead" aria-hidden="true">
                {selected ? <Check className="h-4 w-4" strokeWidth={2.6} /> : o.icon}
              </span>
            )}
            <span className="truncate">{o.label}</span>
          </button>
        );
      })}
    </div>
  );
}

/* ── Anchored dropdown menu ──────────────────────────────────────────────────────── */

export interface MenuItem {
  id: string;
  label: string;
  icon?: ReactNode;
  /** When defined the item behaves as a radio option and shows a checkmark when true. */
  checked?: boolean;
  onSelect: () => void;
}

export interface MenuSection {
  title?: string;
  items: MenuItem[];
}

interface DropdownMenuProps {
  ariaLabel: string;
  sections: MenuSection[];
  children: ReactNode;
  align?: 'start' | 'end';
  minWidth?: number;
  matchTriggerWidth?: boolean;
  triggerClassName?: string;
  triggerStyle?: CSSProperties;
  title?: string;
}

interface MenuPosition {
  top: number;
  left: number;
  maxHeight: number;
  origin: string;
}

export function DropdownMenu({
  ariaLabel,
  sections,
  children,
  align = 'start',
  minWidth = 200,
  matchTriggerWidth = false,
  triggerClassName = '',
  triggerStyle,
  title,
}: DropdownMenuProps) {
  const [open, setOpen] = useState(false);
  const [closing, setClosing] = useState(false);
  const [active, setActive] = useState(0);
  const [pos, setPos] = useState<MenuPosition | null>(null);
  const [triggerWidth, setTriggerWidth] = useState(0);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);
  const exitAnim = useRef<Animation | null>(null);
  const itemRefs = useRef<(HTMLButtonElement | null)[]>([]);
  const menuId = useId();
  const items = sections.flatMap(s => s.items);

  const close = useCallback((focusTrigger: boolean) => {
    if (focusTrigger) triggerRef.current?.focus();
    const menu = menuRef.current;
    const finish = () => {
      exitAnim.current = null;
      setOpen(false);
      setPos(null);
      setClosing(false);
    };
    if (!menu || typeof menu.animate !== 'function' || prefersReducedMotion()) {
      finish();
      return;
    }
    if (exitAnim.current) return;
    setClosing(true);
    const anim = menu.animate([{ opacity: 0, scale: '0.96' }], { duration: 110, easing: NfMotion.easeIn, fill: 'forwards' });
    exitAnim.current = anim;
    anim.finished.then(finish, () => {});
  }, []);

  function openMenu(preferLast = false) {
    exitAnim.current?.cancel();
    exitAnim.current = null;
    setClosing(false);
    const checkedIndex = items.findIndex(i => i.checked);
    setActive(checkedIndex >= 0 ? checkedIndex : preferLast ? items.length - 1 : 0);
    setTriggerWidth(triggerRef.current?.getBoundingClientRect().width ?? 0);
    setOpen(true);
  }

  const place = useCallback(() => {
    const trigger = triggerRef.current;
    const menu = menuRef.current;
    if (!trigger || !menu) return;
    const r = trigger.getBoundingClientRect();
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    const width = menu.offsetWidth;
    const height = menu.scrollHeight;
    const spaceBelow = vh - r.bottom - 12;
    const spaceAbove = r.top - 12;
    const below = spaceBelow >= Math.min(height, 260) || spaceBelow >= spaceAbove;
    const maxHeight = Math.max(140, below ? spaceBelow : spaceAbove);
    const shown = Math.min(height, maxHeight);
    const top = below ? r.bottom + 6 : r.top - 6 - shown;
    const rawLeft = align === 'end' ? r.right - width : r.left;
    const left = Math.min(Math.max(8, rawLeft), Math.max(8, vw - width - 8));
    setPos({ top, left, maxHeight, origin: `${align === 'end' ? 'right' : 'left'} ${below ? 'top' : 'bottom'}` });
  }, [align]);

  useLayoutEffect(() => {
    if (open) place();
  }, [open, place]);

  useEffect(() => {
    if (!open) return;
    const onPointerDown = (e: PointerEvent) => {
      const target = e.target as Node;
      if (menuRef.current?.contains(target) || triggerRef.current?.contains(target)) return;
      close(false);
    };
    const onScroll = (e: Event) => {
      if (menuRef.current?.contains(e.target as Node)) return;
      place();
    };
    const onResize = () => place();
    document.addEventListener('pointerdown', onPointerDown, true);
    window.addEventListener('scroll', onScroll, true);
    window.addEventListener('resize', onResize);
    return () => {
      document.removeEventListener('pointerdown', onPointerDown, true);
      window.removeEventListener('scroll', onScroll, true);
      window.removeEventListener('resize', onResize);
    };
  }, [open, close, place]);

  useEffect(() => {
    if (open && pos) itemRefs.current[active]?.focus({ preventScroll: false });
  }, [open, pos, active]);

  function onTriggerKeyDown(e: ReactKeyboardEvent) {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      openMenu(e.key === 'ArrowUp');
    }
  }

  function onMenuKeyDown(e: ReactKeyboardEvent) {
    const last = items.length - 1;
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActive(a => (a >= last ? 0 : a + 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActive(a => (a <= 0 ? last : a - 1));
    } else if (e.key === 'Home') {
      e.preventDefault();
      setActive(0);
    } else if (e.key === 'End') {
      e.preventDefault();
      setActive(last);
    } else if (e.key === 'Escape' || e.key === 'Tab') {
      e.preventDefault();
      close(true);
    }
  }

  let flatIndex = -1;

  return (
    <>
      <button
        ref={triggerRef}
        type="button"
        aria-label={ariaLabel}
        title={title}
        aria-haspopup="menu"
        aria-expanded={open && !closing}
        aria-controls={open ? menuId : undefined}
        onClick={() => (open && !closing ? close(false) : openMenu())}
        onKeyDown={onTriggerKeyDown}
        className={triggerClassName}
        style={triggerStyle}
      >
        {children}
      </button>
      {open &&
        createPortal(
          <div
            ref={menuRef}
            id={menuId}
            role="menu"
            aria-label={ariaLabel}
            onKeyDown={onMenuKeyDown}
            className="nf-menu"
            style={{
              top: pos?.top ?? 0,
              left: pos?.left ?? 0,
              minWidth: Math.max(minWidth, matchTriggerWidth ? triggerWidth : 0),
              maxHeight: pos?.maxHeight,
              transformOrigin: pos?.origin,
              visibility: pos ? 'visible' : 'hidden',
              pointerEvents: closing ? 'none' : undefined,
            }}
          >
            {sections.map((section, si) => (
              <div key={section.title ?? si} role="group" aria-label={section.title}>
                {si > 0 && <div role="separator" className="nf-menu-separator" />}
                {section.title && <div className="nf-menu-title">{section.title}</div>}
                {section.items.map(item => {
                  flatIndex += 1;
                  const index = flatIndex;
                  return (
                    <button
                      key={item.id}
                      ref={el => {
                        itemRefs.current[index] = el;
                      }}
                      type="button"
                      role={item.checked === undefined ? 'menuitem' : 'menuitemradio'}
                      aria-checked={item.checked}
                      tabIndex={index === active ? 0 : -1}
                      data-checked={item.checked}
                      onMouseEnter={() => setActive(index)}
                      onClick={() => {
                        close(true);
                        item.onSelect();
                      }}
                      className="nf-menu-item"
                    >
                      {item.icon && <span className="nf-menu-icon">{item.icon}</span>}
                      <span className="min-w-0 flex-1 truncate">{item.label}</span>
                      {item.checked !== undefined && (
                        <Check className="nf-menu-check h-4 w-4 shrink-0" strokeWidth={2.6} style={{ opacity: item.checked ? 1 : 0 }} />
                      )}
                    </button>
                  );
                })}
              </div>
            ))}
          </div>,
          document.body
        )}
    </>
  );
}

/* ── Select: compact trigger + anchored menu ─────────────────────────────────────── */

export interface SelectOption<T extends string> {
  value: T;
  label: string;
  icon?: ReactNode;
}

interface SelectProps<T extends string> {
  value: T;
  options: SelectOption<T>[];
  onChange: (value: T) => void;
  ariaLabel: string;
  icon?: ReactNode;
  size?: 'sm' | 'md' | 'lg';
  align?: 'start' | 'end';
  fullWidth?: boolean;
}

export function Select<T extends string>({
  value,
  options,
  onChange,
  ariaLabel,
  icon,
  size = 'md',
  align = 'start',
  fullWidth = false,
}: SelectProps<T>) {
  const current = options.find(o => o.value === value);
  return (
    <DropdownMenu
      ariaLabel={ariaLabel}
      align={align}
      matchTriggerWidth
      minWidth={size === 'sm' ? 160 : 200}
      triggerClassName={`nf-select nf-select-${size} ${fullWidth ? 'w-full' : ''}`}
      sections={[
        {
          items: options.map(o => ({
            id: o.value,
            label: o.label,
            icon: o.icon,
            checked: o.value === value,
            onSelect: () => onChange(o.value),
          })),
        },
      ]}
    >
      {icon ?? current?.icon}
      <span className={`min-w-0 truncate text-left ${fullWidth ? 'flex-1' : 'max-w-[180px]'}`}>{current?.label ?? '—'}</span>
      <ChevronDown className="nf-select-chevron h-4 w-4 shrink-0" />
    </DropdownMenu>
  );
}
