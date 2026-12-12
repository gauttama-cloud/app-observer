/** Навигация плеера: пропуск пауз / прыжок к следующему жесту. */

/** Порог «Пропуск паузы»: короткие пустые промежутки ≥ этого значения тоже перематываются. */
export const SKIP_PAUSE_GAP_MS = 2_000;

/**
 * Русское склонение для целых секунд: 1 секунда, 2–4 секунды, 5+ / 11–14 секунд.
 */
export function formatSkippedSecondsRu(durationMs: number): string {
  const sec = Math.max(0, Math.round(durationMs / 1000));
  const mod10 = sec % 10;
  const mod100 = sec % 100;
  let word: string;
  if (mod10 === 1 && mod100 !== 11) word = "секунда";
  else if (mod10 >= 2 && mod10 <= 4 && !(mod100 >= 12 && mod100 <= 14)) word = "секунды";
  else word = "секунд";
  return `${sec} ${word}`;
}

export type NavPoint = {
  timestampMs: number;
  /** Жест / зависание — приоритетная цель skip. */
  kind?: "gesture" | "hung" | "frame" | "other";
};

/**
 * Следующая точка после `fromMs`, пропуская «пустые» промежутки.
 * Если есть жесты/зависания после fromMs — берём ближайший.
 * Иначе прыгаем через gap ≥ idleGapMs к следующей любой точке.
 */
export function nextSkipTarget(
  fromMs: number,
  points: NavPoint[],
  idleGapMs = SKIP_PAUSE_GAP_MS,
): number | null {
  const sorted = [...points].sort((a, b) => a.timestampMs - b.timestampMs);
  const after = sorted.filter((p) => p.timestampMs > fromMs + 50);
  if (!after.length) return null;

  const nextGesture = after.find((p) => p.kind === "gesture" || p.kind === "hung");
  if (nextGesture) return nextGesture.timestampMs;

  // Нет жестов — ищем первую точку после длинной паузы
  let prev = fromMs;
  for (const p of after) {
    if (p.timestampMs - prev >= idleGapMs) return p.timestampMs;
    prev = p.timestampMs;
  }
  return after[0]?.timestampMs ?? null;
}

/** Предыдущий жест / зависание (или предыдущая точка при отсутствии). */
export function prevSkipTarget(fromMs: number, points: NavPoint[]): number | null {
  const sorted = [...points].sort((a, b) => a.timestampMs - b.timestampMs);
  const before = sorted.filter((p) => p.timestampMs < fromMs - 50);
  if (!before.length) return null;
  const gestures = before.filter((p) => p.kind === "gesture" || p.kind === "hung");
  if (gestures.length) return gestures[gestures.length - 1].timestampMs;
  return before[before.length - 1].timestampMs;
}
