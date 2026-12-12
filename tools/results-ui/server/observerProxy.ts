/**
 * Прокси к Ktor Observer (AO-26): логин админа и тоглы.
 * OBSERVER_SERVER_URL обязателен для /api/observer/*; без него — 503 fail-closed.
 * Пароль на results-ui не хранится: только проксируется в Ktor.
 */

const observerBase = () =>
  (process.env.OBSERVER_SERVER_URL || "").trim().replace(/\/$/, "");

export function observerConfigured(): boolean {
  return observerBase().length > 0;
}

export async function proxyObserver(
  path: string,
  init: RequestInit & { adminSession?: string } = {},
): Promise<Response> {
  const base = observerBase();
  if (!base) {
    return Response.json(
      {
        error:
          "OBSERVER_SERVER_URL не задан — настройки тоглов недоступны (fail-closed)",
        configured: false,
      },
      { status: 503 },
    );
  }
  const headers = new Headers(init.headers || {});
  if (!headers.has("Accept")) headers.set("Accept", "application/json");
  if (init.adminSession) headers.set("X-Admin-Session", init.adminSession);
  const { adminSession: _a, ...rest } = init;
  return fetch(`${base}${path}`, { ...rest, headers });
}
