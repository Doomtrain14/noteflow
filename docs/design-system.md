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
  - Screen Title: `26pt` Bold (`-0.5` tracking)
  - Note Title (Editor): `22pt` Bold (`-0.4` tracking)
  - Card Title: `15.5pt` SemiBold
  - Body / Note Copy: `15pt` Regular (`22pt` line height)
  - Metadata / Chips: `12.5pt` Medium
  - Tab Bar Labels: `10.5pt` Medium / SemiBold

## 3. Frosted Glass-Blur Tab Bar (Signature Sanka Chrome)
- **5 Tabs**: `Notes`, `Folders`, `Tags`, `Locked`, `Settings`
- **Phone Layout**:
  - **iOS**: Native SwiftUI `TabView` with iOS 26 Liquid Glass (`glassEffect(.regular)` + `tabBarMinimizeBehavior(.onScrollDown)`) and `.ultraThinMaterial` + hairline + shadow pre-iOS 26.
  - **Android**: Custom `FloatingNavBar` (`30dp` corner radius, `64dp` height, `16dp` horizontal margin, `10dp` bottom margin above nav bar inset) backed by `dev.chrisbanes.haze:haze` (`30dp` blur radius, saturation vibrancy tint, specular rim gradient, top lens sheen), animated sliding active pill (`accent @ 15%`), and scroll-down minimize to a `50dp` circular pill (`activeIcon` + `label` + expand chevron) that restores on scroll-up or tap.
  - **Web (Mobile `< 768px`)**: Identical floating glass pill (`border-radius: 30px`, `height: 64px`, `backdrop-filter: blur(28px) saturate(155%)`, specular rim, top sheen, animated sliding active indicator, and scroll-down minimize to compact pill).
- **Tablet & Desktop Layout**:
  - **iPad (`horizontalSizeClass == .regular`)**: `NavigationSplitView` sidebar + master note list + live note editor detail pane.
  - **Android Tablet (`WindowWidthSizeClass != Compact`)**: Persistent left `NavigationRail` (`bgChrome`) + split list/editor pane.
  - **Web (`>= 768px`)**: Persistent glass-accented left navigation rail (`76px` or `220px` collapsible) + note list column (`340px`) + full-height live editor pane.

## 4. Effortless Note-Taking UX
- **Floating Glass Quick-Add (`+`)**: Positioned bottom-right above the glass tab bar (phones) or top-right of the list header (tablet/desktop), plus `Ctrl/Cmd+N` shortcut. Tapping creates and opens a fresh note immediately with title/body focused.
- **Autosave & Sync Status Pill**: Subtle header pill (`Saved`, `Syncing…`, `Offline · N pending`) — zero manual Save button required.
- **Block & Markdown Quick-Format Bar**: Single scrollable row directly accessible while typing: `Heading`, `Bold`, `Italic`, `Checklist`, `Bullet`, `Code`, `Photo`, `File`, `Color`, `Pin`, `Lock`.
- **Interactive Checklists**: Tapping any checkbox immediately toggles state and persists via autosave (even in preview/list views).
- **Locked Vault**: Locked notes display only title + lock shield in general lists (body/tags/photos hidden) until unlocked via the user's 4/6-digit PIN or native biometrics (Face ID / Touch ID / BiometricPrompt).
