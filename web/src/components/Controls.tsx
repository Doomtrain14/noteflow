import { useEffect, useId, useRef, useState, type ReactNode } from 'react';
import { Check, ChevronDown } from 'lucide-react';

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
      className="nf-switch disabled:opacity-50"
    >
      <span className="nf-switch-thumb" />
    </button>
  );
  if (!label) return control;
  return (
    <div className="flex items-center justify-between gap-4">
      <label htmlFor={id} className="min-w-0 cursor-pointer">
        <span className="block text-[13.5px] font-medium text-ink">{label}</span>
        {description && <span className="block text-xs text-muted">{description}</span>}
      </label>
      {control}
    </div>
  );
}

interface CheckboxProps {
  checked: boolean;
  onToggle: () => void;
  ariaLabel: string;
  size?: number;
}

export function Checkbox({ checked, onToggle, ariaLabel, size = 20 }: CheckboxProps) {
  return (
    <button
      type="button"
      role="checkbox"
      aria-checked={checked}
      aria-label={ariaLabel}
      data-checked={checked}
      onClick={onToggle}
      className="nf-checkbox"
      style={{ width: size, height: size }}
    >
      <Check style={{ width: size * 0.7, height: size * 0.7 }} strokeWidth={3.2} />
    </button>
  );
}

export interface SegmentOption<T extends string> {
  value: T;
  label: string;
  icon?: ReactNode;
}

interface SegmentedProps<T extends string> {
  value: T;
  options: SegmentOption<T>[];
  onChange: (value: T) => void;
  ariaLabel: string;
  className?: string;
}

export function Segmented<T extends string>({ value, options, onChange, ariaLabel, className = '' }: SegmentedProps<T>) {
  const index = Math.max(0, options.findIndex(o => o.value === value));
  return (
    <div role="radiogroup" aria-label={ariaLabel} className={`nf-segmented ${className}`}>
      <span
        aria-hidden="true"
        className="nf-segmented-thumb"
        style={{
          width: `calc((100% - 6px) / ${options.length})`,
          transform: `translateX(${index * 100}%)`,
        }}
      />
      {options.map(o => (
        <button
          key={o.value}
          type="button"
          role="radio"
          aria-checked={o.value === value}
          data-active={o.value === value}
          onClick={() => onChange(o.value)}
        >
          {o.icon}
          <span className="truncate">{o.label}</span>
        </button>
      ))}
    </div>
  );
}

export interface SelectOption<T extends string> {
  value: T;
  label: string;
}

interface SelectProps<T extends string> {
  value: T;
  options: SelectOption<T>[];
  onChange: (value: T) => void;
  ariaLabel: string;
  icon?: ReactNode;
  size?: 'sm' | 'md';
  align?: 'left' | 'right';
}

export function Select<T extends string>({
  value,
  options,
  onChange,
  ariaLabel,
  icon,
  size = 'md',
  align = 'left',
}: SelectProps<T>) {
  const [open, setOpen] = useState(false);
  const [highlight, setHighlight] = useState(0);
  const rootRef = useRef<HTMLDivElement>(null);
  const current = options.find(o => o.value === value);

  useEffect(() => {
    if (!open) return;
    setHighlight(Math.max(0, options.findIndex(o => o.value === value)));
    const onDown = (e: MouseEvent) => {
      if (!rootRef.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
      if (e.key === 'ArrowDown') {
        e.preventDefault();
        setHighlight(h => Math.min(options.length - 1, h + 1));
      }
      if (e.key === 'ArrowUp') {
        e.preventDefault();
        setHighlight(h => Math.max(0, h - 1));
      }
      if (e.key === 'Enter') {
        e.preventDefault();
        setHighlight(h => {
          const opt = options[h];
          if (opt) onChange(opt.value);
          return h;
        });
        setOpen(false);
      }
    };
    document.addEventListener('mousedown', onDown);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', onDown);
      document.removeEventListener('keydown', onKey);
    };
  }, [open, options, value, onChange]);

  const sizing = size === 'sm' ? 'h-7 px-2 text-xs gap-1' : 'h-8 px-2.5 text-[12.5px] gap-1.5';

  return (
    <div ref={rootRef} className="relative inline-flex">
      <button
        type="button"
        aria-label={ariaLabel}
        aria-haspopup="listbox"
        aria-expanded={open}
        onClick={() => setOpen(o => !o)}
        className={`inline-flex items-center rounded-sm bg-elevated font-semibold text-ink transition-colors hover:brightness-95 ${sizing}`}
        style={{ border: '1px solid var(--border-subtle)' }}
      >
        {icon}
        <span className="max-w-[160px] truncate">{current?.label ?? '—'}</span>
        <ChevronDown
          className="h-3.5 w-3.5 text-muted transition-transform duration-200"
          style={{ transform: open ? 'rotate(180deg)' : 'none' }}
        />
      </button>
      {open && (
        <div
          role="listbox"
          aria-label={ariaLabel}
          className={`nf-popover top-[calc(100%+6px)] ${align === 'right' ? 'right-0' : 'left-0'}`}
          style={{ transformOrigin: align === 'right' ? 'top right' : 'top left' }}
        >
          {options.map((o, i) => (
            <button
              key={o.value}
              type="button"
              role="option"
              aria-selected={o.value === value}
              data-selected={o.value === value}
              data-highlighted={i === highlight}
              onMouseEnter={() => setHighlight(i)}
              onClick={() => {
                onChange(o.value);
                setOpen(false);
              }}
              className="nf-popover-option"
            >
              <span className="truncate">{o.label}</span>
              {o.value === value && <Check className="h-3.5 w-3.5" strokeWidth={2.6} />}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
