# NoteFlow

Fast, private, cross-platform note taking for **iOS**, **Android**, and **Web**—built on PocketBase with a unified design system inspired by **Sanka**.

## Highlights

- **Sanka Look & Feel on iOS, Android & Web**: Shared **Gallery Daylight** (Light) and **One Dark Pro** (Dark) palettes, bundled **Outfit** variable typography, **9 accent presets**, flat Sanka-style buttons, cards and controls, and Sanka's chrome per platform — the native **Liquid Glass** tab bar and toolbars on iOS (built with Xcode 27), Sanka's Haze glass floating tab bar on Android, and the same glass bar on the web — with scroll-to-minimize on phones and a navigation rail / split view on tablets & desktop.
- **Flexible Notes Views**: List, 2- and 3-column grids, and a Timeline, optionally grouped by folder, tag or month with collapsible groups; the header collapses to just *new · search · sort* while you scroll. Cards grow in with Piks' spring "bubble" reveal, and tabs, navigation, menus and controls animate throughout (respecting Reduce Motion).
- **Photo Viewer**: tap any photo in a note to open a full-screen viewer with swipe, pinch/double-tap zoom, swipe-down to close and a Piks-style film strip when the note has several photos.
- **NoteFlow Cloud or Self-Hosted**: sign in to NoteFlow Cloud out of the box, or pick "Use self-hosted" and point the apps at your own server.
- **Effortless Note Taking**: 1-tap Quick-Add (`+` / `Ctrl+N`), debounced autosave, scrollable Markdown & block toolbar, interactive checklists, bullet lists, code blocks, photo uploads, and general file attachments.
- **100% Compatible with Existing NoteFlow PocketBase Data**: Preserves `users`, `sections` (folders), `notes` (block JSON, tags, tints, pins, trash, public share links), `note_photos`, and salted SHA-256 `notes_pin` vault locking (plus Face ID / Touch ID on iOS and BiometricPrompt on Android).
- **Offline-First Cache & Sync Outbox**: Local persistence on every platform with coalesced offline operation queues and conflict-copy preservation.

## Repository Structure

```text
noteflow/
├── VERSION                   # Shared major.minor.build version
├── scripts/                  # Build bump scripts (bump-build.ps1 / bump-build.sh) & icon generator (npm run icons)
├── assets/                   # NoteFlow sunset icon (noteflow-sunset.svg) & Outfit variable font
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
