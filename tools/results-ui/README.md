# Results UI — просмотр результатов тестов App Observer

Лёгкий SPA (Vite + Preact) + read-only JSON API (Hono). Данные из той же PostgreSQL, что читает Grafana. Русский UI, mobile-first.

Обоснование стека: Context `docs/results-ui-stack.md`.

## Локально

```bash
cd tools/results-ui
npm install

# схема + сиды + роль results_ro (нужен локальный Postgres)
DATABASE_ADMIN_URL=postgresql://app_observer:app_observer@127.0.0.1:5432/app_observer \
  RESULTS_PG_PASSWORD=results_ro_local npm run db:reset

# сборка фронта и запуск
npm run build
DATABASE_URL=postgresql://results_ro:results_ro_local@127.0.0.1:5432/app_observer \
  PORT=8090 npm start
```

Открыть: http://127.0.0.1:8090/

Тесты:

```bash
DATABASE_URL=postgresql://results_ro:results_ro_local@127.0.0.1:5432/app_observer npm test
```

Опционально: `RESULTS_UI_TOKEN=...` — Bearer / `?token=`.

## Docker

```bash
cd tools/results-ui
docker compose up --build
```

## Конфиг

| Переменная | Обязательно | Описание |
|---|---|---|
| `DATABASE_URL` | да | Строка подключения **read-only** |
| `PORT` | нет | По умолчанию `8090` |
| `BASE_PATH` | нет | На проде `/results` |
| `RESULTS_UI_TOKEN` | рекомендуется | Токен доступа к API |
| `OBSERVER_SERVER_URL` | для настроек тоглов | Базовый URL Ktor (прокси `/api/observer/*`). Без него экран «Настройки» fail-closed (503) |
| `BIND_HOST` | нет | По умолчанию `0.0.0.0` |

Пароль админ-настроек задаётся **на Ktor** (`ADMIN_PASSWORD_HASH` через `server/scripts/set-admin-password.sh`), не в results-ui.

На проде дополнительно: Caddy basic auth перед `/results` (см. план деплоя в PR).

## Кадры экрана (опционально)

Отдельная таблица `session_frames` — файл `sql/frames-optional.sql` / серверный
`server/.../db/optional/session_frames.sql`. **На прод этим PR не накатывается.**
Локально поднимается через `npm run db:reset`. Results UI только `SELECT`.

Живой экран и видео прогона предпочитают замаскированные кадры; если кадров нет —
запасной режим по `screenClass`/событиям.

Дефолт захвата на устройстве (`MaskedFramePolicy.DEFAULT`): 360px, JPEG q45,
события + потолок 0.5 fps, skip-dupe; маска ПДн **до** даунскейла. ~0.15–0.35 МБ/мин.

## Что не трогает

Боевые `sessions`/`events`, Grafana, Caddy (пока Ilia не утвердит деплой). Только `SELECT`.
Канал кадров на сервере: `ENABLE_SESSION_FRAMES=true`.
