import { useEffect, useState } from 'react';
import { Check, CheckSquare, FileText, Loader2 } from 'lucide-react';
import { pb, resolveFileUrl } from '../lib/pocketbase';
import type { Block } from '../types';
import { formatFileSize, renderMarkdownHtml } from '../utils/markdown';

interface SharedNote {
  id: string;
  title: string;
  blocks: Block[];
  tags: string[];
  share_token: string;
  share_can_edit: boolean;
}

export function ShareView({ token }: { token: string }) {
  const [note, setNote] = useState<SharedNote | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    const escaped = token.replace(/'/g, "\\'");
    pb.collection('notes')
      .getFirstListItem<SharedNote>(`share_token = '${escaped}'`)
      .then(rec => setNote(rec))
      .catch(() => setError('Shared note not found or link was revoked.'))
      .finally(() => setLoading(false));
  }, [token]);

  async function toggleSharedChecklist(blockId: string, itemId: string) {
    if (!note || !note.share_can_edit) return;
    const nextBlocks = note.blocks.map(b =>
      b.id === blockId && b.type === 'checklist'
        ? { ...b, items: b.items.map(it => (it.id === itemId ? { ...it, checked: !it.checked } : it)) }
        : b
    );
    setNote({ ...note, blocks: nextBlocks });
    await pb.collection('notes').update(note.id, { blocks: nextBlocks, share_token: note.share_token }).catch(() => {});
  }

  if (loading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-canvas text-muted">
        <Loader2 className="h-6 w-6 animate-spin text-accent" />
      </div>
    );
  }

  if (error || !note) {
    return (
      <div className="flex min-h-screen flex-col items-center justify-center gap-3 bg-canvas p-6 text-center">
        <img src="/noteflow-icon.svg" alt="NoteFlow" className="h-14 w-14 rounded-[16px]" />
        <h1 className="text-xl font-bold text-ink">Link Unavailable</h1>
        <p className="text-sm text-muted">{error}</p>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-canvas px-4 py-8">
      <div className="nf-glass mx-auto max-w-[740px] rounded-[24px] p-6 sm:p-8 space-y-4">
        <div className="flex items-center justify-between gap-2 border-b pb-4" style={{ borderColor: 'var(--border-subtle)' }}>
          <div className="flex items-center gap-2.5">
            <img src="/noteflow-icon.svg" alt="NoteFlow" className="h-9 w-9 rounded-[10px]" />
            <div>
              <h1 className="text-xl font-bold text-ink">{note.title || 'Shared Note'}</h1>
              <p className="text-xs text-muted">
                Shared via NoteFlow · {note.share_can_edit ? 'Editable' : 'Read-only'}
              </p>
            </div>
          </div>
        </div>

        <div className="space-y-4">
          {(note.blocks ?? []).map(block => {
            if (block.type === 'text') {
              return (
                <div
                  key={block.id}
                  className="text-[15.5px] text-ink"
                  dangerouslySetInnerHTML={{ __html: renderMarkdownHtml(block.content) }}
                />
              );
            }
            if (block.type === 'checklist') {
              return (
                <div key={block.id} className="nf-card p-3.5 space-y-2">
                  <p className="flex items-center gap-1.5 text-xs font-semibold text-muted">
                    <CheckSquare className="h-3.5 w-3.5 text-accent" /> Checklist
                  </p>
                  {block.items.map(it => (
                    <button
                      key={it.id}
                      type="button"
                      disabled={!note.share_can_edit}
                      onClick={() => void toggleSharedChecklist(block.id, it.id)}
                      className="flex w-full items-center gap-2.5 text-left"
                    >
                      <span
                        className="flex h-5 w-5 items-center justify-center rounded-[6px] border"
                        style={{
                          backgroundColor: it.checked ? 'var(--accent)' : 'transparent',
                          borderColor: it.checked ? 'var(--accent)' : 'var(--border-strong)',
                        }}
                      >
                        {it.checked && <Check className="h-3.5 w-3.5 text-white" strokeWidth={3} />}
                      </span>
                      <span className={`text-[15px] ${it.checked ? 'line-through text-muted' : 'text-ink'}`}>
                        {it.text}
                      </span>
                    </button>
                  ))}
                </div>
              );
            }
            if (block.type === 'bullet') {
              return (
                <ul key={block.id} className="list-disc space-y-1 pl-5 text-[15px] text-ink">
                  {block.items.map(it => (
                    <li key={it.id}>{it.text}</li>
                  ))}
                </ul>
              );
            }
            if (block.type === 'code') {
              return (
                <pre key={block.id} className="nf-card overflow-x-auto p-3.5 font-mono text-xs text-ink">
                  <code>{block.code}</code>
                </pre>
              );
            }
            if (block.type === 'photo' && block.url) {
              return (
                <figure key={block.id} className="nf-card overflow-hidden">
                  <img src={resolveFileUrl(block.url)} alt={block.caption || ''} className="w-full object-cover" />
                  {block.caption && <figcaption className="px-3 py-2 text-xs text-muted">{block.caption}</figcaption>}
                </figure>
              );
            }
            if (block.type === 'file' && block.url) {
              return (
                <a
                  key={block.id}
                  href={resolveFileUrl(block.url)}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="nf-card flex items-center gap-3 p-3"
                >
                  <FileText className="h-5 w-5 text-accent" />
                  <div>
                    <p className="text-sm font-semibold text-ink">{block.filename}</p>
                    <p className="text-xs text-muted">{formatFileSize(block.size)}</p>
                  </div>
                </a>
              );
            }
            return null;
          })}
        </div>
      </div>
    </div>
  );
}
