import { serve } from "@hono/node-server";
import { serveStatic } from "@hono/node-server/serve-static";
import { Hono } from "hono";
import { readFileSync, existsSync } from "node:fs";
import { dirname, join, relative } from "node:path";
import { fileURLToPath } from "node:url";
import { authMiddleware } from "./auth.js";
import { createPool } from "./db.js";
import { DEFAULT_IDLE_GAP_MS } from "./alerts.js";
import { observerConfigured, proxyObserver } from "./observerProxy.js";
import {
  compareSessions,
  getFrameImage,
  getSessionDetail,
  listDevices,
  listEventTypes,
  listPackages,
  listSessions,
  type SessionFilters,
} from "./queries.js";
import { buildManagementReport, renderManagementReportHtml } from "./report.js";

function parseSessionFilters(c: { req: { query: (k: string) => string | undefined } }): SessionFilters {
  return {
    packageName: c.req.query("package") || undefined,
    status: c.req.query("status") || undefined,
    deviceToken: c.req.query("device") || undefined,
    sessionId: c.req.query("session") || undefined,
    eventType: c.req.query("eventType") || undefined,
    fromMs: c.req.query("fromMs") ? Number(c.req.query("fromMs")) : undefined,
    toMs: c.req.query("toMs") ? Number(c.req.query("toMs")) : undefined,
    limit: c.req.query("limit") ? Number(c.req.query("limit")) : undefined,
  };
}

const __dirname = dirname(fileURLToPath(import.meta.url));
const root = join(__dirname, "..");
const webDist = join(root, "dist", "web");

const port = Number(process.env.PORT || 8090);
const basePath = (process.env.BASE_PATH || "").replace(/\/$/, "");
const databaseUrl = process.env.DATABASE_URL;

if (!databaseUrl) {
  console.error("DATABASE_URL обязателен");
  process.exit(1);
}

const db = createPool(databaseUrl);
const app = new Hono();

app.get("/health", (c) => c.json({ status: "ok" }));
if (basePath) {
  app.get(`${basePath}/health`, (c) => c.json({ status: "ok" }));
}

const api = new Hono();
api.use("*", authMiddleware());

api.get("/packages", async (c) => c.json({ packages: await listPackages(db) }));
api.get("/devices", async (c) => c.json({ devices: await listDevices(db) }));
api.get("/event-types", async (c) => c.json({ types: await listEventTypes(db) }));

api.get("/sessions", async (c) => {
  const sessions = await listSessions(db, parseSessionFilters(c));
  return c.json({ sessions });
});

function parseLossParams(c: { req: { query: (k: string) => string | undefined } }) {
  return {
    hourlyRateRub: c.req.query("hourlyRate") ? Number(c.req.query("hourlyRate")) : undefined,
    workDayHours: c.req.query("workDayHours") ? Number(c.req.query("workDayHours")) : undefined,
    workDaysPerMonth: c.req.query("workDaysPerMonth")
      ? Number(c.req.query("workDaysPerMonth"))
      : undefined,
  };
}

/** Автоотчёт для начальства (JSON). Id в HTML маскируются; потери — оценка. */
api.get("/report", async (c) => {
  const report = await buildManagementReport(db, parseSessionFilters(c), parseLossParams(c));
  return c.json(report);
});

/** Печатный HTML / «Сохранить как PDF». */
api.get("/report.html", async (c) => {
  const report = await buildManagementReport(db, parseSessionFilters(c), parseLossParams(c));
  return c.html(renderManagementReportHtml(report));
});

api.get("/sessions/compare", async (c) => {
  const left = c.req.query("left");
  const right = c.req.query("right");
  if (!left || !right) return c.json({ error: "Нужны left и right" }, 400);
  const cmp = await compareSessions(db, left, right);
  if (!cmp) return c.json({ error: "Сессия не найдена" }, 404);
  return c.json(cmp);
});

api.get("/sessions/:id", async (c) => {
  const idleGapMs = c.req.query("idleMs")
    ? Number(c.req.query("idleMs"))
    : DEFAULT_IDLE_GAP_MS;
  const detail = await getSessionDetail(db, c.req.param("id"), { idleGapMs });
  if (!detail) return c.json({ error: "Сессия не найдена" }, 404);
  return c.json(detail);
});

api.get("/sessions/:id/live", async (c) => {
  const detail = await getSessionDetail(db, c.req.param("id"));
  if (!detail) return c.json({ error: "Сессия не найдена" }, 404);
  const lastFrame = detail.frames[detail.frames.length - 1] ?? null;
  const lastCue = detail.screenCues[detail.screenCues.length - 1] ?? null;
  return c.json({
    sessionId: detail.session.id,
    status: detail.session.status,
    mode: detail.live.mode,
    note: detail.live.note,
    frame: lastFrame,
    screenCue: lastCue,
    polledAtMs: Date.now(),
  });
});

api.get("/sessions/:id/frames/:frameId/image", async (c) => {
  const img = await getFrameImage(db, c.req.param("id"), c.req.param("frameId"));
  if (!img) return c.json({ error: "Кадр не найден" }, 404);
  return new Response(new Uint8Array(img.bytes), {
    status: 200,
    headers: {
      "Content-Type": img.mime,
      "Cache-Control": "private, max-age=60",
    },
  });
});

/** AO-26: прокси к Ktor admin auth / toggles (пароль только на Ktor). */
api.get("/observer/auth/status", async (c) => {
  if (!observerConfigured()) {
    return c.json(
      {
        configured: false,
        message: "OBSERVER_SERVER_URL не задан — экран настроек закрыт (fail-closed)",
      },
      503,
    );
  }
  const upstream = await proxyObserver("/admin/auth/status");
  const body = await upstream.text();
  return new Response(body, {
    status: upstream.status,
    headers: { "Content-Type": upstream.headers.get("Content-Type") || "application/json" },
  });
});

api.post("/observer/auth/login", async (c) => {
  const raw = await c.req.text();
  const upstream = await proxyObserver("/admin/auth/login", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: raw,
  });
  const body = await upstream.text();
  return new Response(body, {
    status: upstream.status,
    headers: { "Content-Type": upstream.headers.get("Content-Type") || "application/json" },
  });
});

api.get("/observer/toggles", async (c) => {
  const device = c.req.query("device") || "_default";
  const session =
    c.req.header("X-Admin-Session") ||
    (c.req.header("Authorization") || "").replace(/^Bearer\s+/i, "").trim();
  const upstream = await proxyObserver(`/admin/toggles?device=${encodeURIComponent(device)}`, {
    adminSession: session,
  });
  const body = await upstream.text();
  return new Response(body, {
    status: upstream.status,
    headers: { "Content-Type": upstream.headers.get("Content-Type") || "application/json" },
  });
});

api.put("/observer/toggles", async (c) => {
  const device = c.req.query("device") || "_default";
  const session =
    c.req.header("X-Admin-Session") ||
    (c.req.header("Authorization") || "").replace(/^Bearer\s+/i, "").trim();
  const raw = await c.req.text();
  const upstream = await proxyObserver(`/admin/toggles?device=${encodeURIComponent(device)}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: raw,
    adminSession: session,
  });
  const body = await upstream.text();
  return new Response(body, {
    status: upstream.status,
    headers: { "Content-Type": upstream.headers.get("Content-Type") || "application/json" },
  });
});

app.route(`${basePath}/api`, api);

function sendIndex() {
  return readFileSync(join(webDist, "index.html"), "utf8");
}

if (existsSync(webDist)) {
  const relRoot = relative(process.cwd(), webDist) || "dist/web";
  app.use(
    `${basePath}/*`,
    serveStatic({
      root: relRoot,
      rewriteRequestPath: (path) => {
        const stripped = basePath && path.startsWith(basePath) ? path.slice(basePath.length) : path;
        return stripped || "/";
      },
    }),
  );

  const spaHandler = (c: { html: (s: string) => Response | Promise<Response> }) => c.html(sendIndex());
  if (basePath) {
    app.get(basePath, spaHandler as never);
    app.get(`${basePath}/`, spaHandler as never);
    app.get(`${basePath}/session/:id`, spaHandler as never);
    app.get(`${basePath}/compare`, spaHandler as never);
    app.get(`${basePath}/settings`, spaHandler as never);
  } else {
    app.get("/", spaHandler as never);
    app.get("/session/:id", spaHandler as never);
    app.get("/compare", spaHandler as never);
    app.get("/settings", spaHandler as never);
  }
} else {
  app.get(basePath || "/", (c) =>
    c.text("Сборка фронта не найдена. Выполните: npm run build", 503),
  );
}

serve({ fetch: app.fetch, port, hostname: process.env.BIND_HOST || "0.0.0.0" }, (info) => {
  console.log(
    `results-ui http://${info.address}:${info.port}${basePath || ""} (read-only Postgres)`,
  );
});

export { app, db };
