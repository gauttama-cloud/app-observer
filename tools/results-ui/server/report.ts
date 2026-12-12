import type { SessionFilters, SessionRow } from "./queries.js";
import { listSessions } from "./queries.js";
import type pg from "pg";

/** Маскирование остаточных цифр в отчёте (как на устройстве: цифра → #). */
export function maskDigits(text: string): string {
  return text.replace(/\d/g, "#");
}

export function maskPackageForDisplay(pkg: string | null): string {
  if (!pkg) return "без пакета";
  // Пакет — технический идентификатор; цифры в нём маскируем на всякий случай.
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
): Promise<ManagementReport> {
  const sessions = await listSessions(db, { ...filters, limit: filters.limit ?? 500 });
  return summarizeSessions(sessions, filters);
}

export function summarizeSessions(
  sessions: SessionRow[],
  filters: SessionFilters = {},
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

  return {
    generatedAtMs: Date.now(),
    filters,
    idleGapMsNote: "Алерты пауз считаются при просмотре сессии (порог по умолчанию 8 с).",
    sessionCount: sessions.length,
    avgLatencyMs,
    hungCount,
    apps,
    // В JSON id остаются как в БД (для ссылок UI); в HTML — маскируем цифры.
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

/** HTML для печати / «Сохранить как PDF» в браузере. Цифры в id/пакетах маскируются. */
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

  return `<!doctype html>
<html lang="ru">
<head>
  <meta charset="utf-8" />
  <title>App Observer — автоотчёт</title>
  <style>
    body { font-family: "IBM Plex Sans", "Segoe UI", sans-serif; color: #142033; margin: 24px; }
    h1 { font-size: 1.4rem; margin: 0 0 8px; }
    .meta { color: #5b6b82; margin-bottom: 16px; }
    .stats { display: grid; grid-template-columns: repeat(4, minmax(0,1fr)); gap: 12px; margin: 16px 0; }
    .stat { border: 1px solid #d7e0ec; border-radius: 12px; padding: 12px; }
    .stat b { display: block; font-size: 1.25rem; margin-top: 4px; }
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
  <table>
    <thead>
      <tr><th>Сессия</th><th>Приложение</th><th>Статус</th><th>Ср. задержка</th><th>Зависания</th><th>События</th></tr>
    </thead>
    <tbody>
      ${rows || `<tr><td colspan="6">Нет сессий по фильтрам</td></tr>`}
    </tbody>
  </table>
  <p class="note">Цифры в идентификаторах заменены на «#». ПДн в исходных событиях маскируются на устройстве до выгрузки. ${esc(report.idleGapMsNote)}</p>
</body>
</html>`;
}
