# NoteFlow API & Data Contract (PocketBase v0.23.4)

All three clients (**iOS**, **Android**, **Web**) communicate directly with the existing **PocketBase** REST + Realtime SSE API so existing production data in `pb_data/` works without migration.

## Base URL & Server Configuration
- **NoteFlow Cloud (default on every client)**: `https://notes.doomtrain.org` — a build-time constant (`NOTEFLOW_SERVER_URL` for iOS/Android, `VITE_CLOUD_URL` for web) that is never displayed in the UI; clients label it "NoteFlow Cloud".
- **Self-hosted**: chosen from the server dropdown on sign-in or in Settings; the user enters a URL (e.g. `https://noteflow.example.com`). Clients persist the mode (`cloud` / `custom`) and the custom URL separately. Legacy stored values (empty, `/`, the cloud URL, or the retired `https://noteflow.doomtrain.org`) resolve to cloud mode.
- **Web hosting**: the SPA is served by Nginx on the same origin as PocketBase (`/api/` and `/api/realtime` → `pocketbase:8090`).
- **Health check**: `GET /api/health` (`200 OK` verifies server reachability).

## Authentication
- **Login (email or username)**: `POST /api/collections/users/auth-with-password` with `{ "identity": "<email-or-username>", "password": "<password>" }`.
  - Username fallback if identity fails: `GET /api/collections/users/records?filter=(username='...')&perPage=1`, then re-attempt password auth with the returned `email`.
- **Register**: `POST /api/collections/users/records` with `{ username, email, password, passwordConfirm, emailVisibility: true }`, followed by `auth-with-password`.
- **Refresh**: `POST /api/collections/users/auth-refresh` with `Authorization: Bearer <token>`.
- **Auth Header**: `Authorization: Bearer <token>` on all authenticated requests.

## Collections & Fields

### `users` (`_pb_users_auth_`)
| Field | Type | Notes |
|---|---|---|
| `id` | string | User ID |
| `email` | string | Email (`emailVisibility: true`) |
| `username` | string | Unique username |
| `avatar` | file | Profile photo (`/api/files/_pb_users_auth_/{id}/{avatar}`) |
| `notes_pin` | string | Salted PIN hash: `"4:<sha256>"` or `"6:<sha256>"` where `<sha256> = SHA256("noteflow:" + userId + ":" + pin)` |
| `auto_relock` | bool | Auto-relock protected notes when leaving the app / vault |
| `image_compression` | string | `'none' \| '90' \| '80' \| '70'` |

### `sections` (Folders)
| Field | Type | Notes |
|---|---|---|
| `id` | string | Client-generated UUID (up to 50 chars) |
| `user` | relation | Owner user ID |
| `name` | string | Folder name |
| `created` / `updated` | autodate | Managed by PocketBase (added + backfilled by `backend/pb_migrations/1799000000_note_timestamps.js`) |

### `notes`
| Field | Type | Notes |
|---|---|---|
| `id` | string | Client-generated UUID |
| `user` | relation | Owner user ID |
| `title` | string | Note title |
| `blocks` | JSON array | Ordered array of `Block` objects (see below) |
| `tags` | JSON string[] | Tag names |
| `color` | string | `'default' \| 'red' \| 'orange' \| 'yellow' \| 'green' \| 'teal' \| 'blue' \| 'purple' \| 'pink'` |
| `is_pinned` | bool | Pinned to top |
| `locked` | bool | Protected by `users.notes_pin` + device biometrics |
| `section` | relation | Optional `sections` record ID (`""` or `null` when unfiled) |
| `deleted_at` | date \| null | Soft-delete timestamp (Trash auto-purged after 30 days) |
| `share_token` | string \| null | Public share link token |
| `share_can_edit` | bool | Whether share link allows edits |
| `created` / `updated` | autodate | Managed by PocketBase, formatted `YYYY-MM-DD HH:MM:SS.sssZ` (space separator). Clients parse it as a date (never compare as strings) and adopt the values returned by each create/update response |

### Block Schema (`notes.blocks`)
All clients read and write the exact same JSON shapes:
- **Text / Markdown**: `{ "id": "<uuid>", "type": "text", "content": "<markdown text>" }`
- **Checklist**: `{ "id": "<uuid>", "type": "checklist", "items": [{ "id": "<uuid>", "text": "...", "checked": false }] }`
- **Bullet List**: `{ "id": "<uuid>", "type": "bullet", "items": [{ "id": "<uuid>", "text": "..." }] }`
- **Code Block**: `{ "id": "<uuid>", "type": "code", "code": "...", "language": "typescript" }`
- **Photo**: `{ "id": "<uuid>", "type": "photo", "url": "/api/files/note_photos/{recordId}/{filename}", "storagePath": "{recordId}", "caption": "" }`
- **File Attachment** (additive): `{ "id": "<uuid>", "type": "file", "url": "/api/files/note_attachments/{recordId}/{filename}", "storagePath": "{recordId}", "filename": "doc.pdf", "mimeType": "application/pdf", "size": 12345 }`

### `note_photos` & `note_attachments`
- Upload photo: `POST /api/collections/note_photos/records` (`multipart/form-data`: `user`, `image`). Max 8 MB.
- Upload file attachment: `POST /api/collections/note_attachments/records` (`multipart/form-data`: `user`, `file`, `filename`, `mime_type`, `size`). Max 25 MB.
- File URL resolution: If stored `url` begins with `/`, prepend the active server base URL (`${serverUrl}${url}`).

## Offline Sync & Conflict Safety
1. All creates, updates, and deletes apply immediately to the local store (IndexedDB on Web, Room on Android, local JSON/SQLite store on iOS).
2. Failed network mutations are queued in an ordered outbox with per-record update coalescing (matching existing NoteFlow semantics).
3. On reconnect or manual refresh, pending operations flush first in FIFO order, then fresh `notes` and `sections` snapshots are fetched and merged.
4. If a server record was modified more recently than a queued local update (`server.updated > queued.baseUpdatedAt + 2 s`, compared as parsed dates), the client preserves the local draft as a duplicate conflict copy (`"<Title> (Conflict Copy)"`) rather than silently overwriting either version.
5. Only genuine connectivity failures (no network, DNS, timeout, refused/reset connections) put a client into offline mode. Cancelled requests (pull-to-refresh view updates, superseded debounced saves) are ignored, and HTTP error responses are reported as errors. While offline or while changes are queued, clients retry automatically with backoff (5 s → 60 s), when the app returns to the foreground, and when the OS reports connectivity.
