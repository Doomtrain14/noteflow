# NoteFlow API & Data Contract (PocketBase v0.23.4)

All three clients (**iOS**, **Android**, **Web**) communicate directly with the existing **PocketBase** REST + Realtime SSE API so existing production data in `pb_data/` works without migration.

## Base URL & Server Configuration
- **Web**: Defaults to same-origin (`/`) via Nginx proxy (`/api/` and `/api/realtime` → `pocketbase:8090`), with optional custom server override in login/settings.
- **iOS & Android**: Configurable server URL (persisted locally) with build-time default `NOTEFLOW_SERVER_URL`.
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
| `created` / `updated` | ISO timestamp | Managed by PocketBase |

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
| `created` / `updated` | ISO timestamp | Managed by PocketBase |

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
4. If a server record was modified more recently than a queued local update (`server.updated > queued.baseUpdatedAt`), the client preserves the local draft as a duplicate conflict copy (`"<Title> (Conflict Copy)"`) rather than silently overwriting either version.
