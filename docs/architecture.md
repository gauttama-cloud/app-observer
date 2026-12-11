# Архитектура app-observer

## Цель продукта

`app-observer` — фоновый наблюдатель за целевым приложением для **реальных пользователей** (не стенд тестировщика). Приложение должно быть **максимально незаметным**: событийный журнал на общей временной шкале без постоянной записи экрана/звука, с явным согласием, маскированием ПДн и бережным расходом батареи.

Собирается:

- события целевого приложения (AccessibilityService): экраны/окна, тексты, клики, скроллы;
- действия пользователя/оператора (по мере доступности платформы);
- опционально — разовые голосовые комментарии и захват экрана **только по явному opt-in** (по умолчанию выключены);
- служебные маркеры сессии.

Журнал буферизуется в Room и выгружается на сервер пакетами (gzip) через WorkManager.

**Root и adb не используются**: только штатные API Android.

## Принципы незаметности и приватности

1. **Нет постоянной записи экрана/звука.** MediaProjection и SpeechRecognizer выключены по умолчанию; включаются только по триггеру / явному согласию (отдельные флаги opt-in + системный диалог).
2. **Только событийный сбор** — без опроса UI. Цепочка: AccessibilityEvent → throttle (дедуп / rate limit / sampling) → маскирование → Room.
3. **Локальный буфер + пакетная выгрузка:** gzip, WorkManager с ограничениями Wi‑Fi и зарядки (настраивается), экспоненциальный backoff.
4. **Мин. батарея/память:** тихий low-importance foreground notification (без звука/вибрации/badge); бюджеты `BufferBudgets` (maxEvents, TTL) и очистка.
5. **Согласие и контроль данных:** экран информированного согласия; отзыв согласия удаляет локальные данные; пароли и типичные ПДн маскируются по умолчанию.
6. **Дистрибуция:** политика Google Play ограничивает AccessibilityService → **собственный канал / MDM**, не публичный Play (см. раздел «Риски»).
7. **Сервер:** анонимный device token (хэш случайного UUID), идемпотентный приём пачек, rate limit по device token.

## Монорепозиторий

```
android/
  app/                         # Compose UI, согласие, Hilt, FGS, WorkManager, privacy/*
  core-model/                  # ObserverEvent, ConsentState, throttle, maskers, budgets
  core-storage/                # Room + TTL/лимит буфера
  collector-accessibility/     # AccessibilityService (основной коллектор)
  collector-voice/             # SpeechRecognizer stub (opt-in)
  collector-screen/            # MediaProjection stub (opt-in)
server/                        # Ktor + EventQueue/EventSink + PostgreSQL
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
| `payloadJson` | String | Детали (после маскирования) |

### Маскирование

- `PasswordMasker` — password-поля Accessibility + эвристики hint/id.
- `PiiMasker` — email / телефон / карты по умолчанию → `[REDACTED]`.

### Снижение шума (`EventThrottler`)

- дедупликация по fingerprint в окне;
- лимит числа событий одного type в окне;
- сэмплирование шумных типов (`window_content_changed`, `view_scrolled`).

## Поток данных (Android)

```
Consent? ──нет──► UI согласия / стоп
   │да
   ▼
AccessibilityEvent ──► throttle ──► mask ──► Room (бюджет/TTL)
                              ▲
              SessionRecordingService (тихий FGS, specialUse)
                              │
         WorkManager (Wi‑Fi + charging, gzip, exp backoff)
                              │
                              ▼
              POST /sessions/{id}/events + Idempotency-Key + X-Device-Token
```

MediaProjection / Voice — отдельные ветки, **выключены**, пока нет opt-in.

## Сервер

Ktor + PostgreSQL (Exposed). **Kafka не подключена**; граница приёма отделена:

```
POST /sessions/{id}/events
        → EventQueue.enqueue(idempotencyKey)
        → EventSink.persist
        → PostgreSQL
```

По умолчанию `PostgresEventQueue` / `PostgresEventSink`. Позже — Kafka/Redis Streams без смены маршрутов.

| Метод | Путь | Назначение |
|-------|------|------------|
| `POST` | `/sessions` | Создать сессию (+ `X-Device-Token`) |
| `POST` | `/sessions/{id}/events` | Пачка событий, идемпотентно |
| `GET` | `/sessions` | Список |
| `GET` | `/sessions/{id}` | Сессия + события |

### Идемпотентность и лимиты

- Заголовок `Idempotency-Key` (или `batchId` в теле) → таблица `idempotency_keys`; повтор → `200` + `duplicate=true`.
- `X-Device-Token` — анонимный хэш; in-memory `RateLimiter` (каркас; в проде — Redis).
- События с тем же `id` не дублируются (`batchInsert ignore`).

## Ограничения Android без root / без adb

1. Accessibility не даёт точные координаты свайпов в чужих приложениях.
2. logcat чужих приложений недоступен без `READ_LOGS` / adb.
3. Фон: для устойчивого журнала нужен FGS; запись звука — только с типом microphone и согласием (мы по умолчанию не используем).
4. MediaProjection — системный диалог на каждый захват.
5. Accessibility работает только если пользователь включил службу.

## Риски и дистрибуция

### Google Play и AccessibilityService

Сервисы доступности вне узких сценариев (для людей с ограниченными возможностями) часто отклоняются / удаляются из Play. **app-observer рассчитан на распространение через собственный канал или MDM**, не как публичное Play-приложение.

Дополнительно:

- прозрачное согласие и возможность удаления данных обязательны юридически и продуктово;
- минимизация собираемых полей снижает риск утечек;
- злоупотребление Accessibility = высокий репутационный и регуляторный риск.

## План следующих этапов

1. Уточнить сигнал операторских жестов без root.
2. Opt-in захват экрана только по триггеру (не непрерывный стрим).
3. Opt-in голос — короткие сегменты, без фоновой записи «всегда».
4. Довести выгрузку: квитанции, сжатие метрик, адаптивные constraints.
5. `EventQueue` → Kafka/Redis Streams + идемпотентный consumer.
6. Flyway / Room AutoMigration.
7. Политика хранения на сервере и hard-delete по запросу пользователя.

## Сборка

```bash
cd android && ./gradlew :app:assembleDebug :core-model:test
cd server  && ./gradlew test build
```
