# NoteFlow Deployment & Server Upgrade Guide

## Safe Upgrade on Existing `/opt/noteflow` Server (`contabo.internal` — Zero Data Loss)

Currently `/opt/noteflow` on Contabo has its `origin` pointed at the old Gitea repository (`https://git.doomtrain.org/doomtrain/noteflow.git`, branch `master`), with live database/photos in `/opt/noteflow/pb_data` and credentials in `/opt/noteflow/.env`.

The new repository keeps the exact same Docker project name (`noteflow`), container names (`noteflow-pb`, `noteflow-app`), port binding (`127.0.0.1:3010:80`), and `./pb_data:/pb/pb_data` volume mount so your reverse proxy (Pangolin/Traefik) and existing database work with zero config changes.

### First-Time Switch to the New Repo + Frontend
SSH into Contabo (`ssh -i ~/.ssh/id_ed25519 makuyet@contabo.internal`) and run:

```bash
# 1. Back up live PocketBase data + .env (pb_data is owned by root)
sudo tar -czf "/opt/noteflow-backup-$(date +%F-%H%M%S).tar.gz" -C /opt/noteflow pb_data .env

# 2. Point /opt/noteflow at the new GitHub repo and switch to main
#    (--force overwrites old tracked frontend files while leaving untracked pb_data/ and .env untouched;
#     never run git clean -fdx here)
cd /opt/noteflow
git remote set-url origin https://github.com/Doomtrain14/noteflow.git
git fetch origin main
git checkout -B main origin/main --force

# 3. Rebuild the new Sanka-styled Web SPA & restart containers
docker compose up -d --build --remove-orphans

# 4. Verify health
docker compose ps
curl -s http://127.0.0.1:3010/api/health
```

### Future Frontend / Backend Updates
Once `/opt/noteflow` is on `origin/main`, future updates only need:
```bash
cd /opt/noteflow
git pull origin main
docker compose up -d --build
```

### Note timestamps migration (v0.1.6)
The original NoteFlow schema stored no `created`/`updated` times, so "last updated" could not be shown or sorted correctly. The PocketBase image now ships `backend/pb_migrations/1799000000_note_timestamps.js`, which PocketBase applies automatically on start (`docker compose up -d --build`). It adds `created`/`updated` autodate fields to `notes` and `sections` and backfills existing rows with the migration time; from then on the server stamps every create/edit. It is additive only. Take the `pb_data` backup above first as usual.

## Mobile App Configuration (iOS & Android)

- **NoteFlow Cloud**: the default server is `https://notes.doomtrain.org`, compiled in as `NOTEFLOW_SERVER_URL` (Android `BuildConfig`, iOS `NoteFlowServerURL` Info.plist key; override with the `NOTEFLOW_SERVER_URL` GitHub Actions secret). The apps never display this URL — the sign-in screen and **Settings → Server & sync** show a dropdown with **NoteFlow Cloud** and **Use self-hosted**; choosing self-hosted reveals a URL field (`https://noteflow.example.com`) with a Connect/health check. The web app uses `VITE_CLOUD_URL` (same default).
- **Android APK**: Pushing to `main` or a `v*` tag runs `.github/workflows/android.yml`, which builds the signed, minified **release** APK `NoteFlow-<version>.apk` (package `com.noteflow.app`). It needs the `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD` secrets; tagged releases fail without them, other builds fall back to a debug APK (`com.noteflow.app.debug`). The upload key is kept outside the repository — every update must be signed with the same key or Android will refuse to install it over the existing app, so keep the keystore and its password backed up. To build a signed APK locally, set `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`, then run `./gradlew assembleRelease` in `android/`.
- **Updating the Android app**: each release APK installs over the previous one (same signing key, higher `versionCode` = major·1,000,000 + minor·1,000 + build), keeping notes and sign-in. Builds up to v0.1.6 were debug APKs with the separate package `com.noteflow.app.debug`; that app can't be upgraded in place. Uninstall it once (or keep it side by side) after installing the release app. The `NOTEFLOW_SERVER_URL` secret is optional — when it is unset or blank, builds fall back to the default cloud URL.
- **iOS IPA**: Pushing to `main` triggers `.github/workflows/ios.yml` on the GitHub-hosted `xcode-27` image (the job verifies Xcode 27 and the iOS 27 SDK), running XCTests and outputting `NoteFlow-<version>-unsigned.ipa` ready for AltStore / SideStore / Sideloadly. The deployment target stays iOS 17; Liquid Glass APIs are used on iOS 26+.
- **Releases**: pushing a `v*` tag runs `.github/workflows/release.yml` (backend, web, Android, iOS) and publishes the APK and IPA on a GitHub Release. Download them with `./scripts/download-latest-builds.ps1` or `gh release download vX.Y.Z --repo Doomtrain14/noteflow --pattern "*.apk" --pattern "*.ipa"`.

## Build Versioning

NoteFlow follows `major.minor.build` via the root `VERSION` file:
- Windows: `./scripts/bump-build.ps1`
- macOS / Linux: `./scripts/bump-build.sh`
