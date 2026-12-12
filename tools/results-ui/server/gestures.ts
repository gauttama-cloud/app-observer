/** Классификация типов событий в жесты UI (универсально, без привязки к пакету). */

export type GestureKind = "tap" | "swipe" | "scroll" | "input" | "back" | "other";

const MAP: Record<string, GestureKind> = {
  tap: "tap",
  view_clicked: "tap",
  view_long_clicked: "tap",
  click: "tap",
  swipe: "swipe",
  fling: "swipe",
  view_fling: "swipe",
  view_scrolled: "scroll",
  scroll: "scroll",
  view_text_changed: "input",
  text_changed: "input",
  input: "input",
  back: "back",
  navigate_back: "back",
  accessibility_back: "back",
};

export function gestureKind(eventType: string): GestureKind {
  return MAP[eventType.toLowerCase()] ?? "other";
}

export function isGestureEvent(eventType: string): boolean {
  return gestureKind(eventType) !== "other";
}

export const GESTURE_LABELS_RU: Record<GestureKind, string> = {
  tap: "Тап",
  swipe: "Свайп",
  scroll: "Скролл",
  input: "Ввод",
  back: "Назад",
  other: "Прочее",
};
