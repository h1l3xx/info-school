import { useEffect, useId, useRef } from "react";
import { createPortal } from "react-dom";

interface ConfirmSubmitDialogProps {
  open: boolean;
  busy: boolean;
  title: string;
  description: string;
  confirmLabel: string;
  onCancel: () => void;
  onConfirm: () => void;
}

export default function ConfirmSubmitDialog({
  open, busy, title, description, confirmLabel, onCancel, onConfirm,
}: ConfirmSubmitDialogProps) {
  const titleId = useId();
  const cancelButton = useRef<HTMLButtonElement>(null);
  const confirmButton = useRef<HTMLButtonElement>(null);
  const onCancelRef = useRef(onCancel);
  const busyRef = useRef(busy);
  onCancelRef.current = onCancel;
  busyRef.current = busy;

  useEffect(() => {
    if (!open) return;
    const previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    cancelButton.current?.focus();
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape" && !busyRef.current) onCancelRef.current();
      if (event.key !== "Tab") return;
      if (event.shiftKey && document.activeElement === cancelButton.current) {
        event.preventDefault();
        confirmButton.current?.focus();
      } else if (!event.shiftKey && document.activeElement === confirmButton.current) {
        event.preventDefault();
        cancelButton.current?.focus();
      }
    }
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("keydown", onKeyDown);
      previousFocus?.focus();
    };
  }, [open]);

  if (!open) return null;
  return createPortal(
    <div className="modal-overlay" onMouseDown={(event) => {
      if (event.target === event.currentTarget && !busy) onCancel();
    }}>
      <div className="modal submit-confirm-dialog" role="dialog" aria-modal="true" aria-labelledby={titleId}>
        <h2 id={titleId}>{title}</h2>
        <p>{description}</p>
        <div className="submit-confirm-actions">
          <button ref={cancelButton} type="button" className="secondary" disabled={busy} onClick={onCancel}>Продолжить работу</button>
          <button ref={confirmButton} type="button" disabled={busy} onClick={onConfirm}>{busy ? "Отправка…" : confirmLabel}</button>
        </div>
      </div>
    </div>,
    document.body,
  );
}
