# NoteFlow Deployment & Server Upgrade Guide

## Safe Upgrade on Existing `/opt/noteflow` Server (Zero Data Loss)

The new repository preserves the exact PocketBase v0.23.4 runtime, Docker service names (`noteflow-pb`, `noteflow-app`), port binding (`127.0.0.1:3010:80`), `./pb_data` volume mount, and existing collections (`users`, `sections`, `notes`, `note_photos`).

1. **Back up live PocketBase data first**:
   ```bash
   sudo tar -czf /opt/noteflow-pb_data-backup-$(date +%F).tar.gz -C /opt/noteflow pb_data
   ```
2. **Pull or sync the new repo into `/opt/noteflow`** while keeping your existing `.env` and `pb_data/` directory untouched.
3. **Rebuild and restart containers**:
   ```bash
   cd /opt/noteflow
   docker compose up -d --build
   ```
   - `pocketbase` mounts `./pb_data:/pb/pb_data` untouched.
   - `init` runs `backend/setup-pb.mjs` which idempotently verifies existing collections and adds `note_attachments` without modifying existing notes or user PINs.
   - `app` serves the new Sanka-styled NoteFlow Web SPA behind Nginx and proxies `/api/` and `/api/realtime` to PocketBase.

## Mobile App Configuration (iOS & Android)

- **Server URL**: Configure `NOTEFLOW_SERVER_URL` as a GitHub Actions secret (or edit it at runtime via the interactive server pill on the Sign In screen or **Settings → Server & Offline Sync**).
- **Android APK**: Pushing to `main` triggers `.github/workflows/android.yml`, outputting `NoteFlow-<version>-debug.apk` (or `-release.apk` when `ANDROID_KEYSTORE_*` secrets are set).
- **iOS IPA**: Pushing to `main` triggers `.github/workflows/ios.yml`, running XCTests and outputting `NoteFlow-<version>-unsigned.ipa` ready for AltStore / SideStore / Sideloadly.

## Build Versioning

NoteFlow follows `major.minor.build` via the root `VERSION` file:
- Windows: `./scripts/bump-build.ps1`
- macOS / Linux: `./scripts/bump-build.sh`
