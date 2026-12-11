# OperatorBot ↔ App Observer: протокол корреляции

## Разделение ролей

| Компонент | Роль |
|-----------|------|
| **App Observer** | Только пассивное чтение (Accessibility). Не жмёт, не свайпает. |
| **OperatorBot** | Отдельный модуль (`android/operator-bot`): эмулирует пользователя. Управляющий код **только** здесь. |

Модуль `:operator-bot` **не** подключается как runtime-зависимость к `:app`, чтобы Observer оставался read-only.

## Жёсткое ограничение (без заказов)

OperatorBot **не** делает заказы, покупки, оплаты и **не** нажимает кнопки подтверждения покупки/оформления в MSK Field.

Разрешено только:

- открытие приложения;
- переходы по дням календаря **стрелками** `<` / `>` (не swipe по Y≈250 — день не меняется, см. диагноз календаря Маши);
- просмотр экранов / безопасная навигация.

Если сценарий упирается в экран заказа/оплаты/подтверждения — бот **немедленно останавливается**, ничего не подтверждая. В журнале: `status=STOPPED`, `type=SAFETY_STOP`, `stopReason`.

Защита в коде (`SafetyPolicy`):

- allowlist типов действий;
- denylist текстов («заказ», «оформить», «оплатить», «купить», «подтвердить», checkout/payment, …);
- проверка **перед каждым тапом**.

## Поля Observer (PR #11)

На каждое событие Observer:

| Поле | Смысл |
|------|--------|
| `sessionId` | Сессия наблюдения |
| `timestampMs` | Wall-clock UTC epoch ms |
| `elapsedRealtimeNanos` | Монотонная метка устройства |
| `seq` | Порядок в сессии |
| `operatorActionId` | Nullable id действия бота |

## Формат записи действия OperatorBot

```json
{
  "actionId": "uuid",
  "type": "TAP_CALENDAR_NEXT_DAY",
  "sessionId": "optional-same-as-observer",
  "startedAtUtcMs": 1700000000100,
  "startedElapsedRealtimeNanos": 12345000000,
  "endedAtUtcMs": 1700000000250,
  "endedElapsedRealtimeNanos": 12347000000,
  "status": "OK",
  "stopReason": null,
  "targetPackage": "com.mts.msk.field",
  "detail": "calendar_next_day"
}
```

При остановке safety-gate:

```json
{
  "actionId": "…",
  "type": "SAFETY_STOP",
  "status": "STOPPED",
  "stopReason": "order_screen:оформление заказа",
  "startedAtUtcMs": "…",
  "startedElapsedRealtimeNanos": "…",
  "endedAtUtcMs": "…",
  "endedElapsedRealtimeNanos": "…"
}
```

Типы (`OperatorActionType`): `LAUNCH_APP`, `TAP_CALENDAR_PREV_DAY`, `TAP_CALENDAR_NEXT_DAY`, `TAP_NAVIGATION`, `WAIT`, `SAFETY_STOP`.

## Правило сопоставления

1. **Точное:** `ObserverEvent.operatorActionId == OperatorActionRecord.actionId`.
2. **Окно (fallback):** у событий с тем же `sessionId` (если задан)  
   `startedElapsedRealtimeNanos ≤ elapsedRealtimeNanos ≤ endedElapsedRealtimeNanos`.

Wall-clock UTC (`timestampMs` / `startedAtUtcMs`) — вспомогательный; для точной синхронизации на одном устройстве приоритет у **monotonic** `elapsedRealtimeNanos`.

Реализация матчера: `ActionEventMatcher` в модуле operator-bot.

## Целевой пакет MSK Field

- Package: `com.mts.msk.field`
- Activity: `com.mts.field.mts_flutter_master.MainActivity`

## Тесты

Unit-тесты на `FakeDeviceDriver` (без телефона/adb): сценарии навигации, отказ тапать denylist-элементы, остановка на экране заказа с записью в журнал.
