import type { SessionFilters, SessionRow } from "./queries.js";
import { aggregateLossMetricsFromSessions, listSessions } from "./queries.js";
import {
  computeLossEstimate,
  formatHours,
  formatRub,
  type LossEstimate,
  type LossParams,
  DEFAULT_HOURLY_RATE_RUB,
  DEFAULT_WORK_DAY_HOURS,
  DEFAULT_WORK_DAYS_PER_MONTH,
} from "./loss.js";
import type pg from "pg";

/** Маскирование остаточных цифр в отчёте (как на устройстве: цифра → #). */
export function maskDigits(text: string): string {
  return text.replace(/\d/g, "#");
}

export function maskPackageForDisplay(pkg: string | null): string {
  if (!pkg) return "без пакета";
  return maskDigits(pkg);
}

export type ManagementReport = {
  generatedAtMs: number;
  filters: SessionFilters;
  idleGapMsNote: string;
  sessionCount: number;
  avgLatencyMs: number | null;
  hungCount: number;
  apps: string[];
  loss: LossEstimate;
  sessions: Array<{
    id: string;
    targetPackage: string | null;
    status: string;
    avgLatencyMs: number | null;
    hungCount: number;
    eventCount: number;
  }>;
};

export async function buildManagementReport(
  db: pg.Pool,
  filters: SessionFilters,
  lossParams: Partial<LossParams> = {},
): Promise<ManagementReport> {
  const sessions = await listSessions(db, { ...filters, limit: filters.limit ?? 500 });
  return summarizeSessions(sessions, filters, lossParams);
}

export function summarizeSessions(
  sessions: SessionRow[],
  filters: SessionFilters = {},
  lossParams: Partial<LossParams> = {},
): ManagementReport {
  const apps = [
    ...new Set(
      sessions.map((s) => s.targetPackage).filter((p): p is string => Boolean(p && p.trim())),
    ),
  ].sort();

  const withLat = sessions.filter((s) => s.avgLatencyMs != null);
  const avgLatencyMs =
    withLat.length === 0
      ? null
      : withLat.reduce((a, s) => a + (s.avgLatencyMs as number), 0) / withLat.length;

  const hungCount = sessions.reduce((a, s) => a + s.hungCount, 0);
  const loss = computeLossEstimate(aggregateLossMetricsFromSessions(sessions), lossParams);

  return {
    generatedAtMs: Date.now(),
    filters,
    idleGapMsNote: "Алерты пауз считаются при просмотре сессии (порог по умолчанию 8 с).",
    sessionCount: sessions.length,
    avgLatencyMs,
    hungCount,
    apps,
    loss,
    sessions: sessions.map((s) => ({
      id: s.id,
      targetPackage: s.targetPackage,
      status: s.status,
      avgLatencyMs: s.avgLatencyMs,
      hungCount: s.hungCount,
      eventCount: s.eventCount,
    })),
  };
}

function esc(s: string): string {
  return s
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function fmtMs(v: number | null | undefined): string {
  if (v == null || Number.isNaN(v)) return "—";
  return `${Math.round(v)} мс`;
}

function fmtTime(ms: number): string {
  try {
    return new Intl.DateTimeFormat("ru-RU", { dateStyle: "short", timeStyle: "medium" }).format(
      new Date(ms),
    );
  } catch {
    return String(ms);
  }
}

/** HTML для печати / «Сохранить как PDF». Id/пакеты маскируются; метрики и ₽ — оценка для начальства. */
export function renderManagementReportHtml(report: ManagementReport): string {
  const apps = report.apps.map((a) => esc(maskPackageForDisplay(a))).join(", ") || "—";
  const filterBits: string[] = [];
  if (report.filters.packageName)
    filterBits.push(`приложение: ${esc(maskPackageForDisplay(report.filters.packageName))}`);
  if (report.filters.deviceToken)
    filterBits.push(`устройство: ${esc(maskDigits(report.filters.deviceToken))}`);
  if (report.filters.status) filterBits.push(`статус: ${esc(report.filters.status)}`);
  if (report.filters.sessionId)
    filterBits.push(`сессия: ${esc(maskDigits(report.filters.sessionId))}`);
  if (report.filters.eventType) filterBits.push(`событие: ${esc(report.filters.eventType)}`);
  if (report.filters.fromMs != null) filterBits.push(`с: ${esc(fmtTime(report.filters.fromMs))}`);
  if (report.filters.toMs != null) filterBits.push(`по: ${esc(fmtTime(report.filters.toMs))}`);

  const rows = report.sessions
    .map(
      (s) => `<tr>
      <td>${esc(maskDigits(s.id))}</td>
      <td>${esc(maskPackageForDisplay(s.targetPackage))}</td>
      <td>${esc(s.status)}</td>
      <td>${esc(fmtMs(s.avgLatencyMs))}</td>
      <td>${s.hungCount}</td>
      <td>${s.eventCount}</td>
    </tr>`,
    )
    .join("\n");

  const L = report.loss;
  const lossBlock = `
  <h2>Калькулятор потерь <span style="color:#b45309">(оценка)</span></h2>
  <p class="meta">
    Ставка: ${esc(formatRub(L.params.hourlyRateRub))}/ч · день ${L.params.workDayHours} ч · месяц ${L.params.workDaysPerMonth} раб. дн.<br/>
    Из БД (фильтры): сессий ${L.metrics.sessionCount}, зависаний ${L.metrics.hungCount},
    простой зависаний ${esc(fmtMs(L.metrics.hangWasteMs))},
    сумм. задержка ${esc(fmtMs(L.metrics.totalLatencyMs))},
    ср. задержка ${esc(fmtMs(L.metrics.avgLatencyMs))},
    записано ${esc(fmtMs(L.metrics.recordedMs))}
  </p>
  <div class="stats">
    <div class="stat">Период сессий — компания<b>${esc(formatRub(L.sessionPeriod.companyRub))}</b><small>${esc(formatHours(L.sessionPeriod.wasteHours))}</small></div>
    <div class="stat">Период сессий — человек<b>${esc(formatRub(L.sessionPeriod.personRub))}</b><small>${esc(formatHours(L.sessionPeriod.personHours))}</small></div>
    <div class="stat">Рабочий день — компания / человек<b>${esc(formatRub(L.workDay.companyRub))}</b><small>${esc(formatHours(L.workDay.wasteHours))}</small></div>
    <div class="stat">Рабочий месяц — компания / человек<b>${esc(formatRub(L.workMonth.companyRub))}</b><small>${esc(formatHours(L.workMonth.wasteHours))}</small></div>
  </div>
  <p><strong>Формула:</strong></p>
  <ul>${L.formulaRu.map((x) => `<li>${esc(x)}</li>`).join("")}</ul>
  <p><strong>Допущения:</strong></p>
  <ul>${L.assumptionsRu.map((x) => `<li>${esc(x)}</li>`).join("")}</ul>
  <p class="meta">Альтернатива за период сессий только по суммарной задержке (не зависаниям):
    ${esc(formatRub(L.latencyOnlySessionPeriod.companyRub))} / ${esc(formatHours(L.latencyOnlySessionPeriod.wasteHours))}
  </p>`;

  return `<!doctype html>
<html lang="ru">
<head>
  <meta charset="utf-8" />
  <title>App Observer — автоотчёт</title>
  <style>
    body { font-family: "IBM Plex Sans", "Segoe UI", sans-serif; color: #142033; margin: 24px; }
    h1 { font-size: 1.4rem; margin: 0 0 8px; }
    h2 { font-size: 1.15rem; margin: 24px 0 8px; }
    .meta { color: #5b6b82; margin-bottom: 16px; }
    .stats { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 12px; margin: 16px 0; }
    @media (min-width: 800px) { .stats { grid-template-columns: repeat(4, minmax(0,1fr)); } }
    .stat { border: 1px solid #d7e0ec; border-radius: 12px; padding: 12px; }
    .stat b { display: block; font-size: 1.15rem; margin-top: 4px; }
    .stat small { color: #5b6b82; }
    table { width: 100%; border-collapse: collapse; font-size: 0.92rem; }
    th, td { text-align: left; padding: 8px 10px; border-bottom: 1px solid #d7e0ec; vertical-align: top; }
    th { color: #5b6b82; }
    .note { margin-top: 18px; color: #5b6b82; font-size: 0.85rem; }
    @media print {
      body { margin: 12mm; }
      .no-print { display: none !important; }
    }
  </style>
</head>
<body>
  <div class="no-print" style="margin-bottom:16px">
    <button onclick="window.print()">Печать / PDF</button>
  </div>
  <h1>Автоотчёт App Observer</h1>
  <div class="meta">
    Сформирован: ${esc(fmtTime(report.generatedAtMs))}<br/>
    Фильтры: ${filterBits.length ? filterBits.join("; ") : "все прогоны"}<br/>
    Наблюдатель пассивен — только фиксация; жесты делает оператор.
  </div>
  <div class="stats">
    <div class="stat">Сессий<b>${report.sessionCount}</b></div>
    <div class="stat">Средняя задержка<b>${esc(fmtMs(report.avgLatencyMs))}</b></div>
    <div class="stat">Зависаний<b>${report.hungCount}</b></div>
    <div class="stat">Приложений<b>${report.apps.length}</b></div>
  </div>
  <p><strong>Приложения:</strong> ${apps}</p>
  ${lossBlock}
  <table>
    <thead>
      <tr><th>Сессия</th><th>Приложение</th><th>Статус</th><th>Ср. задержка</th><th>Зависания</th><th>События</th></tr>
    </thead>
    <tbody>
      ${rows || `<tr><td colspan="6">Нет сессий по фильтрам</td></tr>`}
    </tbody>
  </table>
  <p class="note">Цифры в идентификаторах заменены на «#». ПДн маскируются на устройстве до выгрузки.
  Ставка по умолчанию ${DEFAULT_HOURLY_RATE_RUB} руб/ч, день ${DEFAULT_WORK_DAY_HOURS} ч, месяц ${DEFAULT_WORK_DAYS_PER_MONTH} дн.
  ${esc(report.idleGapMsNote)}</p>
</body>
</html>`;
}
