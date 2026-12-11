# Сервер app-observer

Ktor-приложение для приёма сессий и событий журнала.

## Запуск локально

```bash
docker compose up -d
./gradlew run
```

По умолчанию `:8080`, БД `jdbc:postgresql://localhost:5432/app_observer`.

Переменные: `PORT`, `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`.

## API

- `POST /sessions` — создать сессию (`X-Device-Token` — анонимный хэш устройства)
- `POST /sessions/{id}/events` — пачка через `EventQueue` → `EventSink` (по умолчанию PostgreSQL); `Idempotency-Key` / `batchId`
- `GET /sessions` / `GET /sessions/{id}`

Rate limit: in-memory по `X-Device-Token` (каркас).

Kafka пока нет: граница `EventQueue` / `EventSink` готова к брокеру.

## Тесты

```bash
./gradlew test
```
