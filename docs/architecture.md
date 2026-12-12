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
2. **Allowlist целевых приложений.** События собираются **только** из выбранных пакетов. Пустой список = полный ноль (ничего не пишется в Room). Остальные пакеты игнорируются на уровне ОС (`serviceInfo.packageNames`) и повторно в коде (`PackageAllowlistFilter`).
3. **Только событийный сбор** — без опроса UI. Цепочка: AccessibilityEvent → allowlist-фильтр → throttle → **маскирование** → Room.
4. **Маскирование на устройстве до Room** — на диск и на сервер уходят только санитизированные payload.
5. **Локальный буфер + пакетная выгрузка:** gzip; любая сеть по умолчанию; Wi‑Fi предпочтителен; mobile — дневной бюджет МБ и больший batch.
6. **Мин. батарея/память:** тихий FGS (`specialUse`, Android 14); бюджеты буфера/TTL. На Realme/ColorOS — отключить оптимизацию батареи / автозапуск (см. `docs/testing-on-device.md`).
7. **Согласие:** экран показывает текущий allowlist; отдельный opt-in на ИИ-анализ (`ai_analysis_opt_in`, по умолчанию выкл.); отзыв удаляет данные и allowlist.
8. **Дистрибуция:** свой канал / MDM (не публичный Play).
9. **Сервер:** анонимный device token, идемпотентность, rate limit; опциональный `GET /config` с suggested packages (локальный выбор приоритетен).

## Монорепозиторий

```
android/
  app/                         # Compose UI, allowlist picker, согласие, FGS, WorkManager
  core-model/                  # PackageAllowlistFilter, PiiMasker, throttle, …
  core-storage/                # Room: events, sessions, package_allowlist
  collector-accessibility/     # фильтр packageNames + код
  collector-voice/             # opt-in stub
  collector-screen/            # opt-in stub
  operator-bot/                # робот-эмулятор (тапы/навигация); НЕ зависимость :app
  universal-tester/            # AO-15: сценарии, assertions, отчёт прогона; НЕ зависимость :app
server/                        # + GET /config (suggested packages); POST /test-runs
docs/
```

**OperatorBot** (`:operator-bot`) — отдельный модуль эмуляции пользователя. App Observer остаётся строго read-only; управляющий код только в OperatorBot. Бот **не** оформляет заказы/оплаты (safety-gate). Протокол корреляции: [operator-bot-correlation.md](operator-bot-correlation.md).

**Universal tester** (`:universal-tester`) — каркас тестировщика любого приложения из allowlist: описание сценария → (действия только через OperatorBot) → проверки журнала Observer → выгрузка отчёта. Документ: [universal-tester.md](universal-tester.md).

### Allowlist целевых приложений

| Правило | Поведение |
|---------|-----------|
| Хранение | Room `package_allowlist` (локальный выбор; server suggestions с `localOverride=false`) |
| Пустой список | Сбор **выключен**; `serviceInfo.packageNames = [sentinel]` |
| UI | Compose: launcher-приложения через `<queries>` + `ACTION_MAIN/CATEGORY_LAUNCHER` (**без** `QUERY_ALL_PACKAGES`), поиск, чекбоксы |
| Accessibility | `serviceInfo.packageNames` обновляется динамически + `PackageAllowlistFilter.shouldCollect` |
| Исключения | Своё приложение, systemui, settings, лаунчеры, IME/клавиатуры — никогда |
| Сервер | `GET /config` → `suggestedPackages` (опционально); локальный выбор не затирается |

## Модель события

| Поле | Тип | Описание |
|------|-----|----------|
| `id` | String (UUID) | Идентификатор события |
| `sessionId` | String | Сессия |
| `timestampMs` | Long | Wall-clock UTC epoch ms |
| `elapsedRealtimeNanos` | Long | Монотонная метка (`SystemClock.elapsedRealtimeNanos`) для синхронизации с OperatorBot |
| `seq` | Long | Порядковый номер в сессии (1-based) |
| `operatorActionId` | String? | Внешний id действия OperatorBot (nullable; бот пока не реализован) |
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
| `flushIntervalSeconds` | `10` | Периодический flush во время ACTIVE-сессии (`0` = выкл.) |
| `flushEventThreshold` | `25` | Flush каждые K новых событий (`0` = выкл.) |

Во время записи `SessionRecordingService` ставит инкрементальную выгрузку (таймер и/или порог событий) через WorkManager unique work `upload-$sessionId` с политикой `REPLACE`. Worker отправляет только `uploaded=0`, после успеха помечает id; Stop — финальный flush. Сервер идемпотентен по id события / `Idempotency-Key`.

`MobileTrafficBudget` учитывает байты тел запросов за календарный день; при исчерпании лимита worker делает `retry` (дождётся Wi‑Fi / следующего дня).

## Поток данных (Android)

```
Consent? ──нет──► UI согласия (показывает allowlist)
   │да
   ▼
Allowlist пуст? ──да──► тишина (sentinel packageNames)
   │нет
   ▼
AccessibilityEvent
   │  (1) OS: serviceInfo.packageNames
   │  (2) code: PackageAllowlistFilter
   ▼
throttle ──► PiiMasker ──► Room
   ▲
SessionRecordingService (тихий FGS)
   │  периодический flush (N сек / K событий) + Stop
   ▼
WorkManager unique upload-$sessionId (REPLACE, CONNECTED, gzip, mobile budget)
   │  только uploaded=0 → mark uploaded
   ▼
POST /sessions/{id}/events
```


Опционально при старте UI: `GET /config` → merge suggested packages (без перезаписи локальных).

Выгрузка включается только при **непустых** `serverBaseUrl` **и** `deviceApiKey` из **BuildConfig**
(URL — `serverBaseUrl` в `android/gradle.properties`, по умолчанию Beget `https://45-67-59-150.sslip.io`;
ключ — env/`-P` `DEVICE_SHARED_KEY`, значение **не** в репозитории). На пользовательском экране
полей URL/ключа нет (в debug есть advanced). Без ключа в сборке → выгрузка **выкл**, события в Room;
для проверки — **«Экспорт сессии»** (Share JSON). Развёртывание своего VPS: `docs/server-deploy.md`
(заказ Beget: Context `docs/beget-vps-instruction.md`).

## Сервер

Ktor + PostgreSQL. **Kafka не подключена**; `EventQueue` → `EventSink` → Postgres.

| Метод | Путь | Назначение |
|-------|------|------------|
| `GET` | `/config` | Suggested allowlist (опционально) |
| `POST` | `/sessions` | Создать сессию (+ `X-Device-Token`, `aiAnalysisOptIn`) |
| `POST` | `/sessions/{id}/events` | Пачка, идемпотентно |
| `GET` | `/sessions` | Список |
| `GET` | `/sessions/{id}` | Сессия + события |
| `GET` | `/analysis/sessions/{id}` | ИИ-резюме сессии (агрегаты → LLM) |
| `GET` | `/analysis/report?package=&from=&to=` | Отчёт по приложению за период |
| `GET/POST` | `/admin/ai-analysis` | Глобальный тумблер ИИ без перезапуска |
| `GET` | `/admin/ai-budget` | Снимок дневного бюджета токенов |
| `GET` | `/updates/check?versionCode=` | Проверка обновления APK (тихая, для приложения) |
| `GET` | `/d/{token}` | Страница загрузки APK (ссылка + QR) |
| `GET` | `/apk/latest` | Скачать последний APK |
| `*` | `/admin/distribution/*` | Версии APK, сотрудники, инвайты (SMTP + мессенджер) |

## ИИ-анализ статистики

Облачный LLM (провайдер заменяемый через `LlmProvider`: OpenAI-совместимый и Anthropic). Ключи **только** из env (`OPENAI_API_KEY` / `LLM_API_KEY`, `ANTHROPIC_API_KEY`), никогда в коде.

### Двойное маскирование

1. На устройстве до Room (как выше).
2. На сервере перед отправкой в модель (`ServerPiiMasker`): все цифры → `#`; email, телефоны, ФИО, адреса, карты, токены, URL-параметры.
3. `RawPiiDetector`: при сыром ПДн запрос **блокируется**, в лог пишутся только типы находок (без значений).

В модель уходят **только агрегаты** (не сырые payload событий).

### Тумблеры (оба по умолчанию выключены)

| Уровень | Механизм | Поведение |
|---------|----------|-----------|
| Сервер (глобально) | env `AI_ANALYSIS_ENABLED=false` + `POST /admin/ai-analysis` | При выкл. **никаких** вызовов LLM |
| Устройство / пользователь | `ai_analysis_opt_in` на экране согласия и в настройках; передаётся с сессией | При выкл. данные этого пользователя в ИИ не отправляются |

### Агрегации и фоновая задача

SQL/in-memory по сессиям: длительность, число событий, краши/ANR, rage-taps, мёртвые клики, зависания (длинные паузы), воронка/отсев по экранам.

`AnalysisWorker` батчит opt-in сессии; результаты в `analysis_results`.

### Контроль расходов

- лимит токенов на запрос и дневной бюджет (`AI_MAX_TOKENS_PER_REQUEST`, `AI_DAILY_TOKEN_BUDGET`, `AI_DAILY_REQUEST_BUDGET`);
- батчинг (`AI_ANALYSIS_BATCH_SIZE`);
- кэш ответа по SHA-256 хэшу входа.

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

1. OperatorBot: прод-драйвер устройства + проброс `operatorActionId` в Observer (см. [operator-bot-correlation.md](operator-bot-correlation.md)).
2. Opt-in экран/голос по триггеру.
3. Адаптивный бюджет трафика и метрики сжатия.
4. Kafka/Redis Streams за `EventQueue`.
5. Flyway / Room AutoMigration.
6. Hard-delete на сервере по запросу пользователя.
7. UI просмотра ИИ-отчётов (сейчас — только API).

## Раздача APK (email + мессенджер)

Модуль `server/.../distribution/` изолирован (таблицы `apk_versions`, `employees`).  
SMTP, токен бота и keystore — только env/GitHub Secrets; в тестах почта/мессенджер мокаются.  
Мессенджер по умолчанию выключен (`MESSENGER_DISTRIBUTION_ENABLED=false`); провайдер — Telegram.  
Дизайн: [apk-messenger-distribution.md](apk-messenger-distribution.md).  
Инструкция установки: [apk-install.md](apk-install.md).

## Сборка

```bash
cd android && ./gradlew :app:assembleDebug :core-model:test
cd server  && ./gradlew test build
```
