import { useEffect, useState } from "preact/hooks";
import { Heatmap } from "../components/Heatmap";
import { HangTimeline } from "../components/HangTimeline";
import { LatencyChart } from "../components/LatencyChart";
import { RunPlayer } from "../components/RunPlayer";
import { TapLatencyTable } from "../components/TapLatencyTable";
import {
  apiGet,
  formatMs,
  formatTime,
  statusLabel,
  statusTone,
  token,
} from "../lib/api";

type Detail = {
  session: {
    id: string;
    targetPackage: string | null;
    startedAtMs: number;
    endedAtMs: number | null;
    status: string;
    deviceToken: string | null;
    durationMs: number | null;
    aiAnalysisOptIn?: boolean | null;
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
  tapLatencies: Array<{
    gestureLabel: string;
    timestampMs: number;
    latencyMs: number | null;
    hung: boolean;
    screenClass: string | null;
    operatorActionId: string | null;
  }>;
  heatmap: Array<{ x: number; y: number; weight: number; screenClass: string | null }>;
  frames: Array<{
    id: string;
    timestampMs: number;
    imagePath: string;
    screenClass: string | null;
  }>;
  screenCues: Array<{ timestampMs: number; screenClass: string; packageName: string | null }>;
  live: { hasFrames: boolean; mode: "frames" | "reconstructed"; note: string };
  stats: {
    eventCount: number;
    gestureCount: number;
    avgLatencyMs: number | null;
    maxLatencyMs: number | null;
    hungCount: number;
    frameCount: number;
    success: boolean;
  };
};

type Props = { id: string; base: string };

const apiBase = (import.meta.env.BASE_URL || "/").replace(/\/$/, "");

export function SessionDetail({ id, base }: Props) {
  const [data, setData] = useState<Detail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [cursorMs, setCursorMs] = useState<number | null>(null);

  useEffect(() => {
    setData(null);
    setError(null);
    apiGet<Detail>(`/sessions/${encodeURIComponent(id)}`)
      .then(setData)
      .catch((e) => setError(e instanceof Error ? e.message : "Ошибка"));
  }, [id]);

  // Live poll для активных сессий
  useEffect(() => {
    if (!data) return;
    const st = data.session.status.toUpperCase();
    if (st !== "ACTIVE" && st !== "RUNNING") return;
    const t = window.setInterval(() => {
      apiGet<Detail>(`/sessions/${encodeURIComponent(id)}`)
        .then(setData)
        .catch(() => undefined);
    }, 2000);
    return () => clearInterval(t);
  }, [id, data?.session.status]);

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

  const { session, apps, gestures, timeline, latency, tapLatencies, heatmap, frames, screenCues, live, stats } =
    data;

  return (
    <div>
      <header class="topbar">
        <a class="back-link" href={base || "/"}>
          ← К списку
        </a>
        <div class="brand">
          Прогон <span>· {session.id}</span>
        </div>
        <a class="back-link" href={`${base}/compare?left=${encodeURIComponent(session.id)}`}>
          Сравнить
        </a>
      </header>

      <section class="panel">
        <h2>Метаданные сессии</h2>
        <div class="session-card__top">
          <div class="pkg">{session.targetPackage || "без пакета"}</div>
          <span class={`badge ${statusTone(session.status)}`}>{statusLabel(session.status)}</span>
        </div>
        <div class="meta" style={{ marginTop: "10px" }}>
          <span>старт {formatTime(session.startedAtMs)}</span>
          <span>конец {formatTime(session.endedAtMs)}</span>
          <span>длительность {formatMs(session.durationMs)}</span>
          <span>устройство {session.deviceToken || "—"}</span>
          <span>ИИ-анализ {session.aiAnalysisOptIn ? "вкл" : "выкл"}</span>
          <span class={`badge ${stats.success ? "ok" : "bad"}`}>
            {stats.success ? "успех" : "есть ошибки / зависания"}
          </span>
          <span>кадров {stats.frameCount}</span>
        </div>
      </section>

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
          <div class="stat__label">Зависания</div>
          <div class="stat__value">{stats.hungCount}</div>
        </div>
      </div>

      <section class="panel">
        <h2>Экран и видео прогона</h2>
        <RunPlayer
          frames={frames}
          cues={screenCues}
          markers={timeline.map((t) => ({
            timestampMs: t.timestampMs,
            hung: t.hung,
            latencyMs: t.latencyMs,
          }))}
          mode={live.mode}
          note={live.note}
          apiBase={apiBase}
          token={token()}
          onTimeChange={setCursorMs}
        />
      </section>

      <section class="panel">
        <h2>Задержка на каждый жест</h2>
        <TapLatencyTable rows={tapLatencies} />
      </section>

      <section class="panel">
        <h2>Задержки интерфейса</h2>
        <LatencyChart points={latency} />
      </section>

      <section class="panel">
        <h2>Тепловая карта касаний</h2>
        <Heatmap points={heatmap} />
      </section>

      <section class="panel">
        <h2>Приложения и жесты</h2>
        <div class="chip-row">
          {apps.map((a) => (
            <span class="chip" key={a}>
              {a}
            </span>
          ))}
        </div>
        <div class="chip-row" style={{ marginTop: "10px" }}>
          {gestures.map((g) => (
            <span class={`chip ${g.kind}`} key={g.kind}>
              {g.label}: {g.count}
            </span>
          ))}
        </div>
      </section>

      <section class="panel">
        <h2>Таймлайн (зависания подсвечены)</h2>
        <HangTimeline items={timeline} cursorMs={cursorMs} onSelect={setCursorMs} />
      </section>
    </div>
  );
}
