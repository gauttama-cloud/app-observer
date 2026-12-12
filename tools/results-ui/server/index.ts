import { serve } from "@hono/node-server";
import { serveStatic } from "@hono/node-server/serve-static";
import { Hono } from "hono";
import { readFileSync, existsSync } from "node:fs";
import { dirname, join, relative } from "node:path";
import { fileURLToPath } from "node:url";
import { authMiddleware } from "./auth.js";
import { createPool } from "./db.js";
import { getSessionDetail, listPackages, listSessions } from "./queries.js";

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

api.get("/packages", async (c) => {
  const packages = await listPackages(db);
  return c.json({ packages });
});

api.get("/sessions", async (c) => {
  const packageName = c.req.query("package") || undefined;
  const status = c.req.query("status") || undefined;
  const limit = c.req.query("limit") ? Number(c.req.query("limit")) : undefined;
  const sessions = await listSessions(db, { packageName, status, limit });
  return c.json({ sessions });
});

api.get("/sessions/:id", async (c) => {
  const detail = await getSessionDetail(db, c.req.param("id"));
  if (!detail) return c.json({ error: "Сессия не найдена" }, 404);
  return c.json(detail);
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

  const spaHandler = (c: { html: (s: string) => Response }) => c.html(sendIndex());
  if (basePath) {
    app.get(basePath, spaHandler);
    app.get(`${basePath}/`, spaHandler);
    app.get(`${basePath}/session/:id`, spaHandler);
  } else {
    app.get("/", spaHandler);
    app.get("/session/:id", spaHandler);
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
