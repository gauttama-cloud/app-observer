import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { observerConfigured, proxyObserver } from "../server/observerProxy.js";

describe("observerProxy fail-closed", () => {
  it("without OBSERVER_SERVER_URL returns 503 and configured=false", async () => {
    const prev = process.env.OBSERVER_SERVER_URL;
    delete process.env.OBSERVER_SERVER_URL;
    try {
      assert.equal(observerConfigured(), false);
      const res = await proxyObserver("/admin/auth/status");
      assert.equal(res.status, 503);
      const body = (await res.json()) as { configured?: boolean; error?: string };
      assert.equal(body.configured, false);
      assert.match(String(body.error || ""), /fail-closed|OBSERVER_SERVER_URL/i);
    } finally {
      if (prev === undefined) delete process.env.OBSERVER_SERVER_URL;
      else process.env.OBSERVER_SERVER_URL = prev;
    }
  });
});
