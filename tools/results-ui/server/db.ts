import pg from "pg";

const { Pool } = pg;

export type Db = pg.Pool;

/** Единственный обязательный параметр конфигурации — read-only DATABASE_URL. */
export function createPool(databaseUrl = process.env.DATABASE_URL): Db {
  if (!databaseUrl?.trim()) {
    throw new Error("DATABASE_URL обязателен (строка подключения read-only Postgres)");
  }
  return new Pool({
    connectionString: databaseUrl,
    max: 5,
    idleTimeoutMillis: 10_000,
    statement_timeout: 15_000,
    // Только чтение на уровне сессии (доп. защита, даже если роль RW)
    options: "-c default_transaction_read_only=on",
  });
}

export async function withClient<T>(db: Db, fn: (c: pg.PoolClient) => Promise<T>): Promise<T> {
  const client = await db.connect();
  try {
    return await fn(client);
  } finally {
    client.release();
  }
}
