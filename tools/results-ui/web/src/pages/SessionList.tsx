import { useEffect, useState } from "preact/hooks";
import {
  apiGet,
  formatMs,
  formatTime,
  statusLabel,
  statusTone,
} from "../lib/api";

type Session = {
  id: string;
  targetPackage: string | null;
  startedAtMs: number;
  endedAtMs: number | null;
  status: string;
  eventCount: number;
  avgLatencyMs: number | null;
  hungCount: number;
};

type Props = {
  base: string;
};

export function SessionList({ base }: Props) {
  const [packages, setPackages] = useState<string[]>([]);
  const [sessions, setSessions] = useState<Session[]>([]);
  const [pkg, setPkg] = useState("");
  const [status, setStatus] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  async function load(nextPkg = pkg, nextStatus = status) {
    setLoading(true);
    setError(null);
    try {
      const q = new URLSearchParams();
      if (nextPkg) q.set("package", nextPkg);
      if (nextStatus) q.set("status", nextStatus);
      const qs = q.toString() ? `?${q}` : "";
      const data = await apiGet<{ sessions: Session[] }>(`/sessions${qs}`);
      setSessions(data.sessions);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Не удалось загрузить");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    apiGet<{ packages: string[] }>("/packages")
      .then((d) => setPackages(d.packages))
      .catch(() => undefined);
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  return (
    <div>
      <header class="topbar">
        <div class="brand">
          App Observer <span>· результаты</span>
        </div>
      </header>

      <form
        class="filters"
        onSubmit={(e) => {
          e.preventDefault();
          load();
        }}
      >
        <div class="field">
          <label for="pkg">Приложение</label>
          <select
            id="pkg"
            value={pkg}
            onChange={(e) => setPkg((e.target as HTMLSelectElement).value)}
          >
            <option value="">Все</option>
            {packages.map((p) => (
              <option key={p} value={p}>
                {p}
              </option>
            ))}
          </select>
        </div>
        <div class="field">
          <label for="status">Статус</label>
          <select
            id="status"
            value={status}
            onChange={(e) => setStatus((e.target as HTMLSelectElement).value)}
          >
            <option value="">Все</option>
            <option value="ENDED">Завершён</option>
            <option value="ACTIVE">Активен</option>
            <option value="ERROR">Ошибка</option>
          </select>
        </div>
        <button class="btn" type="submit">
          Показать
        </button>
      </form>

      {loading && <p class="loading">Загрузка…</p>}
      {error && <p class="error">{error}</p>}
      {!loading && !error && sessions.length === 0 && (
        <p class="empty">Прогонов нет</p>
      )}

      <div class="session-list">
        {sessions.map((s) => (
          <a
            class="session-card"
            href={`${base}/session/${encodeURIComponent(s.id)}`}
            key={s.id}
          >
            <div class="session-card__top">
              <div class="pkg">{s.targetPackage || "без пакета"}</div>
              <span class={`badge ${statusTone(s.status)}`}>{statusLabel(s.status)}</span>
            </div>
            <div class="meta">
              <span>{formatTime(s.startedAtMs)}</span>
              <span>{s.eventCount} соб.</span>
              <span>ср. {formatMs(s.avgLatencyMs)}</span>
              {s.hungCount > 0 && <span class="badge bad">зависаний: {s.hungCount}</span>}
            </div>
          </a>
        ))}
      </div>
    </div>
  );
}
