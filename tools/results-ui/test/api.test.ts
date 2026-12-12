import assert from "node:assert/strict";
import { after, before, describe, it } from "node:test";
import { Hono } from "hono";
import { authMiddleware } from "../server/auth.js";
import { createPool, type Db } from "../server/db.js";
import { getSessionDetail, listPackages, listSessions } from "../server/queries.js";

const RO_URL =
  process.env.DATABASE_URL ||
  "postgresql://results_ro:results_ro_local@127.0.0.1:5432/app_observer";

function buildApi(db: Db) {
  const api = new Hono();
  api.use("*", authMiddleware());
  api.get("/packages", async (c) => c.json({ packages: await listPackages(db) }));
  api.get("/sessions", async (c) => {
    const sessions = await listSessions(db, {
      packageName: c.req.query("package") || undefined,
      status: c.req.query("status") || undefined,
    });
    return c.json({ sessions });
  });
  api.get("/sessions/:id", async (c) => {
    const detail = await getSessionDetail(db, c.req.param("id"));
    if (!detail) return c.json({ error: "Сессия не найдена" }, 404);
    return c.json(detail);
  });
  return api;
}

describe("results-ui API", () => {
  let db: Db;
  let api: Hono;

  before(async () => {
    db = createPool(RO_URL);
    api = buildApi(db);
  });

  after(async () => {
    await db.end();
    delete process.env.RESULTS_UI_TOKEN;
  });

  it("GET /sessions returns seeded runs", async () => {
    const res = await api.request("/sessions");
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.ok(Array.isArray(body.sessions));
    assert.ok(body.sessions.some((s: { id: string }) => s.id === "demo-results-calc-1"));
  });

  it("GET /sessions/:id returns detail", async () => {
    const res = await api.request("/sessions/demo-results-maps-1");
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.session.id, "demo-results-maps-1");
    assert.ok(body.gestures.some((g: { kind: string }) => g.kind === "swipe"));
  });

  it("404 for unknown session", async () => {
    const res = await api.request("/sessions/missing");
    assert.equal(res.status, 404);
  });

  it("token auth rejects without bearer when RESULTS_UI_TOKEN set", async () => {
    process.env.RESULTS_UI_TOKEN = "secret-test-token";
    const secured = buildApi(db);
    const denied = await secured.request("/sessions");
    assert.equal(denied.status, 401);
    const ok = await secured.request("/sessions", {
      headers: { Authorization: "Bearer secret-test-token" },
    });
    assert.equal(ok.status, 200);
    delete process.env.RESULTS_UI_TOKEN;
  });
});
