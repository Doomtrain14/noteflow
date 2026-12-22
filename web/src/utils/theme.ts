import type { NoteColor } from '../types';

export interface AccentPreset {
  name: string;
  hex: string;
}

// Exact 9 curated accent presets from Sanka
export const ACCENT_PRESETS: AccentPreset[] = [
  { name: 'Blue', hex: '#448AFF' },
  { name: 'Cyan', hex: '#0891B2' },
  { name: 'Teal', hex: '#0D9488' },
  { name: 'Emerald', hex: '#10B981' },
  { name: 'Amber', hex: '#F59E0B' },
  { name: 'Orange', hex: '#F97316' },
  { name: 'Coral', hex: '#F43F5E' },
  { name: 'Red', hex: '#EA4335' },
  { name: 'Violet', hex: '#7C3AED' },
];

export const DEFAULT_ACCENT = '#448AFF';

export interface NoteTint {
  value: NoteColor;
  label: string;
  swatch: string;
  lightBg: string;
  lightBorder: string;
  darkBg: string;
  darkBorder: string;
}

export const NOTE_TINTS: NoteTint[] = [
  { value: 'default', label: 'Default', swatch: '#94A3B8', lightBg: '#FFFFFF', lightBorder: 'rgba(15, 19, 26, 0.09)', darkBg: '#2C313A', darkBorder: 'rgba(171, 178, 191, 0.16)' },
  { value: 'red', label: 'Red', swatch: '#EF4444', lightBg: '#FEF2F2', lightBorder: '#FECACA', darkBg: 'rgba(127, 29, 29, 0.32)', darkBorder: 'rgba(248, 113, 113, 0.28)' },
  { value: 'orange', label: 'Orange', swatch: '#F97316', lightBg: '#FFF7ED', lightBorder: '#FED7AA', darkBg: 'rgba(124, 45, 18, 0.32)', darkBorder: 'rgba(251, 146, 60, 0.28)' },
  { value: 'yellow', label: 'Yellow', swatch: '#EAB308', lightBg: '#FEFCE8', lightBorder: '#FEF08A', darkBg: 'rgba(113, 63, 18, 0.32)', darkBorder: 'rgba(250, 204, 21, 0.28)' },
  { value: 'green', label: 'Green', swatch: '#10B981', lightBg: '#ECFDF5', lightBorder: '#A7F3D0', darkBg: 'rgba(6, 78, 59, 0.32)', darkBorder: 'rgba(52, 211, 153, 0.28)' },
  { value: 'teal', label: 'Teal', swatch: '#0D9488', lightBg: '#F0FDFA', lightBorder: '#99F6E4', darkBg: 'rgba(19, 78, 74, 0.32)', darkBorder: 'rgba(45, 212, 191, 0.28)' },
  { value: 'blue', label: 'Blue', swatch: '#3B82F6', lightBg: '#EFF6FF', lightBorder: '#BFDBFE', darkBg: 'rgba(30, 58, 138, 0.32)', darkBorder: 'rgba(96, 165, 250, 0.28)' },
  { value: 'purple', label: 'Purple', swatch: '#8B5CF6', lightBg: '#F5F3FF', lightBorder: '#DDD6FE', darkBg: 'rgba(76, 29, 149, 0.32)', darkBorder: 'rgba(167, 139, 250, 0.28)' },
  { value: 'pink', label: 'Pink', swatch: '#EC4899', lightBg: '#FDF2F8', lightBorder: '#FBCFE8', darkBg: 'rgba(131, 24, 67, 0.32)', darkBorder: 'rgba(244, 114, 182, 0.28)' },
];

export function getNoteTintStyle(color: NoteColor, dark: boolean): { backgroundColor: string; borderColor: string } {
  const tint = NOTE_TINTS.find(t => t.value === color) ?? NOTE_TINTS[0];
  return {
    backgroundColor: dark ? tint.darkBg : tint.lightBg,
    borderColor: dark ? tint.darkBorder : tint.lightBorder,
  };
}
