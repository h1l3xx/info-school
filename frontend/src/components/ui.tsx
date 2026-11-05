import { STATUS_LABELS } from "../types";

export function StatusBadge({ status }: { status: string }) {
  const color =
    status === "GRADED" ? "green" :
    status === "RETURNED" ? "red" :
    status === "CORRECTED" ? "yellow" :
    status === "SUBMITTED" ? "yellow" :
    status === "IN_REVIEW" ? "" : "gray";
  return <span className={`badge ${color}`}>{STATUS_LABELS[status] ?? status}</span>;
}

export function ErrorAlert({ message }: { message: string | null }) {
  if (!message) return null;
  return <div className="alert error">{message}</div>;
}

export function SuccessAlert({ message }: { message: string | null }) {
  if (!message) return null;
  return <div className="alert success">{message}</div>;
}

export function Empty({ text }: { text: string }) {
  return <div className="empty">{text}</div>;
}

export function SearchBox({ value, onChange, placeholder }: {
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
}) {
  return (
    <div className="search-box">
      <input value={value} onChange={(e) => onChange(e.target.value)} placeholder={placeholder ?? "Поиск…"} />
    </div>
  );
}

export function formatDate(iso: string | null): string {
  if (!iso) return "—";
  const d = new Date(iso);
  return d.toLocaleString("ru-RU", { dateStyle: "short", timeStyle: "short" });
}

export function formatSize(bytes: number): string {
  if (bytes >= 1024 * 1024 * 1024) return (bytes / (1024 * 1024 * 1024)).toFixed(1) + " ГБ";
  if (bytes >= 1024 * 1024) return (bytes / (1024 * 1024)).toFixed(1) + " МБ";
  return Math.max(1, Math.round(bytes / 1024)) + " КБ";
}
