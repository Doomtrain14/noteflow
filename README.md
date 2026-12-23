# NoteFlow

Fast, private, cross-platform note taking for **iOS**, **Android**, and **Web**—built on PocketBase with a unified design system inspired by **Sanka**.

## Highlights

- **Identical Look & Feel Across iOS, Android & Web**: Shared **Gallery Daylight** (Light) and **One Dark Pro** (Dark) palettes, bundled **Outfit** variable typography, **9 accent presets**, a tight shared corner-radius scale, fully themed controls (buttons, fields, switches, checkboxes, segmented controls, pickers — no system-styled widgets), and Sanka's signature **frosted glass-blur floating tab bar** (iOS 26 Liquid Glass / `.ultraThinMaterial`, Android `dev.chrisbanes.haze`, Web `backdrop-filter`) with a springy sliding indicator and animated scroll-to-minimize on phones, plus a left navigation rail with split view on tablets & desktop.
- **Effortless Note Taking**: 1-tap Quick-Add (`+` / `Ctrl+N`), debounced autosave, scrollable Markdown & block toolbar, interactive checklists, bullet lists, code blocks, photo uploads, and general file attachments.
- **100% Compatible with Existing NoteFlow PocketBase Data**: Preserves `users`, `sections` (folders), `notes` (block JSON, tags, tints, pins, trash, public share links), `note_photos`, and salted SHA-256 `notes_pin` vault locking (plus Face ID / Touch ID on iOS and BiometricPrompt on Android).
- **Offline-First Cache & Sync Outbox**: Local persistence on every platform with coalesced offline operation queues and conflict-copy preservation.

## Repository Structure

```text
noteflow/
├── VERSION                   # Shared major.minor.build version
├── scripts/                  # Build bump scripts (bump-build.ps1 / bump-build.sh) & icon generator (npm run icons)
├── assets/                   # Master NoteFlow SVG icon (noteflow-icon-master.svg) & Outfit variable font
├── backend/                  # PocketBase v0.23.4 Docker setup, setup-pb.mjs & Nginx config
├── web/                      # Dedicated React + TypeScript + Vite SPA/PWA
├── android/                  # Native Kotlin + Jetpack Compose + Haze phone & tablet app
├── ios/                      # Native SwiftUI + XcodeGen iPhone & iPad app
├── docs/                     # Design System, API Contract & Deployment guide
└── .github/workflows/        # CI/CD for Backend, Web, Android APK & iOS IPA
```

## Quick Links

- [Design System & Glass Tab Spec](./docs/design-system.md)
- [PocketBase API & Offline Sync Contract](./docs/api-contract.md)
- [Server Upgrade & Mobile Build Guide](./docs/deployment.md)
