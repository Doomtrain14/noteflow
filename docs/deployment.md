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

## Mobile App Configuration (iOS & Android)

- **Server URL**: Configure `NOTEFLOW_SERVER_URL` as a GitHub Actions secret (or edit it at runtime via the interactive server pill on the Sign In screen or **Settings → Server & Offline Sync**).
- **Android APK**: Pushing to `main` triggers `.github/workflows/android.yml`, outputting `NoteFlow-<version>-debug.apk` (or `-release.apk` when `ANDROID_KEYSTORE_*` secrets are set).
- **iOS IPA**: Pushing to `main` triggers `.github/workflows/ios.yml`, running XCTests and outputting `NoteFlow-<version>-unsigned.ipa` ready for AltStore / SideStore / Sideloadly.

## Build Versioning

NoteFlow follows `major.minor.build` via the root `VERSION` file:
- Windows: `./scripts/bump-build.ps1`
- macOS / Linux: `./scripts/bump-build.sh`
