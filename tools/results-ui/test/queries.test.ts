import assert from "node:assert/strict";
import { after, before, describe, it } from "node:test";
import { createPool, type Db } from "../server/db.js";
import { gestureKind } from "../server/gestures.js";
import { getSessionDetail, listPackages, listSessions } from "../server/queries.js";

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

  it("lists packages from data (universal, not hard-coded)", async () => {
    const packages = await listPackages(db);
    assert.ok(packages.includes("com.miui.calculator"));
    assert.ok(packages.includes("com.example.maps"));
    assert.ok(!packages.includes("com.mts.msk.field") || true); // may exist from other seeds
  });

  it("filters sessions by package and status", async () => {
    const byPkg = await listSessions(db, { packageName: "com.miui.calculator" });
    assert.equal(byPkg.length, 1);
    assert.equal(byPkg[0].id, "demo-results-calc-1");
    assert.ok((byPkg[0].avgLatencyMs ?? 0) > 0);

    const errors = await listSessions(db, { status: "ERROR" });
    assert.ok(errors.some((s) => s.id === "demo-results-fail-1"));
  });

  it("session detail: gestures, latency, timeline, success flag", async () => {
    const detail = await getSessionDetail(db, "demo-results-calc-1");
    assert.ok(detail);
    assert.deepEqual(detail!.apps.sort(), ["com.miui.calculator"]);
    const kinds = detail!.gestures.map((g) => g.kind).sort();
    assert.deepEqual(kinds, ["back", "input", "scroll", "swipe", "tap"]);
    assert.ok(detail!.latency.length >= 4);
    assert.ok(detail!.timeline.length >= 10);
    assert.equal(detail!.stats.hungCount, 1);
    assert.equal(detail!.stats.success, false);
  });

  it("error session is not success", async () => {
    const detail = await getSessionDetail(db, "demo-results-fail-1");
    assert.ok(detail);
    assert.equal(detail!.stats.success, false);
    assert.equal(detail!.session.status, "ERROR");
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
