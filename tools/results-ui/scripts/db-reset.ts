import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import pg from "pg";

const __dirname = dirname(fileURLToPath(import.meta.url));
const sqlDir = join(__dirname, "..", "sql");

const adminUrl =
  process.env.DATABASE_ADMIN_URL ||
  process.env.DATABASE_URL ||
  "postgresql://app_observer:app_observer@127.0.0.1:5432/app_observer";

const roPassword = process.env.RESULTS_PG_PASSWORD || "results_ro_local";

/** Минимальный валидный JPEG 1×1 (демо-кадры; UI рисует overlay поверх). */
const TINY_JPEG = Buffer.from(
  "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/2wBDAQkJCQwLDBgNDRgyIRwhMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjL/wAARCAABAAEDASIAAhEBAxEB/8QAFQABAQAAAAAAAAAAAAAAAAAAAAn/xAAUEAEAAAAAAAAAAAAAAAAAAAAA/8QAFQEBAQAAAAAAAAAAAAAAAAAAAAX/xAAUEQEAAAAAAAAAAAAAAAAAAAAA/9oADAMBAAIRAxEAPwCwAA8A/9k=",
  "base64",
);

async function main() {
  const client = new pg.Client({ connectionString: adminUrl });
  await client.connect();
  await client.query(readFileSync(join(sqlDir, "schema.sql"), "utf8"));
  await client.query(readFileSync(join(sqlDir, "frames-optional.sql"), "utf8"));
  await client.query(readFileSync(join(sqlDir, "seed.sql"), "utf8"));

  // Демо-кадры (замаскированные) для calc-прогона — отдельно от events.
  await client.query(`DELETE FROM session_frames WHERE session_id LIKE 'demo-results-%'`);
  const demoFrames = [
    {
      id: "demo-results-calc-1-f1",
      sessionId: "demo-results-calc-1",
      ts: 1733900001000,
      seq: 1,
      screen: "MainActivity",
      pkg: "com.miui.calculator",
    },
    {
      id: "demo-results-calc-1-f2",
      sessionId: "demo-results-calc-1",
      ts: 1733900007000,
      seq: 2,
      screen: "MainActivity",
      pkg: "com.miui.calculator",
    },
    {
      id: "demo-results-calc-1-f3",
      sessionId: "demo-results-calc-1",
      ts: 1733900015000,
      seq: 3,
      screen: "Home",
      pkg: "com.miui.calculator",
    },
    {
      id: "demo-results-maps-1-f1",
      sessionId: "demo-results-maps-1",
      ts: 1733902003000,
      seq: 1,
      screen: "MapActivity",
      pkg: "com.example.maps",
    },
    {
      id: "demo-results-maps-1-f2",
      sessionId: "demo-results-maps-1",
      ts: 1733902010000,
      seq: 2,
      screen: "MapActivity",
      pkg: "com.example.maps",
    },
  ];
  for (const f of demoFrames) {
    await client.query(
      `INSERT INTO session_frames
        (id, session_id, timestamp_ms, seq, width, height, mime, masked, pixelate_block,
         package_name, screen_class, storage_path, inline_bytes, created_at_ms)
       VALUES ($1,$2,$3,$4,360,780,'image/jpeg',true,8,$5,$6,NULL,$7,$3)`,
      [f.id, f.sessionId, f.ts, f.seq, f.pkg, f.screen, TINY_JPEG],
    );
  }

  await client.query(`SELECT set_config('app.results_pg_password', $1, false)`, [roPassword]);
  await client.query(readFileSync(join(sqlDir, "readonly-role.sql"), "utf8"));
  await client.end();
  console.log("schema + frames-optional + seed + demo frames + results_ro ready");
  console.log(
    `read-only URL: postgresql://results_ro:${roPassword}@127.0.0.1:5432/app_observer`,
  );
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
