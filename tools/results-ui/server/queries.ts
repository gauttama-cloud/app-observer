import type pg from "pg";
import { GESTURE_LABELS_RU, gestureKind, isGestureEvent, type GestureKind } from "./gestures.js";

export type SessionRow = {
  id: string;
  targetPackage: string | null;
  startedAtMs: number;
  endedAtMs: number | null;
  status: string;
  eventCount: number;
  avgLatencyMs: number | null;
  hungCount: number;
};

export type LatencyPoint = {
  timestampMs: number;
  latencyMs: number;
  actionType: string | null;
  hung: boolean;
  screenClass: string | null;
};

export type TimelineEvent = {
  id: string;
  timestampMs: number;
  source: string;
  type: string;
  gesture: GestureKind;
  gestureLabel: string;
  seq: number;
  operatorActionId: string | null;
  payload: Record<string, unknown>;
  latencyMs: number | null;
  hung: boolean | null;
};

export type SessionDetail = {
  session: SessionRow & { deviceToken: string | null };
  apps: string[];
  gestures: { kind: GestureKind; label: string; count: number }[];
  timeline: TimelineEvent[];
  latency: LatencyPoint[];
  stats: {
    eventCount: number;
    gestureCount: number;
    avgLatencyMs: number | null;
    maxLatencyMs: number | null;
    hungCount: number;
    success: boolean;
  };
};

function num(v: unknown): number | null {
  if (v == null || v === "") return null;
  const n = typeof v === "number" ? v : Number(v);
  return Number.isFinite(n) ? n : null;
}

function parsePayload(raw: string): Record<string, unknown> {
  try {
    const v = JSON.parse(raw);
    return v && typeof v === "object" ? (v as Record<string, unknown>) : {};
  } catch {
    return {};
  }
}

export async function listPackages(db: pg.Pool): Promise<string[]> {
  const r = await db.query<{ target_package: string }>(
    `SELECT DISTINCT target_package
     FROM sessions
     WHERE target_package IS NOT NULL AND target_package <> ''
     ORDER BY target_package`,
  );
  return r.rows.map((row) => row.target_package);
}

export async function listSessions(
  db: pg.Pool,
  filters: { packageName?: string; status?: string; limit?: number } = {},
): Promise<SessionRow[]> {
  const params: unknown[] = [];
  const where: string[] = [];

  if (filters.packageName) {
    params.push(filters.packageName);
    where.push(`s.target_package = $${params.length}`);
  }
  if (filters.status) {
    params.push(filters.status.toUpperCase());
    where.push(`upper(s.status) = $${params.length}`);
  }

  const limit = Math.min(Math.max(filters.limit ?? 100, 1), 500);
  params.push(limit);

  const sql = `
    SELECT
      s.id,
      s.target_package,
      s.started_at_ms,
      s.ended_at_ms,
      s.status,
      (SELECT count(*)::int FROM events e WHERE e.session_id = s.id) AS event_count,
      (
        SELECT avg(
          CASE
            WHEN (e.payload_json::jsonb ->> 'latencyMs') ~ '^[0-9]+([.][0-9]+)?$'
              THEN (e.payload_json::jsonb ->> 'latencyMs')::double precision
          END
        )
        FROM events e
        WHERE e.session_id = s.id AND e.type IN ('latency', 'ui_latency')
      ) AS avg_latency_ms,
      (
        SELECT count(*)::int
        FROM events e
        WHERE e.session_id = s.id
          AND e.type IN ('latency', 'ui_latency')
          AND (e.payload_json::jsonb ->> 'hung') = 'true'
      ) AS hung_count
    FROM sessions s
    ${where.length ? `WHERE ${where.join(" AND ")}` : ""}
    ORDER BY s.started_at_ms DESC
    LIMIT $${params.length}
  `;

  const r = await db.query(sql, params);
  return r.rows.map((row) => ({
    id: row.id as string,
    targetPackage: (row.target_package as string | null) ?? null,
    startedAtMs: Number(row.started_at_ms),
    endedAtMs: row.ended_at_ms == null ? null : Number(row.ended_at_ms),
    status: row.status as string,
    eventCount: Number(row.event_count ?? 0),
    avgLatencyMs: num(row.avg_latency_ms),
    hungCount: Number(row.hung_count ?? 0),
  }));
}

export async function getSessionDetail(db: pg.Pool, sessionId: string): Promise<SessionDetail | null> {
  const s = await db.query(
    `SELECT id, target_package, started_at_ms, ended_at_ms, status, device_token
     FROM sessions WHERE id = $1`,
    [sessionId],
  );
  if (!s.rowCount) return null;
  const session = s.rows[0];

  const ev = await db.query(
    `SELECT id, timestamp_ms, source, type, payload_json, seq, operator_action_id
     FROM events
     WHERE session_id = $1
     ORDER BY seq ASC, elapsed_realtime_nanos ASC, timestamp_ms ASC`,
    [sessionId],
  );

  const timeline: TimelineEvent[] = [];
  const latency: LatencyPoint[] = [];
  const gestureCounts = new Map<GestureKind, number>();
  const apps = new Set<string>();

  if (session.target_package) apps.add(session.target_package as string);

  for (const row of ev.rows) {
    const payload = parsePayload(row.payload_json as string);
    const type = row.type as string;
    const kind = gestureKind(type);
    const latencyMs = num(payload.latencyMs);
    const hung = payload.hung === true || payload.hung === "true";

    if (typeof payload.packageName === "string" && payload.packageName) {
      apps.add(payload.packageName);
    }

    if (isGestureEvent(type)) {
      gestureCounts.set(kind, (gestureCounts.get(kind) ?? 0) + 1);
    }

    if ((type === "latency" || type === "ui_latency") && latencyMs != null) {
      latency.push({
        timestampMs: Number(row.timestamp_ms),
        latencyMs,
        actionType: typeof payload.actionType === "string" ? payload.actionType : null,
        hung,
        screenClass: typeof payload.screenClass === "string" ? payload.screenClass : null,
      });
    }

    timeline.push({
      id: row.id as string,
      timestampMs: Number(row.timestamp_ms),
      source: row.source as string,
      type,
      gesture: kind,
      gestureLabel: GESTURE_LABELS_RU[kind],
      seq: Number(row.seq ?? 0),
      operatorActionId: (row.operator_action_id as string | null) ?? null,
      payload,
      latencyMs: type === "latency" || type === "ui_latency" ? latencyMs : null,
      hung: type === "latency" || type === "ui_latency" ? hung : null,
    });
  }

  const latencies = latency.map((p) => p.latencyMs);
  const avgLatencyMs =
    latencies.length === 0 ? null : latencies.reduce((a, b) => a + b, 0) / latencies.length;
  const maxLatencyMs = latencies.length === 0 ? null : Math.max(...latencies);
  const hungCount = latency.filter((p) => p.hung).length;
  const status = String(session.status).toUpperCase();
  const success = status !== "ERROR" && status !== "FAILED" && hungCount === 0;

  const gestures = (["tap", "swipe", "scroll", "input", "back"] as GestureKind[])
    .filter((k) => (gestureCounts.get(k) ?? 0) > 0)
    .map((k) => ({ kind: k, label: GESTURE_LABELS_RU[k], count: gestureCounts.get(k)! }));

  return {
    session: {
      id: session.id as string,
      targetPackage: (session.target_package as string | null) ?? null,
      startedAtMs: Number(session.started_at_ms),
      endedAtMs: session.ended_at_ms == null ? null : Number(session.ended_at_ms),
      status: session.status as string,
      deviceToken: (session.device_token as string | null) ?? null,
      eventCount: timeline.length,
      avgLatencyMs,
      hungCount,
    },
    apps: [...apps].sort(),
    gestures,
    timeline,
    latency,
    stats: {
      eventCount: timeline.length,
      gestureCount: gestures.reduce((n, g) => n + g.count, 0),
      avgLatencyMs,
      maxLatencyMs,
      hungCount,
      success,
    },
  };
}
