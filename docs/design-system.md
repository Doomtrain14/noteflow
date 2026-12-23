# NoteFlow Design System (Sanka Parity Spec)

NoteFlow shares the visual identity of **Sanka** across **iOS**, **Android**, and **Web** so every screen, card, accent, typography scale, and frosted glass tab bar feels unmistakably identical on all three platforms.

## 1. Color Tokens

### Light Theme — Gallery Daylight (Fresh-Install Default)
| Token | Hex / Value | Usage |
|---|---|---|
| `bgCanvas` | `#F6F7F9` | Screen canvas background |
| `bgSurface` | `#FFFFFF` | Cards, note tiles, sheets, editor surface |
| `bgChrome` | `#FFFFFF` | Navigation rail / top chrome |
| `bgElevated` | `#EEF0F5` | Search bars, chips, toolbar pills, secondary buttons |
| `ink` | `#0F131A` | Primary headings & note body text |
| `muted` | `#525B6B` | Timestamps, folder labels, metadata, inactive icons |
| `borderSubtle` | `rgba(15, 19, 26, 0.09)` | 1pt hairline borders & dividers |
| `borderStrong` | `rgba(15, 19, 26, 0.15)` | Interactive control outlines |

### Dark Theme — One Dark Pro
| Token | Hex / Value | Usage |
|---|---|---|
| `bgCanvas` | `#282C34` | Screen canvas background |
| `bgSurface` | `#2C313A` | Cards, note tiles, sheets, editor surface |
| `bgChrome` | `#21252B` | Navigation rail / chrome panels |
| `bgElevated` | `#323842` | Search bars, chips, toolbar pills, secondary buttons |
| `ink` | `#DCDFE4` | Primary headings & note body text |
| `muted` | `#ABB2BF` | Timestamps, folder labels, metadata, inactive icons |
| `borderSubtle` | `rgba(171, 178, 191, 0.16)` | 1pt hairline borders & dividers |
| `borderStrong` | `rgba(171, 178, 191, 0.26)` | Interactive control outlines |

### 9 Curated Accent Presets
| Name | Hex |
|---|---|
| Blue (default) | `#448AFF` |
| Cyan | `#0891B2` |
| Teal | `#0D9488` |
| Emerald | `#10B981` |
| Amber | `#F59E0B` |
| Orange | `#F97316` |
| Coral | `#F43F5E` |
| Red | `#EA4335` |
| Violet | `#7C3AED` |

### Note Card Tint Accents (`NoteColor`)
Subtle, high-contrast tints layered over `bgSurface` (`default`, `red`, `orange`, `yellow`, `green`, `teal`, `blue`, `purple`, `pink`) so note text always maintains WCAG AA+ readability in both light and dark modes.

## 2. Typography
- **Font Family**: Bundled `Outfit` variable font (`outfit_variable.ttf`) across iOS, Android, and Web; monospace fallback (`JetBrains Mono` / `SF Mono` / `ui-monospace`) for code blocks.
- **Scale**:
  - Screen Title: `28pt` Bold (`-0.5` tracking)
  - Note Title (Editor): `26pt` Bold (`-0.4` tracking)
  - Card Title: `16pt` SemiBold
  - Body / Note Copy: `15–16pt` Regular (`22pt` line height)
  - Metadata / Chips: `11.5–12.5pt` SemiBold
  - Tab Bar Labels: `10.5pt` Medium / SemiBold

## 3. Shape & Radius Scale
Corners are deliberately tight (Sanka's precise, tool-like feel). The same scale is shared by every platform:

| Token | Radius | Used for |
|---|---|---|
| `xs` | `4` | Tiny badges, clear-field buttons |
| `sm` | `6` | Chips, photo thumbnails, popover options, segmented thumb |
| `md` | `8` | Buttons, inputs, icon buttons, filter chips, tiles, keypad keys |
| `lg` | `10` | Cards, note tiles, tab indicator pill, banners |
| `xl` | `14` | Sheets/dialogs, floating editor toolbar, FAB, minimized tab pill |
| `bar` | `16` | Floating glass tab bar |

Where it lives: web `tailwind.config.js` (`rounded-xs…bar`) + `--r-*` CSS vars, Android `NfRadius` (`ui/components/Controls.kt`), iOS `NFRadius` (`Core/Theme/Controls.swift`).

## 4. Themed Controls (no system-styled widgets)
Every interactive control is drawn by NoteFlow itself so it looks identical everywhere and follows the active accent:

| Control | Web (`components/Controls.tsx`, `index.css`) | Android (`NfXxx` in `Controls.kt`) | iOS (`NFXxx` in `Controls.swift`) |
|---|---|---|---|
| Buttons (primary / secondary / danger / ghost) | `.nf-btn-*` | `NfButton` | `NFButtonStyle` |
| Icon button | `.nf-icon-btn` | `NfIconButton` | `NFIconButton` |
| Text field (focus ring in accent) | `.nf-input` | `NfTextField` | `NFTextField` |
| Switch (rounded-square track `42×24`, thumb `18`) | `Switch` | `NfSwitch` | `NFSwitchStyle` |
| Checkbox (radius `5`, spring check) | `Checkbox` | `NfCheckbox` | `NFCheckbox` |
| Segmented control (sliding thumb) | `Segmented` | `NfSegmented` | `NFSegmented` |
| Select / picker | `Select` (custom popover) | `NfSelectDialog` | `NFPickerSheet` |
| Chips, tiles, progress bar, empty states | `.nf-chip`, … | `NfChip`, `NfTile`, `NfProgressBar`, `NfEmptyState` | `NFChip`, `NFTile`, `NFProgressBar`, `NFEmptyState` |

All pressables use a short spring press-scale instead of the platform ripple/highlight. Wrong PINs shake the PIN dots on every platform.

## 5. Frosted Glass-Blur Tab Bar (Signature Sanka Chrome)
- **5 Tabs**: `Notes`, `Folders`, `Tags`, `Locked`, `Settings`
- **Phone layout (identical on iOS, Android and mobile web)**: a custom floating glass bar (`64` tall, radius `16`, `16` side margin) with:
  - a sliding active pill (`accent @ 14%`, radius `10`) that springs between tabs with a slight stretch,
  - an icon pop/bounce on the newly selected tab and a red badge on `Locked` while the vault hides notes,
  - **scroll-down minimize**: the bar scales down and cross-fades into a compact `50`-tall glass pill (active icon + label + chevron) and the FAB drops with it; scrolling up or tapping the pill restores it,
  - the bar slides away while a note is open in the editor.
- **Glass**: iOS 26+ Liquid Glass (`glassEffect(.regular.interactive())`) with `.ultraThinMaterial` + hairline + shadow before iOS 26; Android `dev.chrisbanes.haze` blur with vibrancy tint and sheen; web `backdrop-filter: blur(28px) saturate(155%)` with specular rim + sheen. Scroll-minimize on iOS requires iOS 18+ (`onScrollGeometryChange`); on iOS 17 the bar simply stays expanded.
- **Tablet & desktop**: a left rail (`84` wide) with the app logo, a primary `+` button and the same sliding indicator, next to a `360` note list and the live editor (iPad, Android tablets, web `>= 768px`).

## 6. App Icon
One layered master, `assets/icon/noteflow-icon-master.svg` (blue→indigo gradient, glass back sheet, folded-corner note with checklist rows, coral→amber flow stroke). Run `npm install` once at the repo root, then `npm run icons` to regenerate every platform asset (web favicons/PWA icons, iOS `AppIcon` + `AppLogo`, Android adaptive `mipmap-*` foreground/background + `noteflow_logo`).

## 7. Effortless Note-Taking UX
- **Floating Glass Quick-Add (`+`)**: Positioned bottom-right above the glass tab bar (phones) or top-right of the list header (tablet/desktop), plus `Ctrl/Cmd+N` shortcut. Tapping creates and opens a fresh note immediately with title/body focused.
- **Autosave & Sync Status Pill**: Subtle header pill (`Saved`, `Syncing…`, `Offline · N pending`) — zero manual Save button required.
- **Block & Markdown Quick-Format Bar**: Single scrollable row directly accessible while typing: `Heading`, `Bold`, `Italic`, `Checklist`, `Bullet`, `Code`, `Photo`, `File`, `Color`, `Pin`, `Lock`.
- **Interactive Checklists**: Tapping any checkbox immediately toggles state and persists via autosave (even in preview/list views).
- **Locked Vault**: Locked notes display only title + lock shield in general lists (body/tags/photos hidden) until unlocked via the user's 4/6-digit PIN or native biometrics (Face ID / Touch ID / BiometricPrompt).
