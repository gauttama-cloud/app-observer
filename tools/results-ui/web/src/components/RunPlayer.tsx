import { useEffect, useMemo, useState } from "preact/hooks";
import { formatMs, formatTime } from "../lib/api";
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
};

type Props = {
  frames: Frame[];
  cues: Cue[];
  markers: Marker[];
  mode: "frames" | "reconstructed";
  note: string;
  apiBase: string;
  token: string;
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
  onTimeChange,
}: Props) {
  const times = useMemo(() => {
    if (frames.length) return frames.map((f) => f.timestampMs);
    return cues.map((c) => c.timestampMs);
  }, [frames, cues]);

  const minT = times[0] ?? 0;
  const maxT = times[times.length - 1] ?? minT;
  const [t, setT] = useState(minT);
  const [playing, setPlaying] = useState(false);

  useEffect(() => {
    setT(minT);
  }, [minT]);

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

  const hungNear = markers.some(
    (m) => m.hung && Math.abs(m.timestampMs - t) < 400,
  );

  return (
    <div class="player">
      <PhoneScreen
        mode={mode}
        note={note}
        frame={frame}
        cue={cue}
        apiBase={apiBase}
        token={token}
      />

      <div class="scrubber" aria-label="Перемотка прогона">
        <div class="scrubber__track">
          <input
            type="range"
            min={minT}
            max={Math.max(minT + 1, maxT)}
            value={t}
            onInput={(e) => setT(Number((e.target as HTMLInputElement).value))}
          />
          <div class="scrubber__marks">
            {markers
              .filter((m) => m.hung)
              .map((m) => (
                <span
                  key={`h-${m.timestampMs}`}
                  class="scrubber__hang"
                  style={{
                    left: `${((m.timestampMs - minT) / Math.max(1, maxT - minT)) * 100}%`,
                  }}
                  title={`Зависание ${formatMs(m.latencyMs)}`}
                />
              ))}
          </div>
        </div>
        <div class="player__controls">
          <button class="btn secondary" type="button" onClick={() => setPlaying((p) => !p)}>
            {playing ? "Пауза" : "Смотреть"}
          </button>
          <span class="meta">
            {formatTime(t)}
            {hungNear ? " · зависание" : ""}
            {frame?.screenClass || cue?.screenClass
              ? ` · ${frame?.screenClass || cue?.screenClass}`
              : ""}
          </span>
        </div>
      </div>
    </div>
  );
}
