import { useRef } from "react";
import { formatSize } from "./ui";

interface Props {
  file: File | null;
  onChange: (file: File | null) => void;
  accept?: string;
  hint?: string;
}

/** Стилизованная замена стандартному input[type=file]. */
export default function FilePicker({ file, onChange, accept, hint }: Props) {
  const inputRef = useRef<HTMLInputElement>(null);

  return (
    <div className="file-picker">
      <input
        ref={inputRef}
        type="file"
        accept={accept}
        style={{ display: "none" }}
        onChange={(e) => onChange(e.target.files?.[0] ?? null)}
      />
      <button type="button" className="secondary" onClick={() => inputRef.current?.click()}>
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" style={{ marginRight: 7, verticalAlign: -2 }}>
          <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
          <polyline points="17 8 12 3 7 8" />
          <line x1="12" y1="3" x2="12" y2="15" />
        </svg>
        Выбрать файл
      </button>
      {file ? (
        <span className="file-name">
          {file.name} <span className="muted">({formatSize(file.size)})</span>
          <button type="button" className="file-clear" title="Убрать файл" onClick={() => {
            onChange(null);
            if (inputRef.current) inputRef.current.value = "";
          }}>✕</button>
        </span>
      ) : (
        hint && <span className="muted">{hint}</span>
      )}
    </div>
  );
}

/** Полоса прогресса загрузки (0–100). */
export function ProgressBar({ percent }: { percent: number }) {
  return (
    <div className="progress">
      <div className="progress-fill" style={{ width: `${percent}%` }} />
      <span className="progress-label">{percent}%</span>
    </div>
  );
}
