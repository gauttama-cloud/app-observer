import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { detectPassiveAlerts, looksLikeErrorScreen } from "../server/alerts.js";
import { gestureKind } from "../server/gestures.js";
import { maskDigits, summarizeSessions, renderManagementReportHtml } from "../server/report.js";

describe("passive alerts", () => {
  it("detects universal error screen by className", () => {
    assert.equal(
      looksLikeErrorScreen("window_state_changed", { className: "FooErrorActivity" }),
      true,
    );
    assert.equal(
      looksLikeErrorScreen("window_state_changed", { className: "MainActivity" }),
      false,
    );
    assert.equal(looksLikeErrorScreen("session_error", {}), true);
  });

  it("detects long idle between operator gestures", () => {
    const events = [
      {
        id: "1",
        timestampMs: 1000,
        type: "tap",
        gesture: gestureKind("tap"),
        payload: {},
      },
      {
        id: "2",
        timestampMs: 12_000,
        type: "tap",
        gesture: gestureKind("tap"),
        payload: {},
      },
    ];
    const alerts = detectPassiveAlerts(events, { idleGapMs: 8000 });
    assert.equal(alerts.length, 1);
    assert.equal(alerts[0].kind, "long_idle");
    assert.equal(alerts[0].eventId, "2");
    assert.ok((alerts[0].gapMs ?? 0) >= 8000);
  });

  it("does not alert below threshold", () => {
    const events = [
      { id: "1", timestampMs: 1000, type: "tap", gesture: gestureKind("tap"), payload: {} },
      { id: "2", timestampMs: 5000, type: "swipe", gesture: gestureKind("swipe"), payload: {} },
    ];
    assert.equal(detectPassiveAlerts(events, { idleGapMs: 8000 }).length, 0);
  });
});

describe("management report", () => {
  it("masks digits and summarizes", () => {
    assert.equal(maskDigits("demo-12-ab"), "demo-##-ab");
    const report = summarizeSessions([
      {
        id: "s1",
        targetPackage: "com.example.app",
        startedAtMs: 1,
        endedAtMs: 2,
        status: "ENDED",
        deviceToken: "dev",
        eventCount: 10,
        avgLatencyMs: 100,
        hungCount: 1,
        frameCount: 0,
        tapCount: 2,
        previewFrameId: null,
        previewImagePath: null,
        sumLatencyMs: 200,
        sumHungLatencyMs: 50,
        latencySampleCount: 2,
        recordedMs: 1,
      },
      {
        id: "s2",
        targetPackage: "com.example.app",
        startedAtMs: 3,
        endedAtMs: 4,
        status: "ENDED",
        deviceToken: "dev",
        eventCount: 5,
        avgLatencyMs: 300,
        hungCount: 2,
        frameCount: 1,
        tapCount: 1,
        previewFrameId: "f1",
        previewImagePath: "/sessions/s2/frames/f1/image",
        sumLatencyMs: 600,
        sumHungLatencyMs: 100,
        latencySampleCount: 2,
        recordedMs: 1,
      },
    ]);
    assert.ok(report.loss.estimate);
    assert.equal(report.sessionCount, 2);
    assert.equal(report.hungCount, 3);
    assert.equal(report.avgLatencyMs, 200);
    assert.deepEqual(report.apps, ["com.example.app"]);
    const html = renderManagementReportHtml(report);
    assert.match(html, /Автоотчёт/);
    assert.match(html, /Печать/);
    assert.ok(html.includes("com.example.app"));
  });
});
