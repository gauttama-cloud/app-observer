import { useEffect, useState } from "preact/hooks";
import { apiGet, formatMs, statusLabel } from "../lib/api";

type Side = {
  id: string;
  targetPackage: string | null;
  status: string;
  deviceToken: string | null;
  durationMs: number | null;
  eventCount: number;
  gestureCount: number;
  avgLatencyMs: number | null;
  maxLatencyMs: number | null;
  hungCount: number;
  frameCount: number;
  success: boolean;
};

type Cmp = {
  left: Side;
  right: Side;
  delta: {
    avgLatencyMs: number | null;
    maxLatencyMs: number | null;
    hungCount: number;
    eventCount: number;
    gestureCount: number;
    frameCount: number;
  };
};

type Props = { base: string };

function readQuery(): { left: string; right: string } {
  const q = new URLSearchParams(window.location.search);
  return { left: q.get("left") || "", right: q.get("right") || "" };
}

export function Compare({ base }: Props) {
  const initial = readQuery();
  const [left, setLeft] = useState(initial.left);
  const [right, setRight] = useState(initial.right);
  const [data, setData] = useState<Cmp | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  async function run(l = left, r = right) {
    if (!l || !r) {
      setError("Укажите два id сессий");
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const cmp = await apiGet<Cmp>(
        `/sessions/compare?left=${encodeURIComponent(l)}&right=${encodeURIComponent(r)}`,
      );
      setData(cmp);
      const url = new URL(window.location.href);
      url.searchParams.set("left", l);
      url.searchParams.set("right", r);
      window.history.replaceState({}, "", url.toString());
    } catch (e) {
      setData(null);
      setError(e instanceof Error ? e.message : "Ошибка сравнения");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    if (initial.left && initial.right) run(initial.left, initial.right);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  return (
    <div>
      <header class="topbar">
        <a class="back-link" href={base || "/"}>
          ← К списку
        </a>
        <div class="brand">
          Сравнение <span>· двух прогонов</span>
        </div>
      </header>

      <form
        class="filters"
        onSubmit={(e) => {
          e.preventDefault();
          run();
        }}
      >
        <div class="field">
          <label for="left">Сессия A</label>
          <input id="left" value={left} onInput={(e) => setLeft((e.target as HTMLInputElement).value)} />
        </div>
        <div class="field">
          <label for="right">Сессия B</label>
          <input
            id="right"
            value={right}
            onInput={(e) => setRight((e.target as HTMLInputElement).value)}
          />
        </div>
        <button class="btn" type="submit">
          Сравнить
        </button>
      </form>

      {loading && <p class="loading">Сравнение…</p>}
      {error && <p class="error">{error}</p>}

      {data && (
        <div class="compare-grid">
          <SideCard title="A" side={data.left} base={base} />
          <SideCard title="B" side={data.right} base={base} />
          <section class="panel">
            <h2>Разница B − A</h2>
            <div class="meta">
              <span>ср. задержка {formatMs(data.delta.avgLatencyMs)}</span>
              <span>макс. {formatMs(data.delta.maxLatencyMs)}</span>
              <span>зависания {data.delta.hungCount}</span>
              <span>события {data.delta.eventCount}</span>
              <span>жесты {data.delta.gestureCount}</span>
              <span>кадры {data.delta.frameCount}</span>
            </div>
          </section>
        </div>
      )}
    </div>
  );
}

function SideCard({ title, side, base }: { title: string; side: Side; base: string }) {
  return (
    <section class="panel">
      <h2>
        {title}:{" "}
        <a href={`${base}/session/${encodeURIComponent(side.id)}`}>{side.id}</a>
      </h2>
      <div class="pkg">{side.targetPackage || "без пакета"}</div>
      <div class="meta" style={{ marginTop: "8px" }}>
        <span>{statusLabel(side.status)}</span>
        <span>{side.deviceToken || "устройство —"}</span>
        <span>длительность {formatMs(side.durationMs)}</span>
        <span>события {side.eventCount}</span>
        <span>жесты {side.gestureCount}</span>
        <span>ср. {formatMs(side.avgLatencyMs)}</span>
        <span>макс. {formatMs(side.maxLatencyMs)}</span>
        <span>зависания {side.hungCount}</span>
        <span>кадры {side.frameCount}</span>
        <span>{side.success ? "успех" : "есть проблемы"}</span>
      </div>
    </section>
  );
}
