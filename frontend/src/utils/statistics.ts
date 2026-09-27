export function formatPercent(value: number | null | undefined): string {
  return value != null && Number.isFinite(value) ? `${value.toFixed(1)}%` : "—";
}
