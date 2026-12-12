import { formatMs, formatTime } from "../lib/api";

type Item = {
  id: string;
  timestampMs: number;
  type: string;
  gesture: string;
  gestureLabel: string;
  source: string;
  latencyMs: number | null;
  hung: boolean | null;
  payload: Record<string, unknown>;
};

type Props = {
  items: Item[];
};

function dotClass(item: Item): string {
  if (item.type === "latency" || item.type === "ui_latency") {
    return item.hung ? "error" : "latency";
  }
  if (item.type === "session_error") return "error";
  return item.gesture || "other";
}

export function Timeline({ items }: Props) {
  if (!items.length) return <p class="empty">Событий нет</p>;

  return (
    <div class="timeline" role="list">
      {items.map((item) => {
        const screen =
          typeof item.payload.screenClass === "string"
            ? item.payload.screenClass
            : typeof item.payload.className === "string"
              ? item.payload.className
              : null;
        return (
          <div class="tl-item" role="listitem" key={item.id}>
            <div class={`tl-dot ${dotClass(item)}`} aria-hidden="true" />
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
                  <span class={`badge ${item.hung ? "bad" : "ok"}`}>{formatMs(item.latencyMs)}</span>
                )}
                {item.hung && <span class="badge bad">зависание</span>}
              </div>
              <div class="tl-sub">
                {formatTime(item.timestampMs)} · {item.source}
                {screen ? ` · ${screen}` : ""}
                {item.type !== item.gestureLabel ? ` · ${item.type}` : ""}
              </div>
            </div>
          </div>
        );
      })}
    </div>
  );
}
