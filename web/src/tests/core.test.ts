import { describe, expect, it } from 'vitest';
import { createPinRecord, pinLength, verifyPin } from '../utils/pin';
import { extractPlainText, getChecklistProgress, renderMarkdownHtml } from '../utils/markdown';
import { normalizeServerUrl } from '../lib/pocketbase';
import type { Block } from '../types';

describe('PIN Vault compatibility', () => {
  it('creates and verifies salted SHA-256 PIN records compatible with existing PocketBase users', async () => {
    const userId = 'u_test_12345';
    const record = await createPinRecord('2580', userId);
    expect(record).toMatch(/^4:[0-9a-f]{64}$/);
    expect(pinLength(record)).toBe(4);
    expect(await verifyPin('2580', record, userId)).toBe(true);
    expect(await verifyPin('9999', record, userId)).toBe(false);
    expect(await verifyPin('2580', record, 'other_user')).toBe(false);
  });

  it('supports 6-digit PINs', async () => {
    const record = await createPinRecord('135790', 'user_abc');
    expect(pinLength(record)).toBe(6);
    expect(await verifyPin('135790', record, 'user_abc')).toBe(true);
  });
});

describe('Markdown and block helpers', () => {
  it('extracts plain text and checklist progress across all block types', () => {
    const blocks: Block[] = [
      { id: '1', type: 'text', content: 'Project ideas' },
      {
        id: '2',
        type: 'checklist',
        items: [
          { id: 'a', text: 'Design glass tab bar', checked: true },
          { id: 'b', text: 'Ship apps', checked: false },
        ],
      },
      { id: '3', type: 'file', url: '/api/files/x', storagePath: 'x', filename: 'spec.pdf', mimeType: 'application/pdf', size: 1024 },
    ];
    expect(extractPlainText(blocks)).toContain('Project ideas');
    expect(extractPlainText(blocks)).toContain('spec.pdf');
    expect(getChecklistProgress(blocks)).toEqual({ done: 1, total: 2 });
  });

  it('renders headings, bold, and escapes raw HTML against XSS', () => {
    const html = renderMarkdownHtml('# Hello\n**Bold** <script>alert(1)</script>');
    expect(html).toContain('<h1 class="nf-md-h1">Hello</h1>');
    expect(html).toContain('<strong>Bold</strong>');
    expect(html).not.toContain('<script>');
    expect(html).toContain('&lt;script&gt;');
  });

  it('strips markdown syntax from list excerpts', () => {
    const blocks: Block[] = [{ id: '1', type: 'text', content: '## Ship it\n> Polish **iOS** and `web`\n- [x] done' }];
    expect(extractPlainText(blocks)).toBe('Ship it Polish iOS and web done');
  });
});

describe('Server URL normalization', () => {
  it('preserves same-origin slash and normalizes custom hostnames', () => {
    expect(normalizeServerUrl('/')).toBe('/');
    expect(normalizeServerUrl('notes.example.com/')).toBe('https://notes.example.com');
    expect(normalizeServerUrl('http://localhost:8090///')).toBe('http://localhost:8090');
  });
});
