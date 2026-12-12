# app-observer

Незаметный наблюдатель за целевым Android-приложением для **реальных пользователей**: единый событийный журнал на общей временной шкале без постоянной записи экрана и звука.

> Root и adb **не используются**. MediaProjection и голос **выключены по умолчанию**. Цифры и ПДн маскируются **до Room**. Выгрузка — любая сеть (бюджет МБ на mobile). Дистрибуция — **свой канал / MDM**.

## Структура

```
android/           # клиент: app, core-model, core-storage, collector-*, operator-bot, universal-tester
server/            # Ktor + PostgreSQL, EventQueue/EventSink
tools/results-ui/  # read-only веб-просмотр прогонов (Preact + Hono)
docs/              # архитектура (RU)
```

`operator-bot` — робот-эмулятор пользователя. Не подключён к `:app`; Observer только наблюдает. Заказы/оплаты запрещены.

`universal-tester` — каркас AO-15: сценарии прогона, assertions над событиями Observer, отчёт/`POST /test-runs`. Не зависимость `:app`. См. [docs/universal-tester.md](docs/universal-tester.md).

## Стек

| Слой | Технологии |
|------|------------|
| Android | Kotlin, Compose, Hilt, Room, Coroutines/Flow, WorkManager, Ktor Client |
| Server | Kotlin, Ktor, Exposed, PostgreSQL, docker-compose |

## Быстрый старт

```bash
# Android (debug)
cd android && ./gradlew :app:assembleDebug :core-model:test :operator-bot:test :universal-tester:test

# Android (signed release) — keystore только вне git:
#   export ANDROID_KEYSTORE_PATH=… ANDROID_KEYSTORE_PASSWORD=… ANDROID_KEY_ALIAS=… ANDROID_KEY_PASSWORD=…
#   или android/signing.properties (см. signing.properties.example)
# cd android && ./gradlew :app:assembleRelease

# Server
cd server
docker compose up -d
./gradlew test run

# Results UI (read-only просмотр сессий)
cd tools/results-ui
npm install && npm run db:reset && npm run build
DATABASE_URL=postgresql://results_ro:results_ro_local@127.0.0.1:5432/app_observer npm start
```

## Документация

- [Архитектура](docs/architecture.md) — согласие, allowlist, throttle, выгрузка, EventQueue
- [Тест на телефоне](docs/testing-on-device.md) — установка debug APK, Accessibility, экспорт сессии
- [Установка из неизвестных источников](docs/apk-install.md) — персональная ссылка / QR, Realme UI 5
- [Свой сервер на VPS](docs/server-deploy.md) — Docker + Caddy TLS, `.env`, curl, бэкап (Beget / `<IP/домен VPS>`)

## CI

GitHub Actions: assembleDebug + тесты + pre-release `v0.1.0-debug.N` с `app-observer-debug.apk`.  
Подписанный `assembleRelease` — job `android-release` (secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`); без secrets job **пропускается**. На push в `develop`/`main` при наличии secrets — GitHub pre-release с `app-observer-release.apk`.

Раздача APK на VPS: `PUBLIC_BASE_URL`, `SMTP_*`, том `apk_data` → `/data/apk` в `server/docker-compose.prod.yml` (см. `.env.example`, [server-deploy.md](docs/server-deploy.md)). Публичный download: `GET /apk/latest`.
