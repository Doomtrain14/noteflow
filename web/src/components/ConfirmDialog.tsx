import { useCallback, useEffect, useId, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { prefersReducedMotion } from '../utils/motion';

export interface ConfirmDialogProps {
  title: string;
  message: string;
  confirmLabel: string;
  cancelLabel?: string;
  destructive?: boolean;
  onConfirm: () => void | Promise<void>;
  onCancel: () => void;
}

export function ConfirmDialog({
  title,
  message,
  confirmLabel,
  cancelLabel = 'Cancel',
  destructive = true,
  onConfirm,
  onCancel,
}: ConfirmDialogProps) {
  const [closing, setClosing] = useState(false);
  const closingRef = useRef(false);
  const cancelBtnRef = useRef<HTMLButtonElement>(null);
  const confirmBtnRef = useRef<HTMLButtonElement>(null);
  const titleId = useId();
  const msgId = useId();

  const finishClose = useCallback((after: () => void) => {
    if (closingRef.current) return;
    closingRef.current = true;
    if (prefersReducedMotion()) {
      after();
      return;
    }
    setClosing(true);
    window.setTimeout(after, 160);
  }, []);

  const handleCancel = useCallback(() => {
    finishClose(onCancel);
  }, [finishClose, onCancel]);

  const handleConfirm = useCallback(() => {
    finishClose(() => {
      void onConfirm();
    });
  }, [finishClose, onConfirm]);

  useEffect(() => {
    const previous = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    cancelBtnRef.current?.focus();
    return () => {
      if (previous && document.contains(previous)) {
        previous.focus();
      }
    };
  }, []);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.preventDefault();
        e.stopPropagation();
        handleCancel();
      } else if (e.key === 'Tab') {
        const focusables = [cancelBtnRef.current, confirmBtnRef.current].filter(
          (el): el is HTMLButtonElement => Boolean(el)
        );
        if (focusables.length < 2) return;
        const idx = focusables.indexOf(document.activeElement as HTMLButtonElement);
        e.preventDefault();
        const nextIdx = e.shiftKey
          ? (idx <= 0 ? focusables.length - 1 : idx - 1)
          : (idx + 1) % focusables.length;
        focusables[nextIdx].focus();
      }
    };
    window.addEventListener('keydown', onKeyDown, true);
    return () => window.removeEventListener('keydown', onKeyDown, true);
  }, [handleCancel]);

  return createPortal(
    <div
      data-confirm-dialog="true"
      className={`fixed inset-0 z-[70] flex items-center justify-center bg-black/45 p-4 backdrop-blur-[3px] ${
        closing ? 'nf-scrim-out pointer-events-none' : 'nf-scrim-in'
      }`}
      onMouseDown={e => {
        if (e.target === e.currentTarget) handleCancel();
      }}
    >
      <div
        role="alertdialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={msgId}
        className={`nf-dialog w-full max-w-[360px] rounded-[20px] p-5 text-left ${
          closing ? 'nf-dialog-out' : 'nf-dialog-in'
        }`}
      >
        <h2 id={titleId} className="text-[17px] font-bold tracking-[-0.02em] text-ink">
          {title}
        </h2>
        <p id={msgId} className="mt-2 text-[13.5px] leading-relaxed text-muted">
          {message}
        </p>
        <div className="mt-5 flex items-center justify-end gap-2">
          <button
            ref={cancelBtnRef}
            type="button"
            disabled={closing}
            onClick={handleCancel}
            className="nf-btn nf-btn-secondary nf-btn-sm px-4"
          >
            {cancelLabel}
          </button>
          <button
            ref={confirmBtnRef}
            type="button"
            disabled={closing}
            onClick={handleConfirm}
            className={`nf-btn nf-btn-sm px-4 ${destructive ? 'nf-btn-danger-solid' : 'nf-btn-primary'}`}
          >
            {confirmLabel}
          </button>
        </div>
      </div>
    </div>,
    document.body
  );
}
