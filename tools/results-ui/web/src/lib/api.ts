const base = (import.meta.env.BASE_URL || "/").replace(/\/$/, "");

export function token(): string {
  if (typeof window === "undefined") return "";
  const fromQuery = new URLSearchParams(window.location.search).get("token");
  if (fromQuery) {
    sessionStorage.setItem("results_ui_token", fromQuery);
    return fromQuery;
  }
  return sessionStorage.getItem("results_ui_token") || "";
}

export async function apiGet<T>(path: string): Promise<T> {
  const headers: Record<string, string> = { Accept: "application/json" };
  const t = token();
  if (t) headers.Authorization = `Bearer ${t}`;

  const url = `${base}/api${path}`;
  const res = await fetch(url, { headers });
  if (!res.ok) {
    const body = await res.json().catch(() => ({}));
    throw new Error((body as { error?: string }).error || `Ошибка ${res.status}`);
  }
  return res.json() as Promise<T>;
}

export function formatTime(ms: number | null | undefined): string {
  if (ms == null) return "—";
  try {
    return new Intl.DateTimeFormat("ru-RU", {
      dateStyle: "short",
      timeStyle: "medium",
    }).format(new Date(ms));
  } catch {
    return String(ms);
  }
}

export function formatMs(v: number | null | undefined): string {
  if (v == null || Number.isNaN(v)) return "—";
  return `${Math.round(v)} мс`;
}

export function statusTone(status: string): "ok" | "warn" | "bad" {
  const s = status.toUpperCase();
  if (s === "ERROR" || s === "FAILED") return "bad";
  if (s === "ACTIVE" || s === "RUNNING") return "warn";
  return "ok";
}

export function statusLabel(status: string): string {
  const s = status.toUpperCase();
  if (s === "ENDED" || s === "COMPLETED") return "Завершён";
  if (s === "ACTIVE" || s === "RUNNING") return "Активен";
  if (s === "ERROR" || s === "FAILED") return "Ошибка";
  return status;
}
