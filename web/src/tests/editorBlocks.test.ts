import { describe, expect, it } from 'vitest';
import type { Block, BulletBlock, ChecklistBlock, CodeBlock, FileBlock, PhotoBlock, TextBlock } from '../types';
import { applyMarkdownAtCursor, ensureTextBetween, insertBlockAtCursor } from '../utils/editorBlocks';

function makeFactory() {
  let seq = 0;
  return (): TextBlock => ({ id: `t_new_${++seq}`, type: 'text', content: '' });
}

const text = (id: string, content: string): TextBlock => ({ id, type: 'text', content });
const checklist = (id: string): ChecklistBlock => ({
  id,
  type: 'checklist',
  items: [{ id: `${id}_i1`, text: '', checked: false }],
});
const bullet = (id: string): BulletBlock => ({
  id,
  type: 'bullet',
  items: [{ id: `${id}_i1`, text: '' }],
});
const code = (id: string): CodeBlock => ({ id, type: 'code', code: '', language: 'typescript' });
const photo = (id: string): PhotoBlock => ({ id, type: 'photo', url: `/img/${id}.jpg`, storagePath: id, caption: '' });
const file = (id: string): FileBlock => ({
  id,
  type: 'file',
  url: `/file/${id}.pdf`,
  storagePath: id,
  filename: `${id}.pdf`,
  mimeType: 'application/pdf',
  size: 1024,
});

describe('insertBlockAtCursor', () => {
  it('Case 1: replaces an empty text block in-place and appends a trailing text block', () => {
    const res = insertBlockAtCursor([text('t1', '')], 't1', 0, checklist('c1'), makeFactory());
    expect(res.blocks.map(b => `${b.type}:${b.id}`)).toEqual(['checklist:c1', 'text:t_new_1']);
    expect(res.focusTarget).toBe('c1');
  });

  it('Case 1b: does not duplicate a trailing text block if the next block is already text', () => {
    const res = insertBlockAtCursor([text('t1', ''), text('t2', 'Existing below')], 't1', 0, photo('p1'), makeFactory());
    expect(res.blocks.map(b => `${b.type}:${b.id}`)).toEqual(['photo:p1', 'text:t2']);
    expect(res.focusTarget).toBe('t2');
  });

  it('Case 2: inserts before the text block when cursor is at the start', () => {
    const res = insertBlockAtCursor([text('t1', 'Second paragraph')], 't1', 0, checklist('c1'), makeFactory());
    expect(res.blocks.map(b => b.type)).toEqual(['checklist', 'text']);
    expect((res.blocks[1] as TextBlock).content).toBe('Second paragraph');
    expect(res.focusTarget).toBe('c1');
  });

  it('Case 2b: focuses the following text block when inserting a photo at start', () => {
    const res = insertBlockAtCursor([text('t1', 'Caption below')], 't1', 0, photo('p1'), makeFactory());
    expect(res.blocks.map(b => b.id)).toEqual(['p1', 't1']);
    expect(res.focusTarget).toBe('t1');
  });

  it('Case 3: inserts after text when cursor is at the end and ensures trailing text', () => {
    const res = insertBlockAtCursor([text('t1', 'Intro text\n')], 't1', 11, code('k1'), makeFactory());
    expect(res.blocks.map(b => b.type)).toEqual(['text', 'code', 'text']);
    expect((res.blocks[0] as TextBlock).content).toBe('Intro text');
    expect((res.blocks[2] as TextBlock).content).toBe('');
    expect(res.focusTarget).toBe('k1');
  });

  it('Case 4: splits text in the middle and strips at most one boundary newline on each side', () => {
    const content = 'First paragraph\n\nSecond paragraph';
    const splitOffset = 'First paragraph\n'.length;
    const res = insertBlockAtCursor([text('t1', content)], 't1', splitOffset, bullet('b1'), makeFactory());
    expect(res.blocks.map(b => b.type)).toEqual(['text', 'bullet', 'text']);
    expect((res.blocks[0] as TextBlock).content).toBe('First paragraph');
    expect((res.blocks[2] as TextBlock).content).toBe('Second paragraph');
    expect(res.focusTarget).toBe('b1');
  });

  it('Case 4b: splits mid-sentence cleanly and focuses the after text block for file uploads', () => {
    const res = insertBlockAtCursor([text('t1', 'Hello world')], 't1', 5, file('f1'), makeFactory());
    expect(res.blocks.map(b => b.type)).toEqual(['text', 'file', 'text']);
    expect((res.blocks[0] as TextBlock).content).toBe('Hello');
    expect((res.blocks[2] as TextBlock).content).toBe(' world');
    expect(res.focusTarget).toBe((res.blocks[2] as TextBlock).id);
  });

  it('inserts immediately after an active non-text block and appends trailing text only at the end', () => {
    const atEnd = insertBlockAtCursor([photo('p1')], 'p1', null, checklist('c1'), makeFactory());
    expect(atEnd.blocks.map(b => b.id)).toEqual(['p1', 'c1', 't_new_1']);
    expect(atEnd.focusTarget).toBe('c1');

    const between = insertBlockAtCursor([photo('p1'), photo('p2')], 'p1', null, checklist('c2'), makeFactory());
    expect(between.blocks.map(b => b.id)).toEqual(['p1', 'c2', 'p2']);
    expect(between.focusTarget).toBe('c2');
  });

  it('replaces a trailing empty text block when no block is focused, otherwise appends with trailing text', () => {
    const replaceEmpty = insertBlockAtCursor([photo('p1'), text('t_empty', '')], null, null, code('k1'), makeFactory());
    expect(replaceEmpty.blocks.map(b => b.id)).toEqual(['p1', 'k1', 't_new_1']);
    expect(replaceEmpty.focusTarget).toBe('k1');

    const appendAfterContent = insertBlockAtCursor([text('t1', 'Body')], null, null, photo('p2'), makeFactory());
    expect(appendAfterContent.blocks.map(b => b.id)).toEqual(['t1', 'p2', 't_new_1']);
    expect(appendAfterContent.focusTarget).toBe('t_new_1');
  });
});

describe('ensureTextBetween', () => {
  it('inserts a text block before index 0 when block 0 is non-text', () => {
    const res = ensureTextBetween([photo('p1')], -1, makeFactory());
    expect(res.blocks.map(b => `${b.type}:${b.id}`)).toEqual(['text:t_new_1', 'photo:p1']);
    expect(res.textBlockId).toBe('t_new_1');
  });

  it('inserts a text block between two adjacent non-text blocks', () => {
    const blocks: Block[] = [photo('p1'), photo('p2')];
    const res = ensureTextBetween(blocks, 0, makeFactory());
    expect(res.blocks.map(b => `${b.type}:${b.id}`)).toEqual(['photo:p1', 'text:t_new_1', 'photo:p2']);
    expect(res.textBlockId).toBe('t_new_1');
  });

  it('is idempotent when a text block already occupies the slot', () => {
    const blocks: Block[] = [photo('p1'), text('t_mid', 'middle'), photo('p2')];
    const res = ensureTextBetween(blocks, 0, makeFactory());
    expect(res.blocks).toBe(blocks);
    expect(res.textBlockId).toBe('t_mid');

    const startBlocks: Block[] = [text('t0', 'top'), photo('p1')];
    const resStart = ensureTextBetween(startBlocks, -1, makeFactory());
    expect(resStart.blocks).toBe(startBlocks);
    expect(resStart.textBlockId).toBe('t0');
  });
});

describe('applyMarkdownAtCursor', () => {
  it('wraps selected text with inline delimiters and places cursor after closing delimiter', () => {
    const res = applyMarkdownAtCursor([text('t1', 'Hello world!')], 't1', 6, 11, '**', '**', makeFactory());
    expect((res.blocks[0] as TextBlock).content).toBe('Hello **world**!');
    expect(res.targetBlockId).toBe('t1');
    expect(res.newCursorOffset).toBe(15);
  });

  it('inserts inline delimiters at cursor and places cursor inside them when nothing is selected', () => {
    const res = applyMarkdownAtCursor([text('t1', 'Hello world')], 't1', 6, 6, '*', '*', makeFactory());
    expect((res.blocks[0] as TextBlock).content).toBe('Hello **world');
    expect(res.newCursorOffset).toBe(7);
  });

  it('inserts line prefixes cleanly at line start vs end of a line', () => {
    const atStart = applyMarkdownAtCursor([text('t1', 'Heading')], 't1', 0, 0, '## ', '', makeFactory());
    expect((atStart.blocks[0] as TextBlock).content).toBe('## Heading');
    expect(atStart.newCursorOffset).toBe(3);

    const atEnd = applyMarkdownAtCursor([text('t1', 'Line one')], 't1', 8, 8, '> ', '', makeFactory());
    expect((atEnd.blocks[0] as TextBlock).content).toBe('Line one\n> ');
    expect(atEnd.newCursorOffset).toBe(11);
  });

  it('creates a new text block if none exist in the note', () => {
    const res = applyMarkdownAtCursor([photo('p1')], 'p1', null, null, '**', '**', makeFactory());
    expect(res.blocks).toHaveLength(2);
    expect((res.blocks[1] as TextBlock).content).toBe('****');
    expect(res.targetBlockId).toBe('t_new_1');
    expect(res.newCursorOffset).toBe(2);
  });
});
