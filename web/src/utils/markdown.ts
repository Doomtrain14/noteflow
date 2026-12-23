import type { Block, ChecklistBlock, Note } from '../types';

// Strips Markdown syntax so list excerpts read as plain prose.
export function stripMarkdown(md: string): string {
  return md
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/^\s{0,3}#{1,6}\s+/gm, '')
    .replace(/^\s{0,3}>\s?/gm, '')
    .replace(/^\s*[-*+]\s+\[[ xX]\]\s+/gm, '')
    .replace(/^\s*[-*+]\s+/gm, '')
    .replace(/^\s*\d+\.\s+/gm, '')
    .replace(/!\[([^\]]*)\]\([^)]*\)/g, '$1')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .replace(/(\*\*|__)(.*?)\1/g, '$2')
    .replace(/(\*|_)(.*?)\1/g, '$2')
    .replace(/~~(.*?)~~/g, '$1')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/^-{3,}$/gm, '');
}

export function extractPlainText(blocks: Block[]): string {
  return blocks
    .map(b => {
      switch (b.type) {
        case 'text':
          return stripMarkdown(b.content);
        case 'checklist':
          return b.items.map(i => i.text).join(' ');
        case 'bullet':
          return b.items.map(i => i.text).join(' ');
        case 'code':
          return b.code;
        case 'photo':
          return b.caption;
        case 'file':
          return b.filename;
      }
    })
    .filter(Boolean)
    .join(' ')
    .replace(/\s+/g, ' ')
    .trim();
}

export function getChecklistProgress(blocks: Block[]): { done: number; total: number } {
  let done = 0;
  let total = 0;
  for (const b of blocks) {
    if (b.type === 'checklist') {
      for (const item of b.items) {
        if (item.text.trim().length > 0 || item.checked) {
          total += 1;
          if (item.checked) done += 1;
        }
      }
    }
  }
  return { done, total };
}

export function hasAttachments(note: Note): boolean {
  return note.blocks.some(b => (b.type === 'photo' && !!b.url) || (b.type === 'file' && !!b.url));
}

export function hasChecklists(note: Note): boolean {
  return note.blocks.some((b): b is ChecklistBlock => b.type === 'checklist' && b.items.length > 0);
}

export function getFirstPhotoUrl(note: Note): string | null {
  for (const b of note.blocks) {
    if (b.type === 'photo' && b.url) return b.url;
  }
  return null;
}

export function formatRelativeTime(iso: string): string {
  const ts = new Date(iso).getTime();
  if (Number.isNaN(ts)) return '';
  const diffSec = Math.max(0, Math.floor((Date.now() - ts) / 1000));
  if (diffSec < 45) return 'Just now';
  if (diffSec < 3600) return `${Math.floor(diffSec / 60)}m ago`;
  if (diffSec < 86400) return `${Math.floor(diffSec / 3600)}h ago`;
  if (diffSec < 86400 * 7) return `${Math.floor(diffSec / 86400)}d ago`;
  return new Date(ts).toLocaleDateString(undefined, { month: 'short', day: 'numeric' });
}

export function formatFileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function formatInline(escaped: string): string {
  return escaped
    .replace(/`([^`]+)`/g, '<code class="nf-inline-code">$1</code>')
    .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
    .replace(/~~([^~]+)~~/g, '<del>$1</del>')
    .replace(/(?<!\*)\*([^*]+)\*(?!\*)/g, '<em>$1</em>')
    .replace(
      /\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g,
      '<a href="$2" target="_blank" rel="noopener noreferrer" class="nf-md-link">$1</a>'
    );
}

// Lightweight, XSS-safe Markdown-to-HTML renderer for clean note preview
export function renderMarkdownHtml(markdown: string): string {
  const lines = markdown.split('\n');
  const out: string[] = [];
  let inList = false;

  const closeList = () => {
    if (inList) {
      out.push('</ul>');
      inList = false;
    }
  };

  for (const rawLine of lines) {
    const line = rawLine.trimEnd();
    if (!line.trim()) {
      closeList();
      continue;
    }
    if (/^---+$/.test(line.trim())) {
      closeList();
      out.push('<hr class="nf-md-hr" />');
      continue;
    }
    const h3 = line.match(/^###\s+(.*)$/);
    if (h3) {
      closeList();
      out.push(`<h3 class="nf-md-h3">${formatInline(escapeHtml(h3[1]))}</h3>`);
      continue;
    }
    const h2 = line.match(/^##\s+(.*)$/);
    if (h2) {
      closeList();
      out.push(`<h2 class="nf-md-h2">${formatInline(escapeHtml(h2[1]))}</h2>`);
      continue;
    }
    const h1 = line.match(/^#\s+(.*)$/);
    if (h1) {
      closeList();
      out.push(`<h1 class="nf-md-h1">${formatInline(escapeHtml(h1[1]))}</h1>`);
      continue;
    }
    const quote = line.match(/^>\s?(.*)$/);
    if (quote) {
      closeList();
      out.push(`<blockquote class="nf-md-quote">${formatInline(escapeHtml(quote[1]))}</blockquote>`);
      continue;
    }
    const li = line.match(/^[-*]\s+(.*)$/);
    if (li) {
      if (!inList) {
        out.push('<ul class="nf-md-ul">');
        inList = true;
      }
      out.push(`<li>${formatInline(escapeHtml(li[1]))}</li>`);
      continue;
    }
    closeList();
    out.push(`<p class="nf-md-p">${formatInline(escapeHtml(line))}</p>`);
  }
  closeList();
  return out.join('');
}
