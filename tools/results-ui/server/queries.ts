import type pg from "pg";
import {
  DEFAULT_IDLE_GAP_MS,
  detectPassiveAlerts,
  type PassiveAlert,
} from "./alerts.js";
import { GESTURE_LABELS_RU, gestureKind, isGestureEvent, type GestureKind } from "./gestures.js";

export type SessionRow = {
  id: string;
  targetPackage: string | null;
  startedAtMs: number;
  endedAtMs: number | null;
  status: string;
  deviceToken: string | null;
  eventCount: number;
  avgLatencyMs: number | null;
  hungCount: number;
  frameCount: number;
  /** Число тапов (view_clicked / tap / click / long click). */
  tapCount: number;
  /** Превью последнего masked-кадра для списка (если таблица есть). */
  previewFrameId: string | null;
  previewImagePath: string | null;
  /** Σ latencyMs (latency/ui_latency). */
  sumLatencyMs: number;
  /** Σ latencyMs где hung=true. */
  sumHungLatencyMs: number;
  latencySampleCount: number;
  /** Длительность для калькулятора: ended−started или last_event−started. */
  recordedMs: number;
};

export type LatencyPoint = {
  timestampMs: number;
  latencyMs: number;
  actionType: string | null;
  hung: boolean;
  screenClass: string | null;
  operatorActionId: string | null;
};

export type TapLatency = {
  operatorActionId: string | null;
  gesture: GestureKind;
  gestureLabel: string;
  timestampMs: number;
  latencyMs: number | null;
  hung: boolean;
  screenClass: string | null;
  boundsCenterX: number | null;
  boundsCenterY: number | null;
};

export type HeatmapPoint = {
  x: number;
  y: number;
  weight: number;
  screenClass: string | null;
};

export type FrameMeta = {
  id: string;
  timestampMs: number;
  seq: number;
  width: number;
  height: number;
  mime: string;
  masked: boolean;
  screenClass: string | null;
  packageName: string | null;
  imagePath: string;
};

export type ScreenCue = {
  timestampMs: number;
  screenClass: string;
  packageName: string | null;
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
  /** Пассивные алерты, посчитанные при чтении (не пишутся в БД). */
  alerts: PassiveAlert[];
};

export type SessionDetail = {
  session: SessionRow & { aiAnalysisOptIn?: boolean | null; durationMs: number | null };
  apps: string[];
  gestures: { kind: GestureKind; label: string; count: number }[];
  timeline: TimelineEvent[];
  latency: LatencyPoint[];
  tapLatencies: TapLatency[];
  heatmap: HeatmapPoint[];
  frames: FrameMeta[];
  screenCues: ScreenCue[];
  alerts: PassiveAlert[];
  alertPolicy: { idleGapMs: number };
  live: {
    hasFrames: boolean;
    mode: "frames" | "reconstructed";
    note: string;
  };
  stats: {
    eventCount: number;
    gestureCount: number;
    avgLatencyMs: number | null;
    maxLatencyMs: number | null;
    hungCount: number;
    frameCount: number;
    alertCount: number;
    success: boolean;
  };
};

export type SessionFilters = {
  packageName?: string;
  status?: string;
  deviceToken?: string;
  sessionId?: string;
  eventType?: string;
  fromMs?: number;
  toMs?: number;
  limit?: number;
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

function boundsCenter(payload: Record<string, unknown>): { x: number; y: number } | null {
  const l = num(payload.boundsLeft);
  const t = num(payload.boundsTop);
  const r = num(payload.boundsRight);
  const b = num(payload.boundsBottom);
  if (l == null || t == null || r == null || b == null) return null;
  return { x: (l + r) / 2, y: (t + b) / 2 };
}

async function framesTableExists(db: pg.Pool): Promise<boolean> {
  const r = await db.query<{ exists: boolean }>(
    `SELECT EXISTS (
       SELECT 1 FROM information_schema.tables
       WHERE table_schema = 'public' AND table_name = 'session_frames'
     ) AS exists`,
  );
  return Boolean(r.rows[0]?.exists);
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

export async function listDevices(db: pg.Pool): Promise<string[]> {
  const r = await db.query<{ device_token: string }>(
    `SELECT DISTINCT device_token
     FROM sessions
     WHERE device_token IS NOT NULL AND device_token <> ''
     ORDER BY device_token`,
  );
  return r.rows.map((row) => row.device_token);
}

export async function listEventTypes(db: pg.Pool): Promise<string[]> {
  const r = await db.query<{ type: string }>(
    `SELECT DISTINCT type FROM events ORDER BY type`,
  );
  return r.rows.map((row) => row.type);
}

export async function listSessions(db: pg.Pool, filters: SessionFilters = {}): Promise<SessionRow[]> {
  const params: unknown[] = [];
  const where: string[] = [];
  const hasFrames = await framesTableExists(db);

  if (filters.packageName) {
    params.push(filters.packageName);
    where.push(`s.target_package = $${params.length}`);
  }
  if (filters.status) {
    params.push(filters.status.toUpperCase());
    where.push(`upper(s.status) = $${params.length}`);
  }
  if (filters.deviceToken) {
    params.push(filters.deviceToken);
    where.push(`s.device_token = $${params.length}`);
  }
  if (filters.sessionId) {
    params.push(`%${filters.sessionId}%`);
    where.push(`s.id ILIKE $${params.length}`);
  }
  if (filters.fromMs != null) {
    params.push(filters.fromMs);
    where.push(`s.started_at_ms >= $${params.length}`);
  }
  if (filters.toMs != null) {
    params.push(filters.toMs);
    where.push(`s.started_at_ms <= $${params.length}`);
  }
  if (filters.eventType) {
    params.push(filters.eventType);
    where.push(
      `EXISTS (SELECT 1 FROM events e0 WHERE e0.session_id = s.id AND e0.type = $${params.length})`,
    );
  }

  const limit = Math.min(Math.max(filters.limit ?? 100, 1), 500);
  params.push(limit);

  const frameCountExpr = hasFrames
    ? `(SELECT count(*)::int FROM session_frames f WHERE f.session_id = s.id AND f.masked = true)`
    : `0`;
  const previewFrameExpr = hasFrames
    ? `(SELECT f.id FROM session_frames f WHERE f.session_id = s.id AND f.masked = true ORDER BY f.seq DESC, f.timestamp_ms DESC LIMIT 1)`
    : `NULL`;

  const sql = `
    SELECT
      s.id,
      s.target_package,
      s.started_at_ms,
      s.ended_at_ms,
      s.status,
      s.device_token,
      (SELECT count(*)::int FROM events e WHERE e.session_id = s.id) AS event_count,
      (
        SELECT count(*)::int
        FROM events e
        WHERE e.session_id = s.id
          AND lower(e.type) IN ('tap', 'view_clicked', 'view_long_clicked', 'click')
      ) AS tap_count,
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
      ) AS hung_count,
      (
        SELECT coalesce(sum(
          CASE
            WHEN (e.payload_json::jsonb ->> 'latencyMs') ~ '^[0-9]+([.][0-9]+)?$'
              THEN (e.payload_json::jsonb ->> 'latencyMs')::double precision
            ELSE 0
          END
        ), 0)
        FROM events e
        WHERE e.session_id = s.id AND e.type IN ('latency', 'ui_latency')
      ) AS sum_latency_ms,
      (
        SELECT coalesce(sum(
          CASE
            WHEN (e.payload_json::jsonb ->> 'hung') = 'true'
              AND (e.payload_json::jsonb ->> 'latencyMs') ~ '^[0-9]+([.][0-9]+)?$'
              THEN (e.payload_json::jsonb ->> 'latencyMs')::double precision
            ELSE 0
          END
        ), 0)
        FROM events e
        WHERE e.session_id = s.id AND e.type IN ('latency', 'ui_latency')
      ) AS sum_hung_latency_ms,
      (
        SELECT count(*)::int
        FROM events e
        WHERE e.session_id = s.id AND e.type IN ('latency', 'ui_latency')
          AND (e.payload_json::jsonb ->> 'latencyMs') ~ '^[0-9]+([.][0-9]+)?$'
      ) AS latency_sample_count,
      (
        SELECT coalesce(max(e.timestamp_ms), s.started_at_ms)
        FROM events e WHERE e.session_id = s.id
      ) AS last_event_ms,
      ${frameCountExpr} AS frame_count,
      ${previewFrameExpr} AS preview_frame_id
    FROM sessions s
    ${where.length ? `WHERE ${where.join(" AND ")}` : ""}
    ORDER BY s.started_at_ms DESC
    LIMIT $${params.length}
  `;

  const r = await db.query(sql, params);
  return r.rows.map((row) => {
    const startedAtMs = Number(row.started_at_ms);
    const endedAtMs = row.ended_at_ms == null ? null : Number(row.ended_at_ms);
    const lastEventMs = Number(row.last_event_ms ?? startedAtMs);
    const endForDuration = endedAtMs != null ? endedAtMs : lastEventMs;
    const id = row.id as string;
    const previewFrameId = (row.preview_frame_id as string | null) ?? null;
    return {
      id,
      targetPackage: (row.target_package as string | null) ?? null,
      startedAtMs,
      endedAtMs,
      status: row.status as string,
      deviceToken: (row.device_token as string | null) ?? null,
      eventCount: Number(row.event_count ?? 0),
      avgLatencyMs: num(row.avg_latency_ms),
      hungCount: Number(row.hung_count ?? 0),
      frameCount: Number(row.frame_count ?? 0),
      tapCount: Number(row.tap_count ?? 0),
      previewFrameId,
      previewImagePath: previewFrameId
        ? `/sessions/${encodeURIComponent(id)}/frames/${encodeURIComponent(previewFrameId)}/image`
        : null,
      sumLatencyMs: Number(row.sum_latency_ms ?? 0),
      sumHungLatencyMs: Number(row.sum_hung_latency_ms ?? 0),
      latencySampleCount: Number(row.latency_sample_count ?? 0),
      recordedMs: Math.max(0, endForDuration - startedAtMs),
    };
  });
}

export function aggregateLossMetricsFromSessions(sessions: SessionRow[]) {
  return {
    sessionCount: sessions.length,
    recordedMs: sessions.reduce((a, s) => a + s.recordedMs, 0),
    hangWasteMs: sessions.reduce((a, s) => a + s.sumHungLatencyMs, 0),
    totalLatencyMs: sessions.reduce((a, s) => a + s.sumLatencyMs, 0),
    latencySampleCount: sessions.reduce((a, s) => a + s.latencySampleCount, 0),
    hungCount: sessions.reduce((a, s) => a + s.hungCount, 0),
  };
}

async function loadFrames(db: pg.Pool, sessionId: string): Promise<FrameMeta[]> {
  if (!(await framesTableExists(db))) return [];
  const r = await db.query(
    `SELECT id, timestamp_ms, seq, width, height, mime, masked, screen_class, package_name
     FROM session_frames
     WHERE session_id = $1 AND masked = true
     ORDER BY seq ASC, timestamp_ms ASC`,
    [sessionId],
  );
  return r.rows.map((row) => ({
    id: row.id as string,
    timestampMs: Number(row.timestamp_ms),
    seq: Number(row.seq ?? 0),
    width: Number(row.width),
    height: Number(row.height),
    mime: row.mime as string,
    masked: Boolean(row.masked),
    screenClass: (row.screen_class as string | null) ?? null,
    packageName: (row.package_name as string | null) ?? null,
    imagePath: `/sessions/${encodeURIComponent(sessionId)}/frames/${encodeURIComponent(row.id as string)}/image`,
  }));
}

export async function getFrameImage(
  db: pg.Pool,
  sessionId: string,
  frameId: string,
): Promise<{ mime: string; bytes: Buffer } | null> {
  if (!(await framesTableExists(db))) return null;
  const r = await db.query(
    `SELECT mime, inline_bytes, storage_path
     FROM session_frames
     WHERE session_id = $1 AND id = $2 AND masked = true`,
    [sessionId, frameId],
  );
  if (!r.rowCount) return null;
  const row = r.rows[0];
  const mime = (row.mime as string) || "image/jpeg";
  if (row.inline_bytes) {
    return { mime, bytes: Buffer.from(row.inline_bytes as Buffer) };
  }
  const storagePath = (row.storage_path as string | null)?.trim();
  if (storagePath) {
    const { readFile } = await import("node:fs/promises");
    const { join, isAbsolute } = await import("node:path");
    const root =
      process.env.FRAME_STORAGE_DIR?.trim() ||
      join(process.env.TMPDIR || "/tmp", "app-observer-frames");
    const abs = isAbsolute(storagePath) ? storagePath : join(root, storagePath);
    try {
      const bytes = await readFile(abs);
      if (bytes.length) return { mime, bytes };
    } catch {
      return null;
    }
  }
  return null;
}

export async function getSessionDetail(
  db: pg.Pool,
  sessionId: string,
  opts: { idleGapMs?: number } = {},
): Promise<SessionDetail | null> {
  const idleGapMs = opts.idleGapMs ?? DEFAULT_IDLE_GAP_MS;
  const s = await db.query(
    `SELECT id, target_package, started_at_ms, ended_at_ms, status, device_token, ai_analysis_opt_in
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
  const screenCues: ScreenCue[] = [];
  const latencyByAction = new Map<string, { latencyMs: number; hung: boolean }>();

  if (session.target_package) apps.add(session.target_package as string);

  for (const row of ev.rows) {
    const payload = parsePayload(row.payload_json as string);
    const type = row.type as string;
    const kind = gestureKind(type);
    const latencyMs = num(payload.latencyMs);
    const hung = payload.hung === true || payload.hung === "true";
    const opId = (row.operator_action_id as string | null) ?? null;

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
        operatorActionId: opId,
      });
      if (opId) latencyByAction.set(opId, { latencyMs, hung });
    }

    if (type === "window_state_changed" || type === "window_content_changed") {
      const cls =
        (typeof payload.className === "string" && payload.className) ||
        (typeof payload.screenClass === "string" && payload.screenClass) ||
        null;
      if (cls) {
        screenCues.push({
          timestampMs: Number(row.timestamp_ms),
          screenClass: cls,
          packageName: typeof payload.packageName === "string" ? payload.packageName : null,
        });
      }
    } else if (typeof payload.screenClass === "string" && payload.screenClass && isGestureEvent(type)) {
      screenCues.push({
        timestampMs: Number(row.timestamp_ms),
        screenClass: payload.screenClass,
        packageName: typeof payload.packageName === "string" ? payload.packageName : null,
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
      operatorActionId: opId,
      payload,
      latencyMs: type === "latency" || type === "ui_latency" ? latencyMs : null,
      hung: type === "latency" || type === "ui_latency" ? hung : null,
      alerts: [],
    });
  }

  const alerts = detectPassiveAlerts(timeline, { idleGapMs });
  const alertsByEvent = new Map<string, PassiveAlert[]>();
  for (const a of alerts) {
    const list = alertsByEvent.get(a.eventId) ?? [];
    list.push(a);
    alertsByEvent.set(a.eventId, list);
  }
  for (const item of timeline) {
    item.alerts = alertsByEvent.get(item.id) ?? [];
  }

  const tapLatencies: TapLatency[] = [];
  const heatMap = new Map<string, HeatmapPoint>();

  for (const item of timeline) {
    if (!isGestureEvent(item.type)) continue;
    const lat = item.operatorActionId ? latencyByAction.get(item.operatorActionId) : undefined;
    const center = boundsCenter(item.payload);
    const screen =
      typeof item.payload.screenClass === "string"
        ? item.payload.screenClass
        : typeof item.payload.className === "string"
          ? item.payload.className
          : null;
    tapLatencies.push({
      operatorActionId: item.operatorActionId,
      gesture: item.gesture,
      gestureLabel: item.gestureLabel,
      timestampMs: item.timestampMs,
      latencyMs: lat?.latencyMs ?? null,
      hung: lat?.hung ?? false,
      screenClass: screen,
      boundsCenterX: center?.x ?? null,
      boundsCenterY: center?.y ?? null,
    });
    if (center && (item.gesture === "tap" || item.gesture === "swipe")) {
      const key = `${Math.round(center.x / 20)}_${Math.round(center.y / 20)}_${screen ?? ""}`;
      const prev = heatMap.get(key);
      if (prev) prev.weight += 1;
      else heatMap.set(key, { x: center.x, y: center.y, weight: 1, screenClass: screen });
    }
  }

  const frames = await loadFrames(db, sessionId);
  const hasFrames = frames.length > 0;

  const latencies = latency.map((p) => p.latencyMs);
  const avgLatencyMs =
    latencies.length === 0 ? null : latencies.reduce((a, b) => a + b, 0) / latencies.length;
  const maxLatencyMs = latencies.length === 0 ? null : Math.max(...latencies);
  const hungCount = latency.filter((p) => p.hung).length;
  const status = String(session.status).toUpperCase();
  const success = status !== "ERROR" && status !== "FAILED" && hungCount === 0;
  const startedAtMs = Number(session.started_at_ms);
  const endedAtMs = session.ended_at_ms == null ? null : Number(session.ended_at_ms);

  const gestures = (["tap", "swipe", "scroll", "input", "back"] as GestureKind[])
    .filter((k) => (gestureCounts.get(k) ?? 0) > 0)
    .map((k) => ({ kind: k, label: GESTURE_LABELS_RU[k], count: gestureCounts.get(k)! }));

  // Уникальные screen cues по времени
  const cuesDedup: ScreenCue[] = [];
  for (const c of screenCues) {
    const last = cuesDedup[cuesDedup.length - 1];
    if (!last || last.screenClass !== c.screenClass || c.timestampMs - last.timestampMs > 200) {
      cuesDedup.push(c);
    }
  }

  const sumLatencyMs = latency.reduce((a, p) => a + p.latencyMs, 0);
  const sumHungLatencyMs = latency.filter((p) => p.hung).reduce((a, p) => a + p.latencyMs, 0);
  const endForDuration =
    endedAtMs != null
      ? endedAtMs
      : timeline.length
        ? timeline[timeline.length - 1].timestampMs
        : startedAtMs;

  return {
    session: {
      id: session.id as string,
      targetPackage: (session.target_package as string | null) ?? null,
      startedAtMs,
      endedAtMs,
      status: session.status as string,
      deviceToken: (session.device_token as string | null) ?? null,
      eventCount: timeline.length,
      avgLatencyMs,
      hungCount,
      frameCount: frames.length,
      tapCount: gestureCounts.get("tap") ?? 0,
      previewFrameId: frames.length ? frames[frames.length - 1].id : null,
      previewImagePath: frames.length ? frames[frames.length - 1].imagePath : null,
      sumLatencyMs,
      sumHungLatencyMs,
      latencySampleCount: latency.length,
      recordedMs: Math.max(0, endForDuration - startedAtMs),
      aiAnalysisOptIn: session.ai_analysis_opt_in as boolean | null,
      durationMs: endedAtMs != null ? endedAtMs - startedAtMs : null,
    },
    apps: [...apps].sort(),
    gestures,
    timeline,
    latency,
    tapLatencies,
    heatmap: [...heatMap.values()],
    frames,
    screenCues: cuesDedup,
    alerts,
    alertPolicy: { idleGapMs },
    live: {
      hasFrames,
      mode: hasFrames ? "frames" : "reconstructed",
      note: hasFrames
        ? "Живой экран и видео строятся по замаскированным кадрам."
        : "Кадров нет — запасной режим: реконструкция по screenClass/событиям. Включите opt-in кадров и ENABLE_SESSION_FRAMES.",
    },
    stats: {
      eventCount: timeline.length,
      gestureCount: gestures.reduce((n, g) => n + g.count, 0),
      avgLatencyMs,
      maxLatencyMs,
      hungCount,
      frameCount: frames.length,
      alertCount: alerts.length,
      success,
    },
  };
}

export async function compareSessions(db: pg.Pool, leftId: string, rightId: string) {
  const left = await getSessionDetail(db, leftId);
  const right = await getSessionDetail(db, rightId);
  if (!left || !right) return null;

  const summarize = (d: SessionDetail) => ({
    id: d.session.id,
    targetPackage: d.session.targetPackage,
    status: d.session.status,
    deviceToken: d.session.deviceToken,
    durationMs: d.session.durationMs,
    eventCount: d.stats.eventCount,
    gestureCount: d.stats.gestureCount,
    avgLatencyMs: d.stats.avgLatencyMs,
    maxLatencyMs: d.stats.maxLatencyMs,
    hungCount: d.stats.hungCount,
    frameCount: d.stats.frameCount,
    success: d.stats.success,
    gestures: d.gestures,
  });

  return {
    left: summarize(left),
    right: summarize(right),
    delta: {
      avgLatencyMs:
        left.stats.avgLatencyMs != null && right.stats.avgLatencyMs != null
          ? right.stats.avgLatencyMs - left.stats.avgLatencyMs
          : null,
      maxLatencyMs:
        left.stats.maxLatencyMs != null && right.stats.maxLatencyMs != null
          ? right.stats.maxLatencyMs - left.stats.maxLatencyMs
          : null,
      hungCount: right.stats.hungCount - left.stats.hungCount,
      eventCount: right.stats.eventCount - left.stats.eventCount,
      gestureCount: right.stats.gestureCount - left.stats.gestureCount,
      frameCount: right.stats.frameCount - left.stats.frameCount,
    },
  };
}
