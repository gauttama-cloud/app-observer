# Архитектура app-observer

## Цель продукта

`app-observer` — фоновый наблюдатель за целевым приложением для **реальных пользователей** (не стенд тестировщика). Приложение должно быть **максимально незаметным**: событийный журнал на общей временной шкале без постоянной записи экрана/звука, с явным согласием, маскированием ПДн и бережным расходом батареи/трафика.

Собирается:

- события целевого приложения (AccessibilityService): экраны/окна, тексты, клики, скроллы;
- действия пользователя/оператора (по мере доступности платформы);
- опционально — разовые голосовые комментарии и захват экрана **только по явному opt-in** (по умолчанию выключены);
- служебные маркеры сессии.

Журнал буферизуется в Room и выгружается на сервер пакетами (gzip) через WorkManager.

**Root и adb не используются**: только штатные API Android.

## Принципы незаметности и приватности

1. **Нет постоянной записи экрана/звука.** MediaProjection и SpeechRecognizer выключены по умолчанию; включаются только по триггеру / явному согласию.
2. **Только событийный сбор** — без опроса UI. Цепочка: AccessibilityEvent → throttle → **маскирование (обязательно)** → Room.
3. **Маскирование на устройстве до Room** — приоритет выше throttle-логики записи и выгрузки: на диск и на сервер уходят только уже санитизированные payload.
4. **Локальный буфер + пакетная выгрузка:** gzip; WorkManager по умолчанию на **любой сети** (CONNECTED); Wi‑Fi предпочтителен; на мобильной — дневной бюджет МБ и увеличенный batch; зарядка и Wi‑Fi-only настраиваются; экспоненциальный backoff.
5. **Мин. батарея/память:** тихий low-importance FGS; бюджеты `BufferBudgets` (maxEvents, TTL).
6. **Согласие и контроль данных:** экран согласия; отзыв удаляет локальные данные.
7. **Дистрибуция:** Google Play ограничивает AccessibilityService → **свой канал / MDM**.
8. **Сервер:** анонимный device token, идемпотентный приём, rate limit.

## Монорепозиторий

```
android/
  app/                         # Compose UI, согласие, Hilt, FGS, WorkManager, upload/*
  core-model/                  # ObserverEvent, ConsentState, throttle, PiiMasker, UploadConstraints
  core-storage/                # Room; appendEvent всегда через PiiMasker
  collector-accessibility/
  collector-voice/             # opt-in stub
  collector-screen/            # opt-in stub
server/
docs/
```

## Модель события

| Поле | Тип | Описание |
|------|-----|----------|
| `id` | String (UUID) | Идентификатор события |
| `sessionId` | String | Сессия |
| `timestampMs` | Long | Epoch ms |
| `source` | Enum | `TARGET_APP` / `OPERATOR` / `VOICE` / `SYSTEM` |
| `type` | String | `view_clicked`, `session_started`, … |
| `payloadJson` | String | Детали **после** маскирования |

### Маскирование (`PiiMasker` + `PasswordMasker`)

Применяется **до записи в Room** (`EventRepository.appendEvent`).

Порядок в `PiiMasker.maskText`:

1. email → `[REDACTED]`;
2. URL с query → значения параметров → `[REDACTED]`;
3. `password/token/api_key=…` → `[REDACTED]`;
4. JWT/длинные токены → `[REDACTED]`;
5. карты и телефоны → цифры заменяются на `#` с сохранением длины/разделителей;
6. фрагменты адресов и подписанные ФИО/имя → `[REDACTED]`;
7. **все оставшиеся цифры** в тексте → `#` (длина сохраняется).

`PasswordMasker` дополнительно маскирует password-поля Accessibility на этапе коллектора.

### Снижение шума (`EventThrottler`)

- дедупликация по fingerprint;
- лимит событий одного type в окне;
- сэмплирование шумных типов (`window_content_changed`, `view_scrolled`).

## Выгрузка и мобильный трафик (`UploadConstraints`)

| Параметр | По умолчанию | Смысл |
|----------|--------------|--------|
| `requireWifiOnly` | `false` | WorkManager: `CONNECTED` (любая сеть) |
| `allowMobile` | `true` | Разрешить cellular |
| `preferWifi` | `true` | Предпочтение unmetered |
| `dailyMobileBudgetMb` | `50` | Дневной лимит на мобильной |
| `wifiBatchSize` | `500` | Пачка на Wi‑Fi |
| `mobileBatchSize` | `1000` | Пачка на мобильной (больше → реже запросы) |
| `gzip` | `true` | На мобильной gzip принудительно |

`MobileTrafficBudget` учитывает байты тел запросов за календарный день; при исчерпании лимита worker делает `retry` (дождётся Wi‑Fi / следующего дня).

## Поток данных (Android)

```
Consent? ──нет──► UI согласия / стоп
   │да
   ▼
AccessibilityEvent ──► throttle ──► PiiMasker ──► Room (бюджет/TTL)
                              ▲
              SessionRecordingService (тихий FGS)
                              │
     WorkManager (CONNECTED | charging?, gzip, exp backoff)
                              │
              Wi‑Fi или mobile(+бюджет МБ, batch↑)
                              ▼
              POST /sessions/{id}/events + Idempotency-Key + X-Device-Token
```

## Сервер

Ktor + PostgreSQL. **Kafka не подключена**; `EventQueue` → `EventSink` → Postgres.

| Метод | Путь | Назначение |
|-------|------|------------|
| `POST` | `/sessions` | Создать сессию (+ `X-Device-Token`) |
| `POST` | `/sessions/{id}/events` | Пачка, идемпотентно |
| `GET` | `/sessions` | Список |
| `GET` | `/sessions/{id}` | Сессия + события |

## Ограничения Android без root / без adb

1. Нет точных координат свайпов в чужих приложениях.
2. logcat чужих приложений недоступен без `READ_LOGS` / adb.
3. Для устойчивого журнала нужен FGS; звук — только с microphone FGS и согласием (по умолчанию off).
4. MediaProjection — системный диалог на каждый захват.
5. Accessibility только после включения службы пользователем.

## Риски и дистрибуция

### Google Play и AccessibilityService

Accessibility вне сценариев a11y часто отклоняется Play. **Канал: MDM / собственная раздача**, не публичный Play.

- прозрачное согласие и удаление данных обязательны;
- маскирование цифр и ПДн снижает риск утечек;
- злоупотребление Accessibility — регуляторный риск.

## План следующих этапов

1. Жесты оператора без root.
2. Opt-in экран/голос по триггеру.
3. Адаптивный бюджет трафика и метрики сжатия.
4. Kafka/Redis Streams за `EventQueue`.
5. Flyway / Room AutoMigration.
6. Hard-delete на сервере по запросу пользователя.

## Сборка

```bash
cd android && ./gradlew :app:assembleDebug :core-model:test
cd server  && ./gradlew test build
```
