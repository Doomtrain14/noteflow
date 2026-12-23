import type { Block, TextBlock } from '../types';

export interface InsertBlockResult {
  blocks: Block[];
  focusTarget: string;
}

export interface EnsureTextResult {
  blocks: Block[];
  textBlockId: string;
}

export interface ApplyMarkdownResult {
  blocks: Block[];
  targetBlockId: string;
  newCursorOffset: number;
}

function isDirectlyEditableBlock(block: Block): boolean {
  return block.type === 'checklist' || block.type === 'bullet' || block.type === 'code' || block.type === 'text';
}

function stripOneTrailingNewline(value: string): string {
  return value.replace(/\r?\n$/, '');
}

function stripOneLeadingNewline(value: string): string {
  return value.replace(/^\r?\n/, '');
}

function clamp(value: number, min: number, max: number): number {
  return Math.max(min, Math.min(value, max));
}

export function insertBlockAtCursor(
  blocks: Block[],
  activeBlockId: string | null,
  cursorOffset: number | null,
  newBlock: Block,
  makeTextBlock: () => TextBlock
): InsertBlockResult {
  const activeIdx = activeBlockId ? blocks.findIndex(b => b.id === activeBlockId) : -1;

  if (activeIdx >= 0 && blocks[activeIdx].type === 'text') {
    const textBlock = blocks[activeIdx] as TextBlock;
    const content = textBlock.content;
    const offset = clamp(cursorOffset ?? content.length, 0, content.length);
    const before = stripOneTrailingNewline(content.slice(0, offset));
    const after = stripOneLeadingNewline(content.slice(offset));
    const nextBlock = activeIdx + 1 < blocks.length ? blocks[activeIdx + 1] : null;
    const nextIsText = nextBlock?.type === 'text';

    const prefix = blocks.slice(0, activeIdx);
    const suffix = blocks.slice(activeIdx + 1);

    if (before === '' && after === '') {
      const trailing = nextIsText ? (nextBlock as TextBlock) : makeTextBlock();
      const inserted = nextIsText ? [newBlock] : [newBlock, trailing];
      return {
        blocks: [...prefix, ...inserted, ...suffix],
        focusTarget: isDirectlyEditableBlock(newBlock) ? newBlock.id : trailing.id,
      };
    }

    if (before === '' && after !== '') {
      const updatedAfter: TextBlock = { ...textBlock, content: after };
      return {
        blocks: [...prefix, newBlock, updatedAfter, ...suffix],
        focusTarget: isDirectlyEditableBlock(newBlock) ? newBlock.id : updatedAfter.id,
      };
    }

    if (before !== '' && after === '') {
      const updatedBefore: TextBlock = { ...textBlock, content: before };
      const trailing = nextIsText ? (nextBlock as TextBlock) : makeTextBlock();
      const inserted = nextIsText ? [updatedBefore, newBlock] : [updatedBefore, newBlock, trailing];
      return {
        blocks: [...prefix, ...inserted, ...suffix],
        focusTarget: isDirectlyEditableBlock(newBlock) ? newBlock.id : trailing.id,
      };
    }

    const updatedBefore: TextBlock = { ...textBlock, content: before };
    const afterBlock: TextBlock = { ...makeTextBlock(), content: after };
    return {
      blocks: [...prefix, updatedBefore, newBlock, afterBlock, ...suffix],
      focusTarget: isDirectlyEditableBlock(newBlock) ? newBlock.id : afterBlock.id,
    };
  }

  if (activeIdx >= 0) {
    const insertAt = activeIdx + 1;
    const isLast = insertAt === blocks.length;
    const nextBlock = !isLast ? blocks[insertAt] : null;
    const trailing = isLast ? makeTextBlock() : null;
    const inserted = trailing ? [newBlock, trailing] : [newBlock];
    const afterFocusId =
      trailing?.id ?? (nextBlock?.type === 'text' ? nextBlock.id : newBlock.id);
    return {
      blocks: [...blocks.slice(0, insertAt), ...inserted, ...blocks.slice(insertAt)],
      focusTarget: isDirectlyEditableBlock(newBlock) ? newBlock.id : afterFocusId,
    };
  }

  const trailing = makeTextBlock();
  const last = blocks.length > 0 ? blocks[blocks.length - 1] : null;
  const replaceLastEmptyText = last?.type === 'text' && last.content.trim() === '';
  const base = replaceLastEmptyText ? blocks.slice(0, -1) : blocks;
  return {
    blocks: [...base, newBlock, trailing],
    focusTarget: isDirectlyEditableBlock(newBlock) ? newBlock.id : trailing.id,
  };
}

export function ensureTextBetween(
  blocks: Block[],
  afterIndex: number,
  makeTextBlock: () => TextBlock
): EnsureTextResult {
  const insertAt = clamp(afterIndex + 1, 0, blocks.length);
  const existingAtSlot = insertAt < blocks.length ? blocks[insertAt] : null;
  if (existingAtSlot?.type === 'text') {
    return { blocks, textBlockId: existingAtSlot.id };
  }
  const newText = makeTextBlock();
  return {
    blocks: [...blocks.slice(0, insertAt), newText, ...blocks.slice(insertAt)],
    textBlockId: newText.id,
  };
}

export function applyMarkdownAtCursor(
  blocks: Block[],
  activeBlockId: string | null,
  selectionStart: number | null,
  selectionEnd: number | null,
  prefix: string,
  suffix: string,
  makeTextBlock: () => TextBlock
): ApplyMarkdownResult {
  let targetIdx = activeBlockId
    ? blocks.findIndex(b => b.id === activeBlockId && b.type === 'text')
    : -1;

  const focusedTarget = targetIdx >= 0;
  if (targetIdx === -1) {
    for (let i = blocks.length - 1; i >= 0; i -= 1) {
      if (blocks[i].type === 'text') {
        targetIdx = i;
        break;
      }
    }
  }

  if (targetIdx === -1) {
    const fresh: TextBlock = { ...makeTextBlock(), content: `${prefix}${suffix}` };
    return {
      blocks: [...blocks, fresh],
      targetBlockId: fresh.id,
      newCursorOffset: prefix.length,
    };
  }

  const target = blocks[targetIdx] as TextBlock;
  const content = target.content;
  const defaultOffset = content.length;
  const start = clamp(focusedTarget ? (selectionStart ?? defaultOffset) : defaultOffset, 0, content.length);
  const end = clamp(focusedTarget ? (selectionEnd ?? start) : start, start, content.length);
  const selected = content.slice(start, end);

  const needsLeadingNewline = suffix === '' && start > 0 && content[start - 1] !== '\n';
  const lead = needsLeadingNewline ? '\n' : '';
  const inserted = `${lead}${prefix}${selected}${suffix}`;
  const nextContent = `${content.slice(0, start)}${inserted}${content.slice(end)}`;

  const newCursorOffset =
    selected.length > 0
      ? start + lead.length + prefix.length + selected.length + suffix.length
      : start + lead.length + prefix.length;

  const updated = blocks.map((b, i) => (i === targetIdx ? { ...target, content: nextContent } : b));
  return {
    blocks: updated,
    targetBlockId: target.id,
    newCursorOffset,
  };
}
