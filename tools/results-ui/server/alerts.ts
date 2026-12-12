import { isGestureEvent, type GestureKind } from "./gestures.js";

/** Пассивные алерты: только пометки при чтении, без записи в БД и без действий наблюдателя. */

export const DEFAULT_IDLE_GAP_MS = 8_000;

export type AlertKind = "error_screen" | "long_idle";

export type PassiveAlert = {
  kind: AlertKind;
  label: string;
  severity: "warn" | "bad";
  timestampMs: number;
  /** id события, к которому привязана пометка (для idle — событие ПОСЛЕ паузы). */
  eventId: string;
  detail: string;
  gapMs?: number;
};

export type AlertableEvent = {
  id: string;
  timestampMs: number;
  type: string;
  gesture: GestureKind;
  payload: Record<string, unknown>;
};

/**
 * Универсальные признаки экрана/текста ошибки (без привязки к пакету приложения).
 * Текст в payload уже может быть замаскирован (# / [REDACTED]) — смотрим класс/тип/ключевые слова.
 */
const ERROR_CLASS_RE =
  /(error|exception|crash|anr|fatal|fail(ed|ure)?|ошибк|сбой|недоступ|crashactivity|erroractivity)/i;

const ERROR_TEXT_RE =
  /\b(error|exception|crash|anr|fatal|failed|failure|something went wrong|try again)\b|ошибк|сбой|недоступн|попробуйте снова|что[- ]то пошло не так/i;

export function looksLikeErrorScreen(type: string, payload: Record<string, unknown>): boolean {
  if (type === "session_error" || type === "app_error" || type === "ui_error") return true;

  const className = str(payload.className) || str(payload.screenClass) || str(payload.activity);
  if (className && ERROR_CLASS_RE.test(className)) return true;

  const title = str(payload.title) || str(payload.dialogTitle);
  if (title && ERROR_TEXT_RE.test(title)) return true;

  // Сырой текст уже маскируется на устройстве; ключевые слова без цифр всё ещё полезны.
  const text = str(payload.text) || str(payload.message) || str(payload.contentDescription);
  if (text && ERROR_TEXT_RE.test(text)) return true;

  return false;
}

export function detectPassiveAlerts(
  events: AlertableEvent[],
  opts: { idleGapMs?: number } = {},
): PassiveAlert[] {
  const idleGapMs = Math.max(1_000, opts.idleGapMs ?? DEFAULT_IDLE_GAP_MS);
  const alerts: PassiveAlert[] = [];

  for (const ev of events) {
    if (looksLikeErrorScreen(ev.type, ev.payload)) {
      alerts.push({
        kind: "error_screen",
        label: "Экран с ошибкой",
        severity: "bad",
        timestampMs: ev.timestampMs,
        eventId: ev.id,
        detail: summarizeError(ev),
      });
    }
  }

  // Долгая пауза между действиями оператора (жесты) — только пометка, без вмешательства.
  let lastGesture: AlertableEvent | null = null;
  for (const ev of events) {
    if (!isGestureEvent(ev.type) && ev.gesture === "other") continue;
    if (!isGestureEvent(ev.type)) continue;
    if (lastGesture) {
      const gap = ev.timestampMs - lastGesture.timestampMs;
      if (gap >= idleGapMs) {
        alerts.push({
          kind: "long_idle",
          label: "Долгая пауза",
          severity: "warn",
          timestampMs: ev.timestampMs,
          eventId: ev.id,
          gapMs: gap,
          detail: `Пауза ${Math.round(gap / 1000)} с между действиями оператора (порог ${Math.round(idleGapMs / 1000)} с)`,
        });
      }
    }
    lastGesture = ev;
  }

  alerts.sort((a, b) => a.timestampMs - b.timestampMs || a.kind.localeCompare(b.kind));
  return alerts;
}

function str(v: unknown): string | null {
  return typeof v === "string" && v.trim() ? v.trim() : null;
}

function summarizeError(ev: AlertableEvent): string {
  const cls = str(ev.payload.className) || str(ev.payload.screenClass);
  if (ev.type === "session_error") return cls ? `session_error · ${cls}` : "session_error";
  if (cls) return cls;
  return ev.type;
}
