import { formatMs, formatTime } from "../lib/api";

type Row = {
  gestureLabel: string;
  timestampMs: number;
  latencyMs: number | null;
  hung: boolean;
  screenClass: string | null;
  operatorActionId: string | null;
};

type Props = { rows: Row[] };

export function TapLatencyTable({ rows }: Props) {
  if (!rows.length) return <p class="empty">Жестов с привязкой нет</p>;
  return (
    <div class="table-wrap">
      <table class="data-table">
        <thead>
          <tr>
            <th>Время</th>
            <th>Жест</th>
            <th>Задержка</th>
            <th>Экран</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r, i) => (
            <tr key={`${r.timestampMs}-${i}`} class={r.hung ? "row-hung" : undefined}>
              <td>{formatTime(r.timestampMs)}</td>
              <td>{r.gestureLabel}</td>
              <td>
                {formatMs(r.latencyMs)}
                {r.hung ? " · зависание" : ""}
              </td>
              <td>{r.screenClass || "—"}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
