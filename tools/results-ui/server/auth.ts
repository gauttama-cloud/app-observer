import type { Context, Next } from "hono";

/**
 * Доступ: RESULTS_UI_TOKEN (Bearer или ?token=) и/или защита Caddy basic auth снаружи.
 * Если токен не задан — API открыт только для локальной разработки (слушаем 127.0.0.1
 * рекомендуется); на проде задайте токен или basic auth на Caddy.
 */
export function authMiddleware() {
  const token = process.env.RESULTS_UI_TOKEN?.trim() || "";

  return async (c: Context, next: Next) => {
    if (!token) {
      await next();
      return;
    }

    const header = c.req.header("authorization") || "";
    const bearer = header.toLowerCase().startsWith("bearer ")
      ? header.slice(7).trim()
      : "";
    const queryToken = c.req.query("token") || "";
    const provided = bearer || queryToken;

    if (provided !== token) {
      return c.json({ error: "Требуется авторизация" }, 401);
    }
    await next();
  };
}
