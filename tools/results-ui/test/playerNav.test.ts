import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  nextSkipTarget,
  prevSkipTarget,
  SKIP_PAUSE_GAP_MS,
} from "../web/src/lib/playerNav.js";

describe("playerNav skip pause", () => {
  it("default skip-pause threshold is 2 seconds", () => {
    assert.equal(SKIP_PAUSE_GAP_MS, 2_000);
  });

  const points = [
    { timestampMs: 1000, kind: "frame" as const },
    { timestampMs: 2000, kind: "gesture" as const },
    { timestampMs: 2500, kind: "frame" as const },
    { timestampMs: 12000, kind: "frame" as const }, // long idle from 2500
    { timestampMs: 13000, kind: "gesture" as const },
    { timestampMs: 14000, kind: "hung" as const },
  ];

  it("jumps to next gesture", () => {
    assert.equal(nextSkipTarget(1000, points), 2000);
    assert.equal(nextSkipTarget(2000, points), 13000);
  });

  it("skips idle gap when only frames remain", () => {
    const framesOnly = [
      { timestampMs: 0, kind: "frame" as const },
      { timestampMs: 1000, kind: "frame" as const },
      { timestampMs: 12000, kind: "frame" as const },
    ];
    assert.equal(nextSkipTarget(0, framesOnly), 12000);
  });

  it("skips short gaps at the 2s threshold", () => {
    const shortGap = [
      { timestampMs: 0, kind: "frame" as const },
      { timestampMs: 500, kind: "frame" as const },
      // 2.0s empty after 500 → target
      { timestampMs: 2500, kind: "frame" as const },
      { timestampMs: 2700, kind: "frame" as const },
    ];
    assert.equal(nextSkipTarget(0, shortGap, SKIP_PAUSE_GAP_MS), 2500);
    // Below threshold: keep walking densely until a ≥2s gap (none) → first after cursor
    const dense = [
      { timestampMs: 0, kind: "frame" as const },
      { timestampMs: 1000, kind: "frame" as const },
      { timestampMs: 2900, kind: "frame" as const }, // gap 1.9s from 1000 — under 2s
    ];
    assert.equal(nextSkipTarget(0, dense, SKIP_PAUSE_GAP_MS), 1000);
  });

  it("prev returns previous gesture", () => {
    assert.equal(prevSkipTarget(13000, points), 2000);
    assert.equal(prevSkipTarget(14000, points), 13000);
  });

  it("returns null at ends", () => {
    assert.equal(nextSkipTarget(14000, points), null);
    assert.equal(prevSkipTarget(1000, points), null);
  });
});
