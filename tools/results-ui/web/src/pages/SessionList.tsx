import { useEffect, useMemo, useState } from "preact/hooks";
import { LossCalculator } from "../components/LossCalculator";
import {
  apiGet,
  formatMs,
  formatTime,
  statusLabel,
  statusTone,
  token,
} from "../lib/api";

type Session = {
  id: string;
  targetPackage: string | null;
  startedAtMs: number;
  endedAtMs: number | null;
  status: string;
  deviceToken: string | null;
  eventCount: number;
  avgLatencyMs: number | null;
  hungCount: number;
  frameCount: number;
  tapCount: number;
  previewFrameId: string | null;
  previewImagePath: string | null;
};

const apiBase = (import.meta.env.BASE_URL || "/").replace(/\/$/, "");

type Props = { base: string };

export function SessionList({ base }: Props) {
  const [packages, setPackages] = useState<string[]>([]);
  const [devices, setDevices] = useState<string[]>([]);
  const [eventTypes, setEventTypes] = useState<string[]>([]);
  const [sessions, setSessions] = useState<Session[]>([]);
  const [pkg, setPkg] = useState("");
  const [status, setStatus] = useState("");
  const [device, setDevice] = useState("");
  const [sessionQ, setSessionQ] = useState("");
  const [eventType, setEventType] = useState("");
  const [fromLocal, setFromLocal] = useState("");
  const [toLocal, setToLocal] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  async function load() {
    setLoading(true);
    setError(null);
    try {
      const q = new URLSearchParams();
      if (pkg) q.set("package", pkg);
      if (status) q.set("status", status);
      if (device) q.set("device", device);
      if (sessionQ) q.set("session", sessionQ);
      if (eventType) q.set("eventType", eventType);
      if (fromLocal) q.set("fromMs", String(new Date(fromLocal).getTime()));
      if (toLocal) q.set("toMs", String(new Date(toLocal).getTime()));
      const qs = q.toString() ? `?${q}` : "";
      const data = await apiGet<{ sessions: Session[] }>(`/sessions${qs}`);
      setSessions(data.sessions);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Не удалось загрузить");
    } finally {
      setLoading(false);
    }
  }

  const filterQuery = useMemo(() => {
    const q = new URLSearchParams();
    if (pkg) q.set("package", pkg);
    if (status) q.set("status", status);
    if (device) q.set("device", device);
    if (sessionQ) q.set("session", sessionQ);
    if (eventType) q.set("eventType", eventType);
    if (fromLocal) q.set("fromMs", String(new Date(fromLocal).getTime()));
    if (toLocal) q.set("toMs", String(new Date(toLocal).getTime()));
    return q.toString();
  }, [pkg, status, device, sessionQ, eventType, fromLocal, toLocal]);

  useEffect(() => {
    apiGet<{ packages: string[] }>("/packages")
      .then((d) => setPackages(d.packages))
      .catch(() => undefined);
    apiGet<{ devices: string[] }>("/devices")
      .then((d) => setDevices(d.devices))
      .catch(() => undefined);
    apiGet<{ types: string[] }>("/event-types")
      .then((d) => setEventTypes(d.types))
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
        <a class="back-link" href={`${base}/settings`}>
          Настройки
        </a>
        <a class="back-link" href={`${base}/compare`}>
          Сравнение прогонов
        </a>
        <button
          class="btn"
          type="button"
          onClick={() => {
            const q = new URLSearchParams(filterQuery);
            try {
              const rate = localStorage.getItem("ao_results_hourly_rate_rub");
              const day = localStorage.getItem("ao_results_work_day_hours");
              const month = localStorage.getItem("ao_results_work_days_month");
              if (rate) q.set("hourlyRate", rate);
              if (day) q.set("workDayHours", day);
              if (month) q.set("workDaysPerMonth", month);
            } catch {
              /* ignore */
            }
            const t = token();
            if (t) q.set("token", t);
            const qs = q.toString() ? `?${q}` : "";
            window.open(`${base}/api/report.html${qs}`, "_blank", "noopener,noreferrer");
          }}
        >
          Автоотчёт
        </button>
      </header>

      <form
        class="filters filters-wide"
        onSubmit={(e) => {
          e.preventDefault();
          load();
        }}
      >
        <div class="field">
          <label for="pkg">Приложение</label>
          <select id="pkg" value={pkg} onChange={(e) => setPkg((e.target as HTMLSelectElement).value)}>
            <option value="">Все</option>
            {packages.map((p) => (
              <option key={p} value={p}>
                {p}
              </option>
            ))}
          </select>
        </div>
        <div class="field">
          <label for="device">Устройство</label>
          <select
            id="device"
            value={device}
            onChange={(e) => setDevice((e.target as HTMLSelectElement).value)}
          >
            <option value="">Все</option>
            {devices.map((d) => (
              <option key={d} value={d}>
                {d}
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
        <div class="field">
          <label for="eventType">Тип события</label>
          <select
            id="eventType"
            value={eventType}
            onChange={(e) => setEventType((e.target as HTMLSelectElement).value)}
          >
            <option value="">Все</option>
            {eventTypes.map((t) => (
              <option key={t} value={t}>
                {t}
              </option>
            ))}
          </select>
        </div>
        <div class="field">
          <label for="session">Сессия (фрагмент id)</label>
          <input
            id="session"
            value={sessionQ}
            onInput={(e) => setSessionQ((e.target as HTMLInputElement).value)}
            placeholder="demo-results-"
          />
        </div>
        <div class="field">
          <label for="from">С</label>
          <input
            id="from"
            type="datetime-local"
            value={fromLocal}
            onInput={(e) => setFromLocal((e.target as HTMLInputElement).value)}
          />
        </div>
        <div class="field">
          <label for="to">По</label>
          <input
            id="to"
            type="datetime-local"
            value={toLocal}
            onInput={(e) => setToLocal((e.target as HTMLInputElement).value)}
          />
        </div>
        <button class="btn" type="submit">
          Показать
        </button>
      </form>

      <LossCalculator filterQuery={filterQuery} />

      {loading && <p class="loading">Загрузка…</p>}
      {error && <p class="error">{error}</p>}
      {!loading && !error && sessions.length === 0 && <p class="empty">Прогонов нет</p>}

      <div class="session-list">
        {sessions.map((s) => {
          const qs = token() ? `?token=${encodeURIComponent(token())}` : "";
          const thumb =
            s.previewImagePath != null
              ? `${apiBase}/api${s.previewImagePath}${qs}`
              : null;
          return (
            <a
              class="session-card session-card--media"
              href={`${base}/session/${encodeURIComponent(s.id)}`}
              key={s.id}
            >
              <div class="session-card__preview" aria-hidden={thumb ? undefined : true}>
                {thumb ? (
                  <img src={thumb} alt="" loading="lazy" />
                ) : (
                  <div class="session-card__preview-empty">
                    {s.frameCount > 0 ? "кадры" : "без кадров"}
                  </div>
                )}
              </div>
              <div class="session-card__body">
                <div class="session-card__top">
                  <div class="pkg">{s.targetPackage || "без пакета"}</div>
                  <span class={`badge ${statusTone(s.status)}`}>{statusLabel(s.status)}</span>
                </div>
                <div class="meta">
                  <span>{formatTime(s.startedAtMs)}</span>
                  <span>{s.tapCount} тап.</span>
                  <span>ср. {formatMs(s.avgLatencyMs)}</span>
                  <span>{s.eventCount} соб.</span>
                  <span>кадров {s.frameCount}</span>
                  {s.deviceToken && <span>{s.deviceToken}</span>}
                  {s.hungCount > 0 && <span class="badge bad">зависаний: {s.hungCount}</span>}
                </div>
                <div class="session-card__watch">Смотреть видео →</div>
              </div>
            </a>
          );
        })}
      </div>
    </div>
  );
}
