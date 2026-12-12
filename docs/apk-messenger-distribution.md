# Раздача APK через мессенджер

Канал **дополняет** email / `/d/{token}` / QR (PR #19). Не привязан к конкретному целевому приложению.

## Цель

Админ через API приказывает серверу отправить сотруднику **персональную ссылку** `PUBLIC_BASE_URL/d/{token}` (и опционально файл APK) в мессенджер. По умолчанию провайдер — **Telegram Bot API**.

## Поток

1. Сотрудник зарегистрирован в `employees` (email + опциональный `messengerChatId`).
2. Админ: `POST /admin/distribution/employees/{id}/messenger` с `X-Admin-Token`.
3. Сервер собирает текст со ссылкой `/d/{token}`; при `attachApk=true` и наличии latest — ещё `sendDocument`.
4. Сотрудник открывает ссылку / ставит APK (инструкция: [apk-install.md](apk-install.md)).

## Флаг и секреты (только env)

| Env | По умолчанию | Смысл |
|-----|--------------|--------|
| `MESSENGER_DISTRIBUTION_ENABLED` | `false` | Мастер-флаг: при `false` эндпоинт отвечает 503 |
| `MESSENGER_PROVIDER` | `telegram` | Провайдер (`telegram`; другие — заглушка) |
| `TELEGRAM_BOT_TOKEN` | — | Токен бота; **не в репозитории** |
| `PUBLIC_BASE_URL` | — | База для абсолютных ссылок в сообщении |

Без токена при включённом флаге — `messenger_not_configured` (503), процесс не падает.

## Admin API

| Метод | Путь | Тело | Результат |
|-------|------|------|-----------|
| `POST` | `/admin/distribution/employees` | `email`, опц. `messengerChatId` | создание / реактивация |
| `PUT` | `/admin/distribution/employees/{id}/messenger-chat` | `{"chatId":"..."}` | привязка chat id |
| `POST` | `/admin/distribution/employees/{id}/messenger` | опц. `{"attachApk":true,"chatId":"..."}` | отправка |
| `POST` | `/admin/distribution/messenger/send` | опц. `employeeIds`, `attachApk` | пакетная отправка |

Ответы маскируют email; chat id в логах — укороченный.

## Код

Пакет `server/.../distribution/messenger/`:

- `MessengerSender` — порт (как `MailSender`)
- `TelegramMessengerSender` — Bot API `sendMessage` / `sendDocument`
- `RecordingMessengerSender` / `NoopMessengerSender` / `DisabledMessengerSender` — тесты и выкл. флаг

`DistributionService` остаётся изолированным от Ktor routing (перенос на Spring без правок маршрутов).

## Ограничения

- Telegram Bot API: документ ≤ ~50 МБ; при превышении — только ссылка.
- Бот должен иметь право писать пользователю (пользователь стартовал диалог / chat id известен).
- Деплой на Beget этим изменением **не** делается.

## Что нужно от оператора (вне кода)

См. чеклист в конце PR / README: токен бота, флаг в `.env`, `PUBLIC_BASE_URL`, chat id сотрудников.
