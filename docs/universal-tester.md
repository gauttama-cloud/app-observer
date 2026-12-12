# Универсальный тестировщик (AO-15)

Каркас приложения, которое **тестирует любое Android-приложение** из allowlist:

1. **OperatorBot** эмулирует пользователя (тапы/свайпы/launch) — только он взаимодействует с экраном.
2. **App Observer** пассивно пишет события (Accessibility) — **никогда не нажимает**.
3. **Assertions** проверяют журнал Observer (смена окон, latency, ошибки, корреляция `operatorActionId`).
4. **Отчёт прогона** сохраняется локально и выгружается на сервер (`POST /test-runs`).

MSK Field — только возможный профиль данных, не основа модели.

## Жёсткие правила

| Правило | Как соблюдается |
|---------|-----------------|
| Observer не жмёт | Модуль `:universal-tester` и `:operator-bot` **не** зависимости `:app` |
| Универсальность | `TestScenario.targetPackage` + шаги `LAUNCH_APP`/`TAP`/`SWIPE`/… без MSK-типов |
| Маскирование | Отчёт строится из уже маскированных событий; сервер принимает только `payloadsMasked=true` |
| Устройство | Device QA — только Ева (`kjovhyuwnfivyl59`); Маша исключена |
| Заказы/оплаты | Safety-gate OperatorBot + assertions `EVENT_TYPE_ABSENT` / `NO_HANG_OR_ERROR` |

## Модуль `:universal-tester`

```
android/universal-tester/
  scenario/     TestScenario, ScenarioStep, SampleScenarios, ScenarioJson
  assertion/    EventAssertionSpec, EventAssertionEngine
  report/       TestRunReport, RunReportBuilder, RunReportSink
```

Не подключается к `:app`. Оркестрация на устройстве (APK-оператор) — follow-up.

### Сценарий (фрагмент)

```json
{
  "id": "smoke-launch-nav",
  "name": "Smoke: launch + swipe + back/home",
  "targetPackage": "my.android.calc",
  "steps": [
    { "id": "launch", "type": "LAUNCH_APP", "packageName": "my.android.calc" },
    { "id": "swipe_up", "type": "SWIPE", "fromX": 500, "fromY": 1400, "toX": 500, "toY": 600 }
  ],
  "assertions": [
    { "kind": "MIN_EVENT_COUNT", "minCount": 1 },
    { "kind": "NO_HANG_OR_ERROR", "maxLatencyMs": 30000 }
  ]
}
```

### Assertions

| Kind | Смысл |
|------|--------|
| `EVENT_TYPE_PRESENT` / `ABSENT` | Наличие/отсутствие типа события |
| `MIN_EVENT_COUNT` | Минимум событий в scope |
| `MAX_LATENCY_MS` | Порог по payload latency |
| `HAS_OPERATOR_ACTION_ID` | Корреляция с действием бота |
| `NO_HANG_OR_ERROR` | Нет `session_error` / `error_screen` и слишком долгих latency |

Окно шага: `afterStepId` + `StepTimeWindow` (monotonic nanos из PR #11).

## Сервер

| Метод | Путь | Назначение |
|-------|------|------------|
| POST | `/test-runs` | Приём отчёта (device auth, идемпотентно по `runId`) |
| GET | `/test-runs` | Список сводок |
| GET | `/test-runs/{id}` | Полный DTO + `reportJson` |

Таблица `test_runs`. Деплой на прод этим PR не делается.

## Сборка / тесты

```bash
cd android && ./gradlew :universal-tester:test :app:assembleDebug
cd server && ./gradlew test
```

## Вне scope первого PR

- APK `operator-bot-app` со службой доступности / UiAutomator-драйвером
- Восстановление семантики экрана для Flutter
- Автослияние / деплой Beget
