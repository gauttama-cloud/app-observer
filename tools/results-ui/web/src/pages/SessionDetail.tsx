import { useEffect, useState } from "preact/hooks";
import { LatencyChart } from "../components/LatencyChart";
import { Timeline } from "../components/Timeline";
import {
  apiGet,
  formatMs,
  formatTime,
  statusLabel,
  statusTone,
} from "../lib/api";

type Detail = {
  session: {
    id: string;
    targetPackage: string | null;
    startedAtMs: number;
    endedAtMs: number | null;
    status: string;
  };
  apps: string[];
  gestures: { kind: string; label: string; count: number }[];
  timeline: Array<{
    id: string;
    timestampMs: number;
    type: string;
    gesture: string;
    gestureLabel: string;
    source: string;
    latencyMs: number | null;
    hung: boolean | null;
    payload: Record<string, unknown>;
  }>;
  latency: Array<{ timestampMs: number; latencyMs: number; hung: boolean }>;
  stats: {
    eventCount: number;
    gestureCount: number;
    avgLatencyMs: number | null;
    maxLatencyMs: number | null;
    hungCount: number;
    success: boolean;
  };
};

type Props = {
  id: string;
  base: string;
};

export function SessionDetail({ id, base }: Props) {
  const [data, setData] = useState<Detail | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setData(null);
    setError(null);
    apiGet<Detail>(`/sessions/${encodeURIComponent(id)}`)
      .then(setData)
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, [id]);

  if (error) {
    return (
      <div>
        <a class="back-link" href={base || "/"}>
          ← К списку
        </a>
        <p class="error">{error}</p>
      </div>
    );
  }

  if (!data) return <p class="loading">Загрузка прогона…</p>;

  const { session, apps, gestures, timeline, latency, stats } = data;

  return (
    <div>
      <header class="topbar">
        <a class="back-link" href={base || "/"}>
          ← К списку
        </a>
        <div class="brand">
          Прогон <span>· {session.id}</span>
        </div>
      </header>

      <div class="panel">
        <div class="session-card__top">
          <div class="pkg">{session.targetPackage || "без пакета"}</div>
          <span class={`badge ${statusTone(session.status)}`}>
            {statusLabel(session.status)}
          </span>
        </div>
        <div class="meta" style={{ marginTop: "10px" }}>
          <span>старт {formatTime(session.startedAtMs)}</span>
          <span>конец {formatTime(session.endedAtMs)}</span>
          <span class={`badge ${stats.success ? "ok" : "bad"}`}>
            {stats.success ? "успех" : "есть ошибки / зависания"}
          </span>
        </div>
      </div>

      <div class="grid-stats">
        <div class="stat">
          <div class="stat__label">События</div>
          <div class="stat__value">{stats.eventCount}</div>
        </div>
        <div class="stat">
          <div class="stat__label">Жесты</div>
          <div class="stat__value">{stats.gestureCount}</div>
        </div>
        <div class="stat">
          <div class="stat__label">Средняя задержка</div>
          <div class="stat__value">{formatMs(stats.avgLatencyMs)}</div>
        </div>
        <div class="stat">
          <div class="stat__label">Макс. задержка</div>
          <div class="stat__value">{formatMs(stats.maxLatencyMs)}</div>
        </div>
      </div>

      <section class="panel">
        <h2>Приложения</h2>
        <div class="chip-row">
          {apps.map((a) => (
            <span class="chip" key={a}>
              {a}
            </span>
          ))}
        </div>
      </section>

      <section class="panel">
        <h2>Жесты</h2>
        {gestures.length === 0 ? (
          <p class="empty">Жестов не зафиксировано</p>
        ) : (
          <div class="chip-row">
            {gestures.map((g) => (
              <span class={`chip ${g.kind}`} key={g.kind}>
                {g.label}: {g.count}
              </span>
            ))}
          </div>
        )}
      </section>

      <section class="panel">
        <h2>Задержки интерфейса</h2>
        <LatencyChart points={latency} />
      </section>

      <section class="panel">
        <h2>Таймлайн</h2>
        <Timeline items={timeline} />
      </section>
    </div>
  );
}
