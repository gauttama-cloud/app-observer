import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { nextSkipTarget, prevSkipTarget } from "../web/src/lib/playerNav.js";

describe("playerNav skip pause", () => {
  const points = [
    { timestampMs: 1000, kind: "frame" as const },
    { timestampMs: 2000, kind: "gesture" as const },
    { timestampMs: 2500, kind: "frame" as const },
    { timestampMs: 12000, kind: "frame" as const }, // long idle from 2500
    { timestampMs: 13000, kind: "gesture" as const },
    { timestampMs: 14000, kind: "hung" as const },
  ];

  it("jumps to next gesture", () => {
    assert.equal(nextSkipTarget(1000, points, 8000), 2000);
    assert.equal(nextSkipTarget(2000, points, 8000), 13000);
  });

  it("skips idle gap when only frames remain", () => {
    const framesOnly = [
      { timestampMs: 0, kind: "frame" as const },
      { timestampMs: 1000, kind: "frame" as const },
      { timestampMs: 12000, kind: "frame" as const },
    ];
    assert.equal(nextSkipTarget(0, framesOnly, 8000), 12000);
  });

  it("prev returns previous gesture", () => {
    assert.equal(prevSkipTarget(13000, points), 2000);
    assert.equal(prevSkipTarget(14000, points), 13000);
  });

  it("returns null at ends", () => {
    assert.equal(nextSkipTarget(14000, points, 8000), null);
    assert.equal(prevSkipTarget(1000, points), null);
  });
});
