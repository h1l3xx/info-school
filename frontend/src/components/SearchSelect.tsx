import { useEffect, useMemo, useRef, useState } from "react";

export interface Option {
  value: string;
  label: string;
  hint?: string;
}

interface Props {
  options: Option[];
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
  required?: boolean;
}

/** Выпадающий список с текстовым поиском и подсказками. */
export default function SearchSelect({ options, value, onChange, placeholder, required }: Props) {
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState("");
  const [highlight, setHighlight] = useState(0);
  const rootRef = useRef<HTMLDivElement>(null);

  const selected = options.find((o) => o.value === value) ?? null;

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return options;
    return options.filter(
      (o) => o.label.toLowerCase().includes(q) || o.hint?.toLowerCase().includes(q),
    );
  }, [options, query]);

  useEffect(() => {
    function onDocClick(e: MouseEvent) {
      if (!rootRef.current?.contains(e.target as Node)) {
        setOpen(false);
        setQuery("");
      }
    }
    document.addEventListener("mousedown", onDocClick);
    return () => document.removeEventListener("mousedown", onDocClick);
  }, []);

  useEffect(() => setHighlight(0), [query, open]);

  function pick(option: Option) {
    onChange(option.value);
    setOpen(false);
    setQuery("");
  }

  return (
    <div className="combo" ref={rootRef}>
      <input
        value={open ? query : selected?.label ?? ""}
        placeholder={selected && !open ? selected.label : placeholder ?? "Начните вводить для поиска…"}
        required={required && !value}
        onFocus={() => setOpen(true)}
        onChange={(e) => {
          setQuery(e.target.value);
          if (!open) setOpen(true);
        }}
        onKeyDown={(e) => {
          if (!open) return;
          if (e.key === "ArrowDown") {
            e.preventDefault();
            setHighlight((h) => Math.min(h + 1, filtered.length - 1));
          } else if (e.key === "ArrowUp") {
            e.preventDefault();
            setHighlight((h) => Math.max(h - 1, 0));
          } else if (e.key === "Enter") {
            if (filtered[highlight]) {
              e.preventDefault();
              pick(filtered[highlight]);
            }
          } else if (e.key === "Escape") {
            setOpen(false);
            setQuery("");
          }
        }}
      />
      <span className="combo-arrow">▾</span>
      {open && (
        <div className="combo-list">
          {filtered.length === 0 ? (
            <div className="combo-empty">Ничего не найдено</div>
          ) : (
            filtered.map((o, i) => (
              <div
                key={o.value}
                className={`combo-item ${i === highlight ? "active" : ""} ${o.value === value ? "selected" : ""}`}
                onMouseEnter={() => setHighlight(i)}
                onMouseDown={(e) => {
                  e.preventDefault();
                  pick(o);
                }}
              >
                <span>{o.label}</span>
                {o.hint && <span className="combo-hint">{o.hint}</span>}
              </div>
            ))
          )}
        </div>
      )}
    </div>
  );
}
