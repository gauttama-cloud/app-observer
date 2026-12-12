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

async function main() {
  const client = new pg.Client({ connectionString: adminUrl });
  await client.connect();
  await client.query(readFileSync(join(sqlDir, "schema.sql"), "utf8"));
  await client.query(readFileSync(join(sqlDir, "seed.sql"), "utf8"));
  await client.query(`SELECT set_config('app.results_pg_password', $1, false)`, [roPassword]);
  await client.query(readFileSync(join(sqlDir, "readonly-role.sql"), "utf8"));
  await client.end();
  console.log("schema + seed + results_ro ready");
  console.log(
    `read-only URL: postgresql://results_ro:${roPassword}@127.0.0.1:5432/app_observer`,
  );
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
