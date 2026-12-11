# App Observer — Spring Boot server (scaffold)

Параллельная замена Ktor-сервера (`../server`). План: Context
`plans/server-spring-rewrite.plan.md` (утверждён 2026-12-11).

## PR1 (этот каркас)

- Spring Boot 3.3 + Kotlin, порт по умолчанию **8081** (Ktor остаётся на 8080).
- `GET /health` → `{"status":"ok"}` (как Ktor).
- Flyway baseline схемы `platform`.
- Контрактный скелет тестов под Eva ingest (полная совместимость — PR3).

**Не делает:** cutover Caddy, деплой на Beget, остановку Ktor/Eva.

## Локально

```bash
./gradlew test build
# нужен Postgres или профиль test (H2 в тестах уже есть)
PORT=8081 DATABASE_URL=jdbc:postgresql://localhost:5432/app_observer \
  DATABASE_USER=app_observer DATABASE_PASSWORD=... ./gradlew bootRun
```

Секреты только в env / `.env`, не в git.
