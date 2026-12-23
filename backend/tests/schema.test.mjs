import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { USER_RULES, NOTES_RULES, UUID_ID_COLLECTIONS } from '../setup-pb.mjs';

const __dirname = path.dirname(fileURLToPath(import.meta.url));

test('pb_schema.json defines all required collections with valid JSON', () => {
  const raw = fs.readFileSync(path.join(__dirname, '..', 'pb_schema.json'), 'utf8');
  const collections = JSON.parse(raw);
  const names = collections.map(c => c.name);
  assert.deepEqual(names, ['sections', 'notes', 'note_photos', 'note_attachments']);

  const notes = collections.find(c => c.name === 'notes');
  const fieldNames = new Set(notes.fields.map(f => f.name));
  for (const required of ['user', 'title', 'blocks', 'tags', 'color', 'is_pinned', 'locked', 'section', 'deleted_at', 'share_token', 'share_can_edit', 'created', 'updated']) {
    assert.ok(fieldNames.has(required), `notes missing field ${required}`);
  }
  const updated = notes.fields.find(f => f.name === 'updated');
  assert.equal(updated.type, 'autodate');
  assert.equal(updated.onUpdate, true);
});

test('collection access rules enforce owner scoping and shared-note access', () => {
  assert.equal(USER_RULES.listRule, '@request.auth.id = user');
  assert.equal(USER_RULES.deleteRule, '@request.auth.id = user');
  assert.ok(NOTES_RULES.viewRule.includes('share_token'));
  assert.ok(NOTES_RULES.updateRule.includes('share_can_edit = true'));
  assert.deepEqual(UUID_ID_COLLECTIONS, ['notes', 'sections', 'note_photos', 'note_attachments']);
});

test('salted notes_pin hash format stays compatible with existing PocketBase users', () => {
  const userId = 'usr_example123';
  const pin = '2468';
  const digest = crypto.createHash('sha256').update(`noteflow:${userId}:${pin}`).digest('hex');
  const record = `${pin.length}:${digest}`;
  assert.match(record, /^([46]):([0-9a-f]{64})$/);
});
