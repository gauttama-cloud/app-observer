/**
 * Калькулятор потерь (оценка) по метрикам из БД — только чтение.
 *
 * Основной простой для ₽: суммарное время зависаний (latency с hung=true).
 * Суммарная/средняя задержка показывается отдельно.
 *
 * Экстраполяция на день/месяц: доля простоя в записанной длительности сессий
 *   rate = hangWasteMs / recordedMs
 *   day = rate × workDayHours; month = day × workDaysPerMonth
 */

export const DEFAULT_HOURLY_RATE_RUB = 100;
export const DEFAULT_WORK_DAY_HOURS = 8;
export const DEFAULT_WORK_DAYS_PER_MONTH = 21;

export type LossMetricsInput = {
  sessionCount: number;
  /** Сумма длительностей сессий (ended−started; для ACTIVE — до lastActivity/now на стороне агрегатора). */
  recordedMs: number;
  /** Σ latencyMs где hung=true. */
  hangWasteMs: number;
  /** Σ всех latencyMs. */
  totalLatencyMs: number;
  /** Число измерений latency. */
  latencySampleCount: number;
  hungCount: number;
};

export type LossParams = {
  hourlyRateRub: number;
  workDayHours: number;
  workDaysPerMonth: number;
};

export type LossPeriod = {
  wasteMs: number;
  wasteHours: number;
  companyRub: number;
  personRub: number;
  personHours: number;
};

export type LossEstimate = {
  estimate: true;
  params: LossParams;
  metrics: {
    sessionCount: number;
    recordedMs: number;
    hangWasteMs: number;
    totalLatencyMs: number;
    avgLatencyMs: number | null;
    hungCount: number;
  };
  /** Доля простоя (зависания) в записанном времени сессий; null если recordedMs=0. */
  hangRate: number | null;
  sessionPeriod: LossPeriod;
  workDay: LossPeriod;
  workMonth: LossPeriod;
  /** Альтернатива: потери только по суммарной задержке (не зависаниям) за период сессий. */
  latencyOnlySessionPeriod: LossPeriod;
  formulaRu: string[];
  assumptionsRu: string[];
};

export function periodFromWasteMs(wasteMs: number, hourlyRateRub: number): LossPeriod {
  const wasteHours = Math.max(0, wasteMs) / 3_600_000;
  const rub = wasteHours * hourlyRateRub;
  return {
    wasteMs: Math.max(0, wasteMs),
    wasteHours,
    companyRub: rub,
    personRub: rub,
    personHours: wasteHours,
  };
}

export function computeLossEstimate(
  metrics: LossMetricsInput,
  params: Partial<LossParams> = {},
): LossEstimate {
  const hourlyRateRub =
    params.hourlyRateRub != null && Number.isFinite(params.hourlyRateRub) && params.hourlyRateRub >= 0
      ? params.hourlyRateRub
      : DEFAULT_HOURLY_RATE_RUB;
  const workDayHours =
    params.workDayHours != null && Number.isFinite(params.workDayHours) && params.workDayHours > 0
      ? params.workDayHours
      : DEFAULT_WORK_DAY_HOURS;
  const workDaysPerMonth =
    params.workDaysPerMonth != null &&
    Number.isFinite(params.workDaysPerMonth) &&
    params.workDaysPerMonth > 0
      ? params.workDaysPerMonth
      : DEFAULT_WORK_DAYS_PER_MONTH;

  const hangWasteMs = Math.max(0, metrics.hangWasteMs);
  const recordedMs = Math.max(0, metrics.recordedMs);
  const totalLatencyMs = Math.max(0, metrics.totalLatencyMs);
  const hangRate = recordedMs > 0 ? hangWasteMs / recordedMs : null;

  const workDayMs = workDayHours * 3_600_000;
  const dayWasteMs = hangRate != null ? hangRate * workDayMs : 0;
  const monthWasteMs = dayWasteMs * workDaysPerMonth;

  const avgLatencyMs =
    metrics.latencySampleCount > 0 ? totalLatencyMs / metrics.latencySampleCount : null;

  const resolved: LossParams = { hourlyRateRub, workDayHours, workDaysPerMonth };

  return {
    estimate: true,
    params: resolved,
    metrics: {
      sessionCount: metrics.sessionCount,
      recordedMs,
      hangWasteMs,
      totalLatencyMs,
      avgLatencyMs,
      hungCount: metrics.hungCount,
    },
    hangRate,
    sessionPeriod: periodFromWasteMs(hangWasteMs, hourlyRateRub),
    workDay: periodFromWasteMs(dayWasteMs, hourlyRateRub),
    workMonth: periodFromWasteMs(monthWasteMs, hourlyRateRub),
    latencyOnlySessionPeriod: periodFromWasteMs(totalLatencyMs, hourlyRateRub),
    formulaRu: [
      "простой_сессий_мс = Σ latencyMs по событиям latency/ui_latency с hung=true (только чтение из БД)",
      "записано_мс = Σ (ended_at_ms − started_at_ms) по отфильтрованным сессиям (для ACTIVE — до последней активности)",
      "доля_простоя = простой_сессий_мс / записано_мс",
      "день_мс = доля_простоя × (часы_дня × 3 600 000); месяц_мс = день_мс × рабочих_дней",
      "₽_компания = ₽_человек = (простой_ч) × ставка_руб/ч  (оценка стоимости потерянного времени)",
      "суммарная_задержка_мс = Σ всех latencyMs (показывается отдельно; в ₽ дня/месяца по умолчанию не входит)",
    ],
    assumptionsRu: [
      "Оценка, не бухгалтерия: экстраполяция предполагает тот же процент простоя, что в записанных сессиях.",
      `Рабочий день по умолчанию ${DEFAULT_WORK_DAY_HOURS} ч, месяц — ${DEFAULT_WORK_DAYS_PER_MONTH} раб. дней (настраивается).`,
      `Ставка по умолчанию ${DEFAULT_HOURLY_RATE_RUB} руб/ч; в UI хранится в браузере (localStorage), на сервер не пишется в БД.`,
      "Учитываются только сессии, попавшие в текущие фильтры списка.",
      "Наблюдатель ничего не нажимает; метрики — пассивная фиксация действий оператора.",
    ],
  };
}

export function formatRub(v: number): string {
  if (!Number.isFinite(v)) return "—";
  return `${Math.round(v).toLocaleString("ru-RU")} ₽`;
}

export function formatHours(v: number): string {
  if (!Number.isFinite(v)) return "—";
  if (v < 1 / 60) return `${Math.round(v * 3_600_000)} мс`;
  if (v < 1) return `${Math.round(v * 60)} мин`;
  return `${v.toFixed(2)} ч`;
}
