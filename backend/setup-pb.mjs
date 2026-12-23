#!/usr/bin/env node
// Creates or patches NoteFlow collections in PocketBase without losing existing data.
// Usage: node setup-pb.mjs <admin-email> <admin-password>

const BASE = process.env.PB_URL || 'http://localhost:8090';
const [, , argEmail, argPassword] = process.argv;
const email = argEmail || process.env.PB_ADMIN_EMAIL;
const password = argPassword || process.env.PB_ADMIN_PASSWORD;

export const USER_RULES = {
  listRule: '@request.auth.id = user',
  viewRule: '@request.auth.id = user',
  createRule: '@request.auth.id != ""',
  updateRule: '@request.auth.id = user',
  deleteRule: '@request.auth.id = user',
};

export const NOTES_RULES = {
  listRule: '@request.auth.id = user || (share_token != "" && share_token != null)',
  viewRule: '@request.auth.id = user || (share_token != "" && share_token != null)',
  createRule: '@request.auth.id != ""',
  updateRule:
    '@request.auth.id = user || (share_can_edit = true && share_token != "" && @request.body.share_token = share_token)',
  deleteRule: '@request.auth.id = user',
};

export const UUID_ID_COLLECTIONS = ['notes', 'sections', 'note_photos', 'note_attachments'];

/** Server-managed timestamps (also backfilled for existing data by pb_migrations/1799000000_note_timestamps.js). */
export const TIMESTAMP_FIELDS = [
  { name: 'created', type: 'autodate', onCreate: true, onUpdate: false },
  { name: 'updated', type: 'autodate', onCreate: true, onUpdate: true },
];

async function ensureUserField(base, usersId, headers, usersCol, fieldSpec) {
  const existing = usersCol.fields ?? [];
  if (existing.some(f => f.name === fieldSpec.name)) {
    console.log(`✓ ${fieldSpec.name} field already exists on users collection`);
    return usersCol;
  }
  const res = await fetch(`${base}/api/collections/${usersId}`, {
    method: 'PATCH',
    headers,
    body: JSON.stringify({ fields: [...existing, fieldSpec] }),
  });
  if (res.ok) {
    console.log(`✓ Added ${fieldSpec.name} field to users collection`);
    return fetch(`${base}/api/collections/${usersId}`, { headers }).then(r => r.json()).catch(() => usersCol);
  }
  console.warn(`⚠ Could not add ${fieldSpec.name} field:`, JSON.stringify(await res.json().catch(() => ({}))));
  return usersCol;
}

export async function runSetup(base = BASE, adminEmail = email, adminPassword = password) {
  if (!adminEmail || !adminPassword) {
    console.error('Usage: node setup-pb.mjs <admin-email> <admin-password>');
    console.error('       or set PB_ADMIN_EMAIL and PB_ADMIN_PASSWORD in .env');
    process.exit(1);
  }

  // 1. Authenticate as superuser
  const authRes = await fetch(`${base}/api/collections/_superusers/auth-with-password`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ identity: adminEmail, password: adminPassword }),
  });
  if (!authRes.ok) {
    const err = await authRes.json().catch(() => ({}));
    throw new Error(`Auth failed: ${JSON.stringify(err)}`);
  }
  const { token } = await authRes.json();
  const headers = { 'Content-Type': 'application/json', Authorization: token };
  console.log('✓ Authenticated');

  // 2. List existing collections
  const listRes = await fetch(`${base}/api/collections?perPage=200`, { headers });
  const { items } = await listRes.json();
  const byName = Object.fromEntries(items.map(c => [c.name, c]));
  const usersId = byName['users']?.id ?? '_pb_users_auth_';

  // 3. Ensure custom fields on users collection (additive only)
  let usersCol = await fetch(`${base}/api/collections/${usersId}`, { headers })
    .then(r => r.json())
    .catch(() => ({}));

  usersCol = await ensureUserField(base, usersId, headers, usersCol, {
    name: 'username',
    type: 'text',
    required: false,
    min: 0,
    max: 150,
    pattern: '',
    autogeneratePattern: '',
    presentable: true,
    hidden: false,
  });
  usersCol = await ensureUserField(base, usersId, headers, usersCol, {
    name: 'notes_pin',
    type: 'text',
    required: false,
    hidden: false,
  });
  usersCol = await ensureUserField(base, usersId, headers, usersCol, {
    name: 'auto_relock',
    type: 'bool',
    required: false,
    hidden: false,
  });
  usersCol = await ensureUserField(base, usersId, headers, usersCol, {
    name: 'image_compression',
    type: 'text',
    required: false,
    hidden: false,
  });

  // 4. Partial unique index on username
  const existingIndexes = usersCol.indexes ?? [];
  const hasUsernameIndex = existingIndexes.some(idx => typeof idx === 'string' && idx.includes('username'));
  if (!hasUsernameIndex) {
    const addIndexRes = await fetch(`${base}/api/collections/${usersId}`, {
      method: 'PATCH',
      headers,
      body: JSON.stringify({
        indexes: [
          ...existingIndexes,
          "CREATE UNIQUE INDEX `__pb_users_auth__username_idx` ON `users` (`username`) WHERE `username` != ''",
        ],
      }),
    });
    if (addIndexRes.ok) {
      console.log('✓ Added unique index on username');
      usersCol = await fetch(`${base}/api/collections/${usersId}`, { headers })
        .then(r => r.json())
        .catch(() => usersCol);
    } else {
      console.warn('⚠ Could not add username index:', JSON.stringify(await addIndexRes.json().catch(() => ({}))));
    }
  } else {
    console.log('✓ username unique index already exists');
  }

  // 5. Enable username+email auth
  const currentPA = usersCol.passwordAuth || {};
  const mergedPA = {
    ...currentPA,
    enabled: true,
    identityFields: [...new Set([...(currentPA.identityFields || ['email']), 'username'])],
  };
  const usersAuthRes = await fetch(`${base}/api/collections/${usersId}`, {
    method: 'PATCH',
    headers,
    body: JSON.stringify({ passwordAuth: mergedPA }),
  });
  console.log(usersAuthRes.ok ? '✓ Enabled username+email auth on users collection' : '⚠ Could not enable username auth');

  // 6. Open users listRule + viewRule for username lookup and shared notes
  const listRuleRes = await fetch(`${base}/api/collections/${usersId}`, {
    method: 'PATCH',
    headers,
    body: JSON.stringify({ listRule: '', viewRule: '' }),
  });
  console.log(listRuleRes.ok ? '✓ Set users listRule+viewRule to public' : '⚠ Could not open users rules');

  // 7. Ensure emailVisibility=true for existing users
  const existingUsersRes = await fetch(`${base}/api/collections/${usersId}/records?perPage=500`, { headers });
  const existingUsers = await existingUsersRes.json().catch(() => ({ items: [] }));
  const allUsers = existingUsers.items || [];
  await Promise.all(
    allUsers.map(u =>
      fetch(`${base}/api/collections/${usersId}/records/${u.id}`, {
        method: 'PATCH',
        headers,
        body: JSON.stringify({ emailVisibility: true }),
      })
    )
  );
  console.log(`✓ Set emailVisibility=true for ${allUsers.length} user(s)`);

  // 8. Upsert sections (Folders)
  let sectionsId;
  if (byName['sections']) {
    sectionsId = byName['sections'].id;
    const sectionsFresh = await fetch(`${base}/api/collections/${sectionsId}`, { headers }).then(r => r.json());
    const sectionFields = sectionsFresh.fields ?? [];
    const missingStamps = TIMESTAMP_FIELDS.filter(t => !sectionFields.some(f => f.name === t.name));
    const res = await fetch(`${base}/api/collections/${sectionsId}`, {
      method: 'PATCH',
      headers,
      body: JSON.stringify(missingStamps.length > 0 ? { ...USER_RULES, fields: [...sectionFields, ...missingStamps] } : USER_RULES),
    });
    if (!res.ok) throw new Error(`sections patch: ${JSON.stringify(await res.json())}`);
    console.log(`✓ Patched sections collection rules${missingStamps.length > 0 ? ' and timestamps' : ''}`);
  } else {
    const res = await fetch(`${base}/api/collections`, {
      method: 'POST',
      headers,
      body: JSON.stringify({
        name: 'sections',
        type: 'base',
        fields: [
          { name: 'user', type: 'relation', required: true, collectionId: usersId, cascadeDelete: true, maxSelect: 1 },
          { name: 'name', type: 'text', required: true },
          ...TIMESTAMP_FIELDS,
        ],
        ...USER_RULES,
      }),
    });
    if (!res.ok) throw new Error(`sections create: ${JSON.stringify(await res.json())}`);
    const created = await res.json();
    sectionsId = created.id;
    console.log('✓ Created sections collection');
  }

  // 9. Upsert notes
  if (byName['notes']) {
    const notesId = byName['notes'].id;
    const notesColFresh = await fetch(`${base}/api/collections/${notesId}`, { headers }).then(r => r.json());
    const existingFields = notesColFresh.fields ?? [];
    const fieldsToAdd = [];
    if (!existingFields.some(f => f.name === 'section')) {
      fieldsToAdd.push({
        name: 'section',
        type: 'relation',
        required: false,
        collectionId: sectionsId,
        cascadeDelete: false,
        maxSelect: 1,
      });
    }
    if (!existingFields.some(f => f.name === 'locked')) {
      fieldsToAdd.push({ name: 'locked', type: 'bool', required: false });
    }
    if (!existingFields.some(f => f.name === 'deleted_at')) {
      fieldsToAdd.push({ name: 'deleted_at', type: 'date', required: false });
    }
    if (!existingFields.some(f => f.name === 'share_token')) {
      fieldsToAdd.push({ name: 'share_token', type: 'text', required: false });
    }
    if (!existingFields.some(f => f.name === 'share_can_edit')) {
      fieldsToAdd.push({ name: 'share_can_edit', type: 'bool', required: false });
    }
    for (const field of TIMESTAMP_FIELDS) {
      if (!existingFields.some(f => f.name === field.name)) fieldsToAdd.push(field);
    }

    if (fieldsToAdd.length > 0) {
      const fieldRes = await fetch(`${base}/api/collections/${notesId}`, {
        method: 'PATCH',
        headers,
        body: JSON.stringify({ fields: [...existingFields, ...fieldsToAdd] }),
      });
      if (!fieldRes.ok) throw new Error(`notes add fields: ${JSON.stringify(await fieldRes.json())}`);
      console.log(`✓ Added fields to notes: ${fieldsToAdd.map(f => f.name).join(', ')}`);
    } else {
      console.log('✓ notes fields already up to date');
    }

    const ruleRes = await fetch(`${base}/api/collections/${notesId}`, {
      method: 'PATCH',
      headers,
      body: JSON.stringify(NOTES_RULES),
    });
    if (!ruleRes.ok) throw new Error(`notes patch rules: ${JSON.stringify(await ruleRes.json())}`);
    console.log('✓ Patched notes collection rules');
  } else {
    const res = await fetch(`${base}/api/collections`, {
      method: 'POST',
      headers,
      body: JSON.stringify({
        name: 'notes',
        type: 'base',
        fields: [
          { name: 'user', type: 'relation', required: true, collectionId: usersId, cascadeDelete: true, maxSelect: 1 },
          { name: 'title', type: 'text', required: false },
          { name: 'blocks', type: 'json', required: false, maxSize: 5000000 },
          { name: 'tags', type: 'json', required: false, maxSize: 10000 },
          { name: 'color', type: 'text', required: false },
          { name: 'is_pinned', type: 'bool', required: false },
          { name: 'locked', type: 'bool', required: false },
          { name: 'section', type: 'relation', required: false, collectionId: sectionsId, cascadeDelete: false, maxSelect: 1 },
          { name: 'deleted_at', type: 'date', required: false },
          { name: 'share_token', type: 'text', required: false },
          { name: 'share_can_edit', type: 'bool', required: false },
          ...TIMESTAMP_FIELDS,
        ],
        ...NOTES_RULES,
      }),
    });
    if (!res.ok) throw new Error(`notes create: ${JSON.stringify(await res.json())}`);
    console.log('✓ Created notes collection');
  }

  // 10. Upsert note_photos (existing photo attachments)
  if (byName['note_photos']) {
    const res = await fetch(`${base}/api/collections/${byName['note_photos'].id}`, {
      method: 'PATCH',
      headers,
      body: JSON.stringify(USER_RULES),
    });
    if (!res.ok) throw new Error(`note_photos patch: ${JSON.stringify(await res.json())}`);
    console.log('✓ Patched note_photos collection rules');
  } else {
    const res = await fetch(`${base}/api/collections`, {
      method: 'POST',
      headers,
      body: JSON.stringify({
        name: 'note_photos',
        type: 'base',
        fields: [
          { name: 'user', type: 'relation', required: true, collectionId: usersId, cascadeDelete: true, maxSelect: 1 },
          {
            name: 'image',
            type: 'file',
            required: false,
            maxSelect: 1,
            maxSize: 8388608,
            mimeTypes: ['image/jpeg', 'image/png', 'image/gif', 'image/webp', 'image/avif'],
          },
        ],
        ...USER_RULES,
      }),
    });
    if (!res.ok) throw new Error(`note_photos create: ${JSON.stringify(await res.json())}`);
    console.log('✓ Created note_photos collection');
  }

  // 10a. Upsert note_attachments (additive collection for general file attachments: PDF, docs, audio, etc.)
  if (byName['note_attachments']) {
    const res = await fetch(`${base}/api/collections/${byName['note_attachments'].id}`, {
      method: 'PATCH',
      headers,
      body: JSON.stringify(USER_RULES),
    });
    if (!res.ok) throw new Error(`note_attachments patch: ${JSON.stringify(await res.json())}`);
    console.log('✓ Patched note_attachments collection rules');
  } else {
    const res = await fetch(`${base}/api/collections`, {
      method: 'POST',
      headers,
      body: JSON.stringify({
        name: 'note_attachments',
        type: 'base',
        fields: [
          { name: 'user', type: 'relation', required: true, collectionId: usersId, cascadeDelete: true, maxSelect: 1 },
          { name: 'file', type: 'file', required: false, maxSelect: 1, maxSize: 26214400 },
          { name: 'filename', type: 'text', required: false, max: 255 },
          { name: 'mime_type', type: 'text', required: false, max: 120 },
          { name: 'size', type: 'number', required: false },
        ],
        ...USER_RULES,
      }),
    });
    if (!res.ok) throw new Error(`note_attachments create: ${JSON.stringify(await res.json())}`);
    console.log('✓ Created note_attachments collection');
  }

  // 10b. Ensure id field accepts client-generated UUIDs (up to 50 chars)
  for (const name of UUID_ID_COLLECTIONS) {
    const col = await fetch(`${base}/api/collections/${name}`, { headers }).then(r => r.json());
    const idField = (col.fields ?? []).find(f => f.name === 'id');
    if (!idField) continue;
    if (idField.max !== 50 || idField.pattern !== '^[a-zA-Z0-9_-]+$') {
      const patchedFields = col.fields.map(f =>
        f.name === 'id' ? { ...f, max: 50, pattern: '^[a-zA-Z0-9_-]+$' } : f
      );
      const r = await fetch(`${base}/api/collections/${name}`, {
        method: 'PATCH',
        headers,
        body: JSON.stringify({ fields: patchedFields }),
      });
      if (!r.ok) throw new Error(`${name} id field patch: ${JSON.stringify(await r.json())}`);
      console.log(`✓ Patched ${name} id field to accept UUIDs`);
    } else {
      console.log(`✓ ${name} id field already accepts UUIDs`);
    }
  }

  // 11. Rate limiting on guest auth endpoints
  const rateLimitRes = await fetch(`${base}/api/settings`, {
    method: 'PATCH',
    headers,
    body: JSON.stringify({
      rateLimits: {
        enabled: true,
        rules: [
          {
            label: 'registration',
            audience: '@guest',
            duration: 3600,
            maxRequests: 5,
            methods: ['POST'],
            paths: ['/api/collections/users/records'],
          },
          {
            label: 'login',
            audience: '@guest',
            duration: 900,
            maxRequests: 20,
            methods: ['POST'],
            paths: ['/api/collections/users/auth-with-password'],
          },
        ],
      },
    }),
  });
  console.log(rateLimitRes.ok ? '✓ Rate limits configured' : '⚠ Could not set rate limits');
  console.log('\n✓ NoteFlow PocketBase setup complete.');
}

const isMain = process.argv[1] && new URL(`file://${process.argv[1].replace(/\\/g, '/')}`).href === import.meta.url;
if (isMain) {
  runSetup().catch(err => {
    console.error('Error:', err.message);
    process.exit(1);
  });
}
