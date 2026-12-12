import assert from "node:assert/strict";
import { after, before, describe, it } from "node:test";
import { Hono } from "hono";
import { authMiddleware } from "../server/auth.js";
import { createPool, type Db } from "../server/db.js";
import {
  compareSessions,
  getFrameImage,
  getSessionDetail,
  listDevices,
  listPackages,
  listSessions,
} from "../server/queries.js";
import { buildManagementReport, renderManagementReportHtml } from "../server/report.js";

const RO_URL =
  process.env.DATABASE_URL ||
  "postgresql://results_ro:results_ro_local@127.0.0.1:5432/app_observer";

function buildApi(db: Db) {
  const api = new Hono();
  api.use("*", authMiddleware());
  api.get("/packages", async (c) => c.json({ packages: await listPackages(db) }));
  api.get("/devices", async (c) => c.json({ devices: await listDevices(db) }));
  api.get("/sessions", async (c) => {
    const sessions = await listSessions(db, {
      packageName: c.req.query("package") || undefined,
      status: c.req.query("status") || undefined,
      deviceToken: c.req.query("device") || undefined,
      eventType: c.req.query("eventType") || undefined,
    });
    return c.json({ sessions });
  });
  api.get("/sessions/compare", async (c) => {
    const left = c.req.query("left");
    const right = c.req.query("right");
    if (!left || !right) return c.json({ error: "Нужны left и right" }, 400);
    const cmp = await compareSessions(db, left, right);
    if (!cmp) return c.json({ error: "Сессия не найдена" }, 404);
    return c.json(cmp);
  });
  api.get("/report", async (c) => {
    const report = await buildManagementReport(db, {
      packageName: c.req.query("package") || undefined,
    });
    return c.json(report);
  });
  api.get("/report.html", async (c) => {
    const report = await buildManagementReport(db, {});
    return c.html(renderManagementReportHtml(report));
  });
  api.get("/sessions/:id", async (c) => {
    const detail = await getSessionDetail(db, c.req.param("id"));
    if (!detail) return c.json({ error: "Сессия не найдена" }, 404);
    return c.json(detail);
  });
  api.get("/sessions/:id/frames/:frameId/image", async (c) => {
    const img = await getFrameImage(db, c.req.param("id"), c.req.param("frameId"));
    if (!img) return c.json({ error: "Кадр не найден" }, 404);
    return new Response(new Uint8Array(img.bytes), {
      headers: { "Content-Type": img.mime },
    });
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
    assert.ok(body.sessions.some((s: { id: string }) => s.id === "demo-results-calc-1"));
  });

  it("GET /sessions/:id includes frames mode", async () => {
    const res = await api.request("/sessions/demo-results-calc-1");
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.live.mode, "frames");
    assert.ok(body.frames.length >= 1);
  });

  it("GET frame image", async () => {
    const detail = await (await api.request("/sessions/demo-results-calc-1")).json();
    const frameId = detail.frames[0].id;
    const res = await api.request(`/sessions/demo-results-calc-1/frames/${frameId}/image`);
    assert.equal(res.status, 200);
    assert.match(res.headers.get("content-type") || "", /image\//);
  });

  it("GET /sessions/compare", async () => {
    const res = await api.request(
      "/sessions/compare?left=demo-results-calc-1&right=demo-results-maps-1",
    );
    assert.equal(res.status, 200);
    const body = await res.json();
    assert.equal(body.left.id, "demo-results-calc-1");
  });

  it("GET /report and report.html", async () => {
    const json = await api.request("/report?hourlyRate=100");
    assert.equal(json.status, 200);
    const body = await json.json();
    assert.ok(body.sessionCount >= 1);
    assert.ok(Array.isArray(body.apps));
    assert.ok(body.loss?.estimate);
    assert.equal(body.loss.params.hourlyRateRub, 100);

    const html = await api.request("/report.html?hourlyRate=100");
    assert.equal(html.status, 200);
    const text = await html.text();
    assert.match(text, /Автоотчёт/);
    assert.match(text, /Калькулятор потерь/);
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
