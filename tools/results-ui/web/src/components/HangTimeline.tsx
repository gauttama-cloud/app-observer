import { formatMs, formatTime } from "../lib/api";

type Alert = {
  kind: string;
  label: string;
  severity: "warn" | "bad";
  detail: string;
  gapMs?: number;
};

type Item = {
  id: string;
  timestampMs: number;
  type: string;
  gestureLabel: string;
  gesture: string;
  latencyMs: number | null;
  hung: boolean | null;
  source: string;
  payload: Record<string, unknown>;
  alerts?: Alert[];
};

type Props = {
  items: Item[];
  cursorMs?: number | null;
  onSelect?: (timestampMs: number) => void;
};

function isHung(item: Item): boolean {
  return item.hung === true || item.type === "session_error";
}

function hasAlert(item: Item): boolean {
  return (item.alerts?.length ?? 0) > 0;
}

export function HangTimeline({ items, cursorMs, onSelect }: Props) {
  if (!items.length) return <p class="empty">Событий нет</p>;
  return (
    <div class="timeline" role="list">
      {items.map((item) => {
        const hung = isHung(item);
        const alerted = hasAlert(item);
        const active = cursorMs != null && Math.abs(item.timestampMs - cursorMs) < 350;
        const screen =
          typeof item.payload.screenClass === "string"
            ? item.payload.screenClass
            : typeof item.payload.className === "string"
              ? item.payload.className
              : null;
        return (
          <button
            type="button"
            class={`tl-item tl-btn ${hung || alerted ? "tl-hung" : ""} ${active ? "tl-active" : ""}`}
            role="listitem"
            key={item.id}
            onClick={() => onSelect?.(item.timestampMs)}
          >
            <div
              class={`tl-dot ${hung || item.alerts?.some((a) => a.kind === "error_screen") ? "error" : alerted ? "latency" : item.gesture || "other"}`}
              aria-hidden="true"
            />
            <div class="tl-body">
              <div class="tl-title">
                <span>
                  {item.type === "latency" || item.type === "ui_latency"
                    ? "Задержка"
                    : item.gesture !== "other"
                      ? item.gestureLabel
                      : item.type}
                </span>
                {item.latencyMs != null && (
                  <span class={`badge ${hung ? "bad" : "ok"}`}>{formatMs(item.latencyMs)}</span>
                )}
                {hung && <span class="badge bad">зависание</span>}
                {item.alerts?.map((a) => (
                  <span class={`badge ${a.severity === "bad" ? "bad" : "warn"}`} key={a.kind + a.detail}>
                    {a.label}
                  </span>
                ))}
              </div>
              <div class="tl-sub">
                {formatTime(item.timestampMs)} · {item.source}
                {screen ? ` · ${screen}` : ""}
                {item.alerts?.length
                  ? ` · ${item.alerts.map((a) => a.detail).join("; ")}`
                  : ""}
              </div>
            </div>
          </button>
        );
      })}
    </div>
  );
}
