# Сервер app-observer

Ktor-приложение для приёма сессий/событий и опционального ИИ-анализа статистики.

## Запуск локально

```bash
docker compose up -d
./gradlew run
```

По умолчанию `:8080`, БД `jdbc:postgresql://localhost:5432/app_observer`.

Переменные: `PORT`, `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`,
`DEVICE_SHARED_KEY` / `DEVICE_ALLOWED_TOKENS`, `ADMIN_TOKEN`, `ADMIN_PASSWORD_HASH` (bcrypt, fail-closed), `MAX_BODY_BYTES`.

Пароль экрана тоглов Ilia задаёт сам: `./scripts/set-admin-password.sh` (stdin без эха → только хэш в `.env`). См. `docs/server-deploy.md`.

## Production (VPS)

См. [docs/server-deploy.md](../docs/server-deploy.md).

```bash
cp .env.example .env   # заполнить секреты, APP_DOMAIN
docker compose -f docker-compose.prod.yml --env-file .env up -d --build
```

Стек: Postgres (том) + Ktor (`Dockerfile`) + Caddy (80/443, авто TLS).

## API

- `POST /sessions` — создать сессию (`X-Device-Token`, поле `aiAnalysisOptIn`)
- `POST /sessions/{id}/events` — пачка через `EventQueue` → `EventSink`; `Idempotency-Key` / `batchId`
- `GET /sessions` / `GET /sessions/{id}`
- `GET /analysis/sessions/{id}` — резюме сессии (агрегаты → LLM)
- `GET /analysis/report?package=&from=&to=` — отчёт по пакету за период
- `GET|POST /admin/ai-analysis` — глобальный тумблер (`{"enabled":true|false}`)
- `GET /admin/ai-budget` — дневной бюджет токенов
- `GET /updates/check?versionCode=` — есть ли более новый APK
- `GET /d/{token}` / `GET /d/{token}/apk` — страница загрузки + файл по инвайту
- `GET /apk/latest` — последний APK
- `/admin/distribution/versions|employees|invites` — публикация APK, сотрудники, SMTP-инвайты
- `PUT /admin/distribution/employees/{id}/messenger-chat` — привязка chat id
- `POST /admin/distribution/employees/{id}/messenger` — инвайт в мессенджер (ссылка `/d/{token}`, опц. APK)
- `POST /admin/distribution/messenger/send` — пакетная отправка в мессенджер

Админ-эндпоинты: заголовок `X-Admin-Token` = `ADMIN_TOKEN` (если env задан).

Раздача APK (пакет `distribution/`): таблицы `apk_versions`, `employees`; SMTP/`PUBLIC_BASE_URL`/`APK_STORAGE_DIR` и мессенджер (`MESSENGER_DISTRIBUTION_ENABLED`, `TELEGRAM_BOT_TOKEN`) только из env (см. `.env.example`). В тестах — `RecordingMailSender` / `RecordingMessengerSender`. Дизайн: [docs/apk-messenger-distribution.md](../docs/apk-messenger-distribution.md).

Ingest (`/sessions`, `/config`, `/analysis`): обязательный `X-Device-Token`, совпадающий с
`DEVICE_SHARED_KEY` или списком `DEVICE_ALLOWED_TOKENS`. Без ключей в env в проде — все запросы 401.
`GET /health` — без авторизации.

## ИИ-анализ

| Env | По умолчанию | Смысл |
|-----|--------------|--------|
| `AI_ANALYSIS_ENABLED` | `false` | Глобальный тумблер |
| `LLM_PROVIDER` | `openai` | `openai` / `anthropic` / `mock` |
| `OPENAI_API_KEY` / `LLM_API_KEY` | — | Ключ OpenAI-совместимого API |
| `ANTHROPIC_API_KEY` | — | Ключ Anthropic |
| `AI_MAX_TOKENS_PER_REQUEST` | `4096` | Лимит на запрос |
| `AI_DAILY_TOKEN_BUDGET` | `200000` | Дневной бюджет токенов |
| `AI_DAILY_REQUEST_BUDGET` | `200` | Дневной лимит запросов |
| `AI_ANALYSIS_BATCH_SIZE` | `5` | Размер батча фоновой задачи |
| `AI_ANALYSIS_POLL_MS` | `60000` | Интервал воркера |

При выключенном глобальном тумблере или `aiAnalysisOptIn=false` вызовы LLM **не выполняются**.
Перед отправкой — повторное маскирование и детектор сырого ПДн (блок + лог без значений).

Rate limit: in-memory по `X-Device-Token` (каркас).

Kafka пока нет: граница `EventQueue` / `EventSink` готова к брокеру.

## Тесты

```bash
./gradlew test
```
