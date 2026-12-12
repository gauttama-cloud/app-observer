import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  computeLossEstimate,
  periodFromWasteMs,
  DEFAULT_HOURLY_RATE_RUB,
  DEFAULT_WORK_DAY_HOURS,
  DEFAULT_WORK_DAYS_PER_MONTH,
} from "../server/loss.js";
import { summarizeSessions } from "../server/report.js";
import type { SessionRow } from "../server/queries.js";

describe("loss calculator formula", () => {
  it("periodFromWasteMs converts ms to rub at rate", () => {
    // 1 hour hang at 100 ₽/h → 100 ₽
    const p = periodFromWasteMs(3_600_000, 100);
    assert.equal(p.wasteHours, 1);
    assert.equal(p.companyRub, 100);
    assert.equal(p.personRub, 100);
  });

  it("extrapolates hang rate to day and month", () => {
    // 1 hour recorded, 6 minutes hang (0.1 rate) → day 8h * 0.1 = 0.8h → 80 ₽ at 100/h
    const est = computeLossEstimate(
      {
        sessionCount: 2,
        recordedMs: 3_600_000,
        hangWasteMs: 360_000,
        totalLatencyMs: 500_000,
        latencySampleCount: 10,
        hungCount: 3,
      },
      { hourlyRateRub: 100, workDayHours: 8, workDaysPerMonth: 21 },
    );
    assert.equal(est.estimate, true);
    assert.ok(est.hangRate != null && Math.abs(est.hangRate - 0.1) < 1e-9);
    assert.ok(Math.abs(est.workDay.wasteHours - 0.8) < 1e-9);
    assert.ok(Math.abs(est.workDay.companyRub - 80) < 1e-6);
    assert.ok(Math.abs(est.workMonth.wasteHours - 0.8 * 21) < 1e-9);
    assert.ok(Math.abs(est.sessionPeriod.companyRub - 10) < 1e-6); // 0.1 h * 100
    assert.equal(est.metrics.avgLatencyMs, 50_000);
    assert.ok(est.formulaRu.length >= 3);
    assert.ok(est.assumptionsRu.some((a) => a.includes("Оценка")));
  });

  it("uses defaults when params omitted", () => {
    const est = computeLossEstimate({
      sessionCount: 0,
      recordedMs: 0,
      hangWasteMs: 0,
      totalLatencyMs: 0,
      latencySampleCount: 0,
      hungCount: 0,
    });
    assert.equal(est.params.hourlyRateRub, DEFAULT_HOURLY_RATE_RUB);
    assert.equal(est.params.workDayHours, DEFAULT_WORK_DAY_HOURS);
    assert.equal(est.params.workDaysPerMonth, DEFAULT_WORK_DAYS_PER_MONTH);
    assert.equal(est.hangRate, null);
    assert.equal(est.workDay.companyRub, 0);
  });

  it("report includes loss block from sessions", () => {
    const sessions: SessionRow[] = [
      {
        id: "s1",
        targetPackage: "com.example.app",
        startedAtMs: 0,
        endedAtMs: 3_600_000,
        status: "ENDED",
        deviceToken: "d",
        eventCount: 5,
        avgLatencyMs: 100,
        hungCount: 1,
        frameCount: 0,
        tapCount: 3,
        previewFrameId: null,
        previewImagePath: null,
        sumLatencyMs: 1000,
        sumHungLatencyMs: 500,
        latencySampleCount: 2,
        recordedMs: 3_600_000,
      },
    ];
    const report = summarizeSessions(sessions, {}, { hourlyRateRub: 200 });
    assert.ok(report.loss);
    assert.equal(report.loss.params.hourlyRateRub, 200);
    assert.ok(report.loss.sessionPeriod.companyRub > 0);
  });
});
