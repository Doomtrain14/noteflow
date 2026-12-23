# NoteFlow Design System (Sanka Parity Spec)

NoteFlow shares the visual identity of **Sanka** across **iOS**, **Android**, and **Web**: the same palettes, accents, typography, card language and flat Sanka-style controls. Each platform uses Sanka's chrome for it — native **Liquid Glass** on iOS, Sanka's Haze glass floating bar on Android, and the same glass bar on the web.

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

## 3. Shapes
| Element | Radius |
|---|---|
| Buttons (primary / secondary / danger), inputs | `10` |
| Cards, note tiles, dialogs content | `12` |
| Chips, filter chips | `8` |
| Header [+] new-note button | `12` |
| Floating glass tab bar (Android / web) | `30` |
| Tab indicator pill (Android / web) | `22` |
| Minimized tab pill, badges | full (circle / capsule) |

Material shape scale on Android (`NoteFlowTheme.kt`) stays 4 / 6 / 8 / 10 / 14 like Sanka; web keeps the matching `rounded-*` Tailwind tokens.

## 4. Controls (Sanka style, no gradients)
NoteFlow uses the same control language as Sanka: flat, solid, quiet.

| Control | iOS | Android | Web |
|---|---|---|---|
| Primary button | Sanka primary style: solid accent, white text, 44 tall, radius 10, press-scale | `SankaPrimaryButton` (Material `Button`, solid primary) | `.nf-btn-primary` (solid accent) |
| Secondary / danger button | Sanka secondary: elevated fill + 1 px outline (red text for danger) | `SankaSecondaryButton` (`OutlinedButton`, surface-variant fill) | `.nf-btn-secondary` / `.nf-btn-danger` |
| Toggle | Native `Toggle` tinted with the accent (Liquid Glass on iOS 26+) | Material 3 `Switch` | Material-3-style switch (52×32 track, 16→24 px thumb) |
| Dropdown | Native `Menu` | Material 3 `DropdownMenu` anchored to its trigger | Anchored popover menu (radius 12, checkmark on selected) |
| Segmented choice | Native segmented `Picker` | `FilterChip` row | Filter-chip row |
| Text field | Rounded field (radius 12) with separator stroke | `OutlinedTextField` | Input radius 10, accent focus ring |
| Checklist checkbox | SF Symbols `checkmark.square.fill` / `square` | Material 3 `Checkbox` | Material-style checkbox |
| Cards | `SankaCard` look (radius 12, hairline, soft 6 % shadow) | `SankaCard` (radius 12, hairline, no shadow) | `.nf-card` (radius 12, hairline) |
| Messages | Capsule banner (accent / red) | Material `Snackbar` (radius 14, inverse surface) | Toast |

## 5. Navigation chrome
- **5 tabs**: `Notes`, `Folders`, `Tags`, `Locked`, `Settings`.
- **iOS**: the native `TabView` — real **Liquid Glass** tab bar on iOS 26+ with `tabBarMinimizeBehavior(.onScrollDown)` — and per-tab `NavigationStack`s; the editor is pushed with the native glass navigation bar, and its floating format bar uses `GlassEffectContainer` + `glassEffect(.regular.interactive())`. iPad uses `NavigationSplitView` (sidebar · note list · editor). Built with Xcode 27 / iOS 27 SDK (deployment target iOS 17 with `.ultraThinMaterial` fallbacks).
- **Android**: Sanka's floating glass bar (`FloatingNavBar.kt` + `Glass.kt`): 64 dp tall, radius 30, 16 dp side margin, `dev.chrisbanes.haze` blur with vibrancy tint, sheen and specular rim, a sliding `accent @ 15 %` indicator (radius 22), bouncy icon scale and pill badges. Scrolling down minimizes it into a circular 50 dp pill (active icon + label + chevron); scrolling up or tapping restores it. Tablets use the Material 3 `NavigationRail` with a new-note button in its header.
- **Web**: the same Sanka bar on phones (`backdrop-filter: blur(28px) saturate(155%)`, same radii and minimize animation) and a Material-style navigation rail on tablet/desktop (`>= 768px`).

## 6. Notes list
- **Layouts** (header menu, persisted per device): `List`, `Grid · 2 columns`, `Grid · 3 columns` (staggered compact cards with photo covers) and `Timeline` (a vertical rail with colored nodes, date/time captions and automatic day separators).
- **Group by**: `No grouping`, `Folder` (alphabetical, Unfiled last), `Tag` (a note appears under each of its tags, Untagged last) or `Month` (by last update, newest first). Group headers show a count and collapse/expand with an animation. Within a group: pinned first, then the active sort.
- **Collapsing header**: title row and quick-filter chips collapse with a spring as you scroll into the list, leaving only **[+] new note · search · sort**; scrolling back or reaching the top expands them again. The [+] replaced the phone FAB. On wide screens the list pane widens for grids (Grid · 2 = 480, Grid · 3 = 600).
- **Last updated**: every card shows the server's `updated` time as a relative label (`Just now`, `5m ago`, `3h ago`, `2d ago`, `Dec 3`).

## 7. Sign-in
- Server dropdown: **NoteFlow Cloud** (default; the cloud URL is never shown) or **Use self-hosted** (reveals a URL field, placeholder `https://noteflow.example.com`, with a Connect health check).
- Animated background: slow aurora blobs (accent blue, teal, coral) and drifting note-card silhouettes; the logo floats gently. Static when Reduce Motion / `prefers-reduced-motion` is on.

## 8. App Icon
A warm amber-to-orange sunset gradient (`#FBBF24` → `#F97316`) rounded tile (`rx="112"` on `512×512`) holding an italic slanted wavy **N** that ends in a fountain-pen nib with a crisp cut-out slit, breather hole, and collar gap.

Source: `assets/icon/noteflow-sunset.svg`. Run `npm install` once at the repo root, then `npm run icons` to regenerate every asset: web favicon/PWA icons and `noteflow-icon.svg`, iOS `AppIcon` (light full-bleed sunset, dark sunset-gradient glyph on transparent, tinted monochrome) + `AppLogo`, Android adaptive `mipmap-*` sunset background + white nib-N foreground + monochrome (themed icons) + `noteflow_logo`.

## 9. Motion
One shared vocabulary on every platform: `quick` 150 ms ease-out (colour/opacity), `standard` 220–260 ms (enter/exit), springs `snappy` (response 0.28 / damping 0.82) and `bouncy` (0.38 / 0.64). Everything falls back to the end state when Reduce Motion / `prefers-reduced-motion` / Android "Remove animations" is on.
- **Card reveal** (ported from Piks' photo grid "bubble-grow"): cards grow from 0.62 → 1 with the bouncy spring while fading in over 220 ms, staggered 24 ms per card for the first 15. Items revealed during a fling use a fast variant (0.86 → 1, 120 ms fade). It plays on first load, tab switches, and layout/grouping/sort/filter/search changes, but not on sync refreshes or when returning from the editor. Deleted cards shrink to 0.42 and fade out, then the list closes the gap.
- **Tabs & navigation**: incoming tab content slides 24 pt from the direction of the tapped tab and fades in; the editor pushes/pops with a slide + fade (native push on iOS); the two-pane editor cross-fades.
- **Controls**: press feedback (scale 0.96–0.97 + dim) on buttons, chips, cards and tab items; checklist checkboxes pop and the text strikes through; menus scale from their anchor, dialogs scale 0.94 → 1 over a fading scrim, sheets and banners slide in.

## 10. Photo viewer
Tapping a photo in a note opens a full-screen viewer (ported from Piks' lightbox) with every photo in the note, in order. You can swipe between photos, pinch to zoom 1–4×, double-tap to toggle 2.5×, single-tap to hide the chrome, and swipe down to dismiss; the backdrop fades and the photo shrinks to 0.86 as you drag. The top bar has a glass close button and a `2 / 4` counter, and captions sit above the **film strip**. The film strip is a frosted `#14161B` capsule (radius 14) of thumbnails; the active tile grows from 38×40 to 50×44 with an accent border and stays centred. With a single photo there is no counter or film strip.

## 11. Effortless Note-Taking UX
- **Quick-add**: the [+] in the notes header (phones) or the rail (tablet/desktop), plus `Ctrl/Cmd+N` on web. It creates and opens a fresh note immediately.
- **Autosave & sync status**: a subtle header chip (`Saved`, `Saving…`, `Offline · N`) — no Save button. Offline mode only follows real connectivity loss and recovers automatically.
- **Inline blocks & Markdown format bar**: text blocks size tightly to their content with no forced empty box; inserting a `Checklist`, `Bullet`, `Code`, `Photo`, or `File` splits the active text block right at the cursor so elements sit naturally inline with text above, between, and below. Tap-to-write slots sit between adjacent elements, and a dedicated **Hide Keyboard** button is pinned on the right edge of the format bar.
- **Keyboard hygiene & safety**: tapping non-input areas or scrolling the notes list after Search dismisses the keyboard automatically; destructive deletes (notes, folders, media/non-empty blocks, emptying Trash) and Sign out always prompt with a themed confirmation dialog.
- **Interactive checklists** with progress, and a **Locked vault**: locked notes show only their title until unlocked with the 4/6-digit PIN or biometrics (Face ID / Touch ID / BiometricPrompt).
