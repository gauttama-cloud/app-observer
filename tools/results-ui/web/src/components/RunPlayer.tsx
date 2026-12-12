import { useEffect, useMemo, useState } from "preact/hooks";
import { formatMs, formatTime } from "../lib/api";
import {
  formatSkippedSecondsRu,
  nextSkipTarget,
  prevSkipTarget,
  SKIP_PAUSE_GAP_MS,
  type NavPoint,
} from "../lib/playerNav";
import { PhoneScreen } from "./PhoneScreen";

type Frame = {
  id: string;
  timestampMs: number;
  imagePath: string;
  screenClass: string | null;
};

type Cue = { timestampMs: number; screenClass: string; packageName: string | null };

type Marker = {
  timestampMs: number;
  hung?: boolean | null;
  label?: string;
  latencyMs?: number | null;
  kind?: "gesture" | "hung" | "other";
};

type Props = {
  frames: Frame[];
  cues: Cue[];
  markers: Marker[];
  mode: "frames" | "reconstructed";
  note: string;
  apiBase: string;
  token: string;
  idleGapMs?: number;
  cursorMs?: number | null;
  onTimeChange?: (t: number) => void;
};

export function RunPlayer({
  frames,
  cues,
  markers,
  mode,
  note,
  apiBase,
  token,
  idleGapMs = SKIP_PAUSE_GAP_MS,
  cursorMs = null,
  onTimeChange,
}: Props) {
  const times = useMemo(() => {
    if (frames.length) return frames.map((f) => f.timestampMs);
    return cues.map((c) => c.timestampMs);
  }, [frames, cues]);

  const minT = times[0] ?? markers[0]?.timestampMs ?? 0;
  const maxT =
    Math.max(
      times[times.length - 1] ?? minT,
      markers[markers.length - 1]?.timestampMs ?? minT,
    ) || minT;
  const span = Math.max(1, maxT - minT);

  const [t, setT] = useState(minT);
  const [playing, setPlaying] = useState(false);
  /** Подпись после «Пропуск паузы»: сколько секунд перемотали. */
  const [lastSkipLabel, setLastSkipLabel] = useState<string | null>(null);

  useEffect(() => {
    setT(minT);
  }, [minT]);

  useEffect(() => {
    if (cursorMs != null && Number.isFinite(cursorMs)) {
      setT(Math.min(maxT, Math.max(minT, cursorMs)));
    }
  }, [cursorMs, minT, maxT]);

  useEffect(() => {
    onTimeChange?.(t);
  }, [t]);

  useEffect(() => {
    if (!playing || maxT <= minT) return;
    const id = window.setInterval(() => {
      setT((prev) => {
        const next = prev + 200;
        if (next >= maxT) {
          setPlaying(false);
          return maxT;
        }
        return next;
      });
    }, 200);
    return () => clearInterval(id);
  }, [playing, minT, maxT]);

  const frame =
    frames.length === 0
      ? null
      : frames.reduce((best, f) => (f.timestampMs <= t ? f : best), frames[0]);

  const cue =
    cues.length === 0
      ? null
      : cues.reduce((best, c) => (c.timestampMs <= t ? c : best), cues[0]);

  const activeMarker = useMemo(() => {
    const near = markers
      .filter((m) => Math.abs(m.timestampMs - t) <= 600)
      .sort((a, b) => Math.abs(a.timestampMs - t) - Math.abs(b.timestampMs - t));
    return near[0] ?? null;
  }, [markers, t]);

  const hungNear = Boolean(activeMarker?.hung);

  const navPoints: NavPoint[] = useMemo(() => {
    const pts: NavPoint[] = [];
    for (const f of frames) pts.push({ timestampMs: f.timestampMs, kind: "frame" });
    for (const c of cues) pts.push({ timestampMs: c.timestampMs, kind: "other" });
    for (const m of markers) {
      pts.push({
        timestampMs: m.timestampMs,
        kind: m.hung ? "hung" : m.kind === "gesture" ? "gesture" : "other",
      });
    }
    return pts;
  }, [frames, cues, markers]);

  function skipNext() {
    const next = nextSkipTarget(t, navPoints, idleGapMs);
    if (next != null) {
      setPlaying(false);
      setLastSkipLabel(formatSkippedSecondsRu(next - t));
      setT(next);
    }
  }

  function skipPrev() {
    const prev = prevSkipTarget(t, navPoints);
    if (prev != null) {
      setPlaying(false);
      setLastSkipLabel(null);
      setT(prev);
    }
  }

  const pct = (ms: number) => `${((ms - minT) / span) * 100}%`;

  // Тайминги: скриншот → ближайший жест → delay (latency) → duration до следующего жеста
  const timingRows = useMemo(() => {
    const gestures = markers
      .filter((m) => m.kind === "gesture" || m.hung)
      .sort((a, b) => a.timestampMs - b.timestampMs);
    return gestures.slice(0, 40).map((g, i) => {
      const shot =
        frames.length === 0
          ? null
          : frames.reduce((best, f) => (f.timestampMs <= g.timestampMs ? f : best), frames[0]);
      const next = gestures[i + 1];
      const durationMs = next ? Math.max(0, next.timestampMs - g.timestampMs) : null;
      return {
        key: `${g.timestampMs}-${i}`,
        screenshotMs: shot?.timestampMs ?? null,
        tapMs: g.timestampMs,
        delayMs: g.latencyMs ?? null,
        durationMs,
        label: g.label || (g.hung ? "зависание" : "жест"),
        hung: Boolean(g.hung),
      };
    });
  }, [markers, frames]);

  return (
    <div class="player">
      <PhoneScreen
        mode={mode}
        note={note}
        frame={frame}
        cue={cue}
        apiBase={apiBase}
        token={token}
        overlay={
          activeMarker
            ? {
                hung: hungNear,
                latencyMs: activeMarker.latencyMs ?? null,
                label: activeMarker.label || null,
              }
            : null
        }
      />

      <div class="timing-scale" aria-label="Шкала таймингов прогона">
        <div class="timing-scale__bar">
          {frames.map((f) => (
            <span
              key={`f-${f.id}`}
              class="timing-scale__tick shot"
              style={{ left: pct(f.timestampMs) }}
              title={`Скрин ${formatTime(f.timestampMs)}`}
            />
          ))}
          {markers
            .filter((m) => m.kind === "gesture" || m.hung)
            .map((m, i) => (
              <button
                key={`m-${m.timestampMs}-${i}`}
                type="button"
                class={`timing-scale__tick tap ${m.hung ? "hung" : ""}`}
                style={{ left: pct(m.timestampMs) }}
                title={`${m.label || "жест"} · ${formatMs(m.latencyMs)}`}
                onClick={() => {
                  setPlaying(false);
                  setT(m.timestampMs);
                }}
              />
            ))}
          <span class="timing-scale__playhead" style={{ left: pct(t) }} />
        </div>
        <div class="timing-scale__legend">
          <span>
            <i class="lg shot" /> скриншот
          </span>
          <span>
            <i class="lg tap" /> нажатие
          </span>
          <span>
            <i class="lg hung" /> зависание
          </span>
          <span>задержка / длительность — в таблице ниже</span>
        </div>
      </div>

      <div class="scrubber" aria-label="Перемотка прогона">
        <div class="scrubber__track">
          <input
            type="range"
            min={minT}
            max={Math.max(minT + 1, maxT)}
            value={t}
            onInput={(e) => {
              setLastSkipLabel(null);
              setT(Number((e.target as HTMLInputElement).value));
            }}
          />
          <div class="scrubber__marks">
            {markers
              .filter((m) => m.hung)
              .map((m) => (
                <span
                  key={`h-${m.timestampMs}`}
                  class="scrubber__hang"
                  style={{ left: pct(m.timestampMs) }}
                  title={`Зависание ${formatMs(m.latencyMs)}`}
                />
              ))}
          </div>
        </div>
        <div class="player__controls">
          <button
            class="btn secondary"
            type="button"
            onClick={() => {
              setLastSkipLabel(null);
              setPlaying((p) => !p);
            }}
          >
            {playing ? "Пауза" : "Смотреть"}
          </button>
          <button class="btn secondary" type="button" onClick={skipPrev} title="К предыдущему жесту">
            ← Жест
          </button>
          <button
            class="btn secondary"
            type="button"
            onClick={skipNext}
            title="Пропуск паузы / к следующему жесту"
          >
            Пропуск паузы →
            {lastSkipLabel ? ` ${lastSkipLabel}` : ""}
          </button>
          <span class="meta">
            {formatTime(t)}
            {hungNear ? " · зависание" : ""}
            {activeMarker?.latencyMs != null ? ` · ${formatMs(activeMarker.latencyMs)}` : ""}
            {frame?.screenClass || cue?.screenClass
              ? ` · ${frame?.screenClass || cue?.screenClass}`
              : ""}
          </span>
        </div>
      </div>

      {timingRows.length > 0 && (
        <div class="table-wrap">
          <table class="data-table timing-table">
            <thead>
              <tr>
                <th>Действие</th>
                <th>Скриншот</th>
                <th>Нажатие</th>
                <th>Задержка</th>
                <th>Длительность</th>
              </tr>
            </thead>
            <tbody>
              {timingRows.map((row) => (
                <tr
                  key={row.key}
                  class={row.hung ? "row-hung" : undefined}
                  onClick={() => {
                    setPlaying(false);
                    setT(row.tapMs);
                  }}
                >
                  <td>{row.label}</td>
                  <td>{row.screenshotMs != null ? formatTime(row.screenshotMs) : "—"}</td>
                  <td>{formatTime(row.tapMs)}</td>
                  <td>{formatMs(row.delayMs)}</td>
                  <td>{formatMs(row.durationMs)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
