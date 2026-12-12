import { useEffect, useMemo, useState } from "preact/hooks";
import { apiGet, formatMs } from "../lib/api";

const LS_RATE = "ao_results_hourly_rate_rub";
const LS_DAY = "ao_results_work_day_hours";
const LS_MONTH = "ao_results_work_days_month";

type LossEstimate = {
  estimate: true;
  params: { hourlyRateRub: number; workDayHours: number; workDaysPerMonth: number };
  metrics: {
    sessionCount: number;
    recordedMs: number;
    hangWasteMs: number;
    totalLatencyMs: number;
    avgLatencyMs: number | null;
    hungCount: number;
  };
  hangRate: number | null;
  sessionPeriod: Period;
  workDay: Period;
  workMonth: Period;
  latencyOnlySessionPeriod: Period;
  formulaRu: string[];
  assumptionsRu: string[];
};

type Period = {
  wasteMs: number;
  wasteHours: number;
  companyRub: number;
  personRub: number;
  personHours: number;
};

type Report = { loss: LossEstimate };

type Props = {
  /** Query string without leading ? (package=…&device=…) */
  filterQuery: string;
};

function readNum(key: string, fallback: number): number {
  try {
    const v = localStorage.getItem(key);
    if (v == null || v === "") return fallback;
    const n = Number(v);
    return Number.isFinite(n) ? n : fallback;
  } catch {
    return fallback;
  }
}

function fmtRub(v: number): string {
  return `${Math.round(v).toLocaleString("ru-RU")} ₽`;
}

function fmtHours(v: number): string {
  if (v < 1 / 60) return `${Math.round(v * 3_600_000)} мс`;
  if (v < 1) return `${Math.round(v * 60)} мин`;
  return `${v.toFixed(2)} ч`;
}

export function LossCalculator({ filterQuery }: Props) {
  const [rate, setRate] = useState(() => readNum(LS_RATE, 100));
  const [dayH, setDayH] = useState(() => readNum(LS_DAY, 8));
  const [monthD, setMonthD] = useState(() => readNum(LS_MONTH, 21));
  const [loss, setLoss] = useState<LossEstimate | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const qs = useMemo(() => {
    const p = new URLSearchParams(filterQuery);
    p.set("hourlyRate", String(rate));
    p.set("workDayHours", String(dayH));
    p.set("workDaysPerMonth", String(monthD));
    return p.toString();
  }, [filterQuery, rate, dayH, monthD]);

  useEffect(() => {
    try {
      localStorage.setItem(LS_RATE, String(rate));
      localStorage.setItem(LS_DAY, String(dayH));
      localStorage.setItem(LS_MONTH, String(monthD));
    } catch {
      /* ignore */
    }
  }, [rate, dayH, monthD]);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    apiGet<Report>(`/report?${qs}`)
      .then((r) => {
        if (!cancelled) setLoss(r.loss);
      })
      .catch((e) => {
        if (!cancelled) setError(e instanceof Error ? e.message : "Ошибка расчёта");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [qs]);

  return (
    <section class="panel loss-panel">
      <h2>
        Калькулятор потерь <span class="badge warn">оценка</span>
      </h2>
      <p class="hint">
        По реальным метрикам из БД (только чтение) с учётом текущих фильтров. Ставка хранится в
        браузере.
      </p>
      <div class="filters filters-wide" style={{ marginBottom: "12px" }}>
        <div class="field">
          <label for="rate">Стоимость человеко-часа, ₽</label>
          <input
            id="rate"
            type="number"
            min={0}
            step={1}
            value={rate}
            onInput={(e) => setRate(Number((e.target as HTMLInputElement).value) || 0)}
          />
        </div>
        <div class="field">
          <label for="dayh">Рабочий день, ч</label>
          <input
            id="dayh"
            type="number"
            min={1}
            max={24}
            step={0.5}
            value={dayH}
            onInput={(e) => setDayH(Number((e.target as HTMLInputElement).value) || 8)}
          />
        </div>
        <div class="field">
          <label for="monthd">Рабочих дней в месяце</label>
          <input
            id="monthd"
            type="number"
            min={1}
            max={31}
            value={monthD}
            onInput={(e) => setMonthD(Number((e.target as HTMLInputElement).value) || 21)}
          />
        </div>
      </div>

      {loading && <p class="loading">Считаем…</p>}
      {error && <p class="error">{error}</p>}

      {loss && (
        <>
          <div class="meta" style={{ marginBottom: "10px" }}>
            <span>сессий {loss.metrics.sessionCount}</span>
            <span>зависаний {loss.metrics.hungCount}</span>
            <span>простой {formatMs(loss.metrics.hangWasteMs)}</span>
            <span>сумм. задержка {formatMs(loss.metrics.totalLatencyMs)}</span>
            <span>ср. {formatMs(loss.metrics.avgLatencyMs)}</span>
            <span>записано {formatMs(loss.metrics.recordedMs)}</span>
            {loss.hangRate != null && (
              <span>доля простоя {(loss.hangRate * 100).toFixed(2)}%</span>
            )}
          </div>
          <div class="grid-stats">
            <PeriodCard title="Период сессий" period={loss.sessionPeriod} />
            <PeriodCard title="Рабочий день" period={loss.workDay} />
            <PeriodCard title="Рабочий месяц" period={loss.workMonth} />
            <PeriodCard
              title="Сессии (только сумма задержек)"
              period={loss.latencyOnlySessionPeriod}
            />
          </div>
          <details class="loss-details">
            <summary>Формула и допущения</summary>
            <p>
              <strong>Формула</strong>
            </p>
            <ul>
              {loss.formulaRu.map((x) => (
                <li key={x}>{x}</li>
              ))}
            </ul>
            <p>
              <strong>Допущения</strong>
            </p>
            <ul>
              {loss.assumptionsRu.map((x) => (
                <li key={x}>{x}</li>
              ))}
            </ul>
          </details>
        </>
      )}
    </section>
  );
}

function PeriodCard({ title, period }: { title: string; period: Period }) {
  return (
    <div class="stat">
      <div class="stat__label">{title}</div>
      <div class="stat__value" style={{ fontSize: "1.05rem" }}>
        комп. {fmtRub(period.companyRub)}
      </div>
      <div class="meta" style={{ marginTop: "6px" }}>
        <span>чел. {fmtRub(period.personRub)}</span>
        <span>{fmtHours(period.personHours)}</span>
      </div>
    </div>
  );
}
