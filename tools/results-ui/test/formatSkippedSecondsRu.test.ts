import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { formatSkippedSecondsRu } from "../web/src/lib/playerNav.js";

describe("formatSkippedSecondsRu", () => {
  it("uses секунда for 1, 21, 101", () => {
    assert.equal(formatSkippedSecondsRu(1000), "1 секунда");
    assert.equal(formatSkippedSecondsRu(21_000), "21 секунда");
    assert.equal(formatSkippedSecondsRu(101_000), "101 секунда");
  });

  it("uses секунды for 2–4 (and 22–24), not teens", () => {
    assert.equal(formatSkippedSecondsRu(2000), "2 секунды");
    assert.equal(formatSkippedSecondsRu(3000), "3 секунды");
    assert.equal(formatSkippedSecondsRu(4000), "4 секунды");
    assert.equal(formatSkippedSecondsRu(42_000), "42 секунды");
  });

  it("uses секунд for 0, 5+, and 11–14", () => {
    assert.equal(formatSkippedSecondsRu(0), "0 секунд");
    assert.equal(formatSkippedSecondsRu(5000), "5 секунд");
    assert.equal(formatSkippedSecondsRu(11_000), "11 секунд");
    assert.equal(formatSkippedSecondsRu(12_000), "12 секунд");
    assert.equal(formatSkippedSecondsRu(14_000), "14 секунд");
    assert.equal(formatSkippedSecondsRu(242_000), "242 секунды");
  });

  it("rounds milliseconds to whole seconds", () => {
    assert.equal(formatSkippedSecondsRu(1499), "1 секунда");
    assert.equal(formatSkippedSecondsRu(1500), "2 секунды");
  });
});
