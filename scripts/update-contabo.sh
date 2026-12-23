#!/usr/bin/env bash
set -euo pipefail

APP_DIR="/opt/noteflow"
BACKUP_PATH="/opt/noteflow-backup-$(date +%F-%H%M%S).tar.gz"

echo "1/4 Backing up live PocketBase pb_data and .env to ${BACKUP_PATH}..."
sudo tar -czf "${BACKUP_PATH}" -C "${APP_DIR}" pb_data .env

echo "2/4 Switching git remote to Doomtrain14/noteflow (main) while keeping pb_data/ and .env untouched..."
cd "${APP_DIR}"
git remote set-url origin https://github.com/Doomtrain14/noteflow.git
git fetch origin main
git checkout -B main origin/main --force

echo "3/4 Building and restarting NoteFlow containers..."
docker compose up -d --build --remove-orphans

echo "4/4 Verifying running containers and PocketBase health..."
docker compose ps
curl -fsS http://127.0.0.1:3010/api/health && echo ""
echo "NoteFlow update complete! Backup saved at ${BACKUP_PATH}"
