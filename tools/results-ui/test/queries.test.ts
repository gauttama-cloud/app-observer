import assert from "node:assert/strict";
import { after, before, describe, it } from "node:test";
import { createPool, type Db } from "../server/db.js";
import { gestureKind } from "../server/gestures.js";
import {
  compareSessions,
  getFrameImage,
  getSessionDetail,
  listDevices,
  listPackages,
  listSessions,
} from "../server/queries.js";

const RO_URL =
  process.env.DATABASE_URL ||
  "postgresql://results_ro:results_ro_local@127.0.0.1:5432/app_observer";

describe("results-ui queries (Postgres seed)", () => {
  let db: Db;

  before(async () => {
    db = createPool(RO_URL);
    await db.query("SELECT 1");
  });

  after(async () => {
    await db.end();
  });

  it("lists packages and devices (universal)", async () => {
    const packages = await listPackages(db);
    assert.ok(packages.includes("com.miui.calculator"));
    assert.ok(packages.includes("com.example.maps"));
    const devices = await listDevices(db);
    assert.ok(devices.includes("demo-device-a"));
  });

  it("filters sessions by package, device, event type", async () => {
    const byPkg = await listSessions(db, { packageName: "com.miui.calculator" });
    assert.equal(byPkg.length, 1);
    assert.equal(byPkg[0].id, "demo-results-calc-1");
    assert.ok(byPkg[0].frameCount >= 1);
    assert.ok(byPkg[0].tapCount >= 1);
    assert.ok(byPkg[0].previewFrameId);
    assert.ok(byPkg[0].previewImagePath?.includes("/frames/"));

    const byDevice = await listSessions(db, { deviceToken: "demo-device-b" });
    assert.ok(byDevice.some((s) => s.id === "demo-results-maps-1"));

    const byType = await listSessions(db, { eventType: "session_error" });
    assert.ok(byType.some((s) => s.id === "demo-results-fail-1"));
  });

  it("session detail: taps latency, heatmap, frames, hung, idle alert", async () => {
    const detail = await getSessionDetail(db, "demo-results-calc-1");
    assert.ok(detail);
    assert.equal(detail!.live.mode, "frames");
    assert.ok(detail!.frames.length >= 2);
    assert.ok(detail!.tapLatencies.some((t) => t.latencyMs != null));
    assert.ok(detail!.heatmap.length >= 1);
    assert.equal(detail!.stats.hungCount, 1);
    assert.equal(detail!.stats.success, false);
    assert.ok(detail!.session.deviceToken);
    assert.ok(detail!.alerts.some((a) => a.kind === "long_idle"));
    assert.ok(detail!.stats.alertCount >= 1);
  });

  it("error screen alert on fail session", async () => {
    const detail = await getSessionDetail(db, "demo-results-fail-1");
    assert.ok(detail);
    assert.ok(detail!.alerts.some((a) => a.kind === "error_screen"));
  });

  it("serves masked frame bytes", async () => {
    const detail = await getSessionDetail(db, "demo-results-calc-1");
    assert.ok(detail && detail.frames[0]);
    const img = await getFrameImage(db, "demo-results-calc-1", detail!.frames[0].id);
    assert.ok(img);
    assert.ok(img!.bytes.length > 20);
    assert.match(img!.mime, /image\//);
  });

  it("compares two sessions", async () => {
    const cmp = await compareSessions(db, "demo-results-calc-1", "demo-results-maps-1");
    assert.ok(cmp);
    assert.equal(cmp!.left.id, "demo-results-calc-1");
    assert.equal(cmp!.right.id, "demo-results-maps-1");
    assert.equal(typeof cmp!.delta.hungCount, "number");
  });

  it("fallback reconstructed when no frames", async () => {
    const detail = await getSessionDetail(db, "demo-results-fail-1");
    assert.ok(detail);
    assert.equal(detail!.live.mode, "reconstructed");
  });

  it("read-only role cannot write", async () => {
    await assert.rejects(
      () =>
        db.query(
          `INSERT INTO sessions (id, target_package, started_at_ms, status)
           VALUES ('should-fail', 'x', 1, 'ACTIVE')`,
        ),
      /read-only|permission denied|cannot execute/i,
    );
  });
});

describe("gesture mapping", () => {
  it("maps known event types", () => {
    assert.equal(gestureKind("tap"), "tap");
    assert.equal(gestureKind("view_clicked"), "tap");
    assert.equal(gestureKind("swipe"), "swipe");
    assert.equal(gestureKind("view_scrolled"), "scroll");
    assert.equal(gestureKind("view_text_changed"), "input");
    assert.equal(gestureKind("back"), "back");
    assert.equal(gestureKind("latency"), "other");
  });
});
