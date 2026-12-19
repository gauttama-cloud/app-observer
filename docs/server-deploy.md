# Развёртывание сервера App Observer на Linux VPS

Сервер принимает сессии **только на ваш VPS** (не на внешний SaaS). Стек: **Docker** — Postgres (том) + Ktor + **Caddy** (авто TLS).

Рекомендуемый хостер для РФ: **Beget** (VPS Ubuntu + Docker). Как заказать и получить IP — см. инструкцию в Context проекта:

[`/cursor/stores/bc-d4d83f49-d707-4e4f-9efe-d977a4eae670/docs/beget-vps-instruction.md`](/cursor/stores/bc-d4d83f49-d707-4e4f-9efe-d977a4eae670/docs/beget-vps-instruction.md)

Ниже везде подставляйте свой **`<IP/домен VPS>`** (IP появится после заказа у хостера).

На телефоны Ева и Маша из этой инструкции ничего ставить не нужно — только сервер и (позже) ключ в приложении.

---

## Что нужно от вас

| Что | Зачем |
|-----|--------|
| SSH-доступ к VPS `<IP VPS>` | Установка Docker и запуск compose |
| Открытые порты **80** и **443** (ufw / панель хостера) | HTTP→HTTPS и сертификат Let's Encrypt |
| Домен **или** запасной `sslip.io` / `nip.io` | TLS; для голого IP Let's Encrypt обычно **не** выдаёт сертификат |
| Сгенерированные секреты в `.env` | `POSTGRES_PASSWORD`, `DEVICE_SHARED_KEY`, `ADMIN_TOKEN` |

Пока сервер на VPS **не поднят** и в приложении не заданы URL+ключ, выгрузка выключена.

---

## Два пути адресации

### Путь A — свой домен (предпочтительно)

1. Возьмите домен, например `observer.example.com`.
2. DNS **A-запись** → `<IP VPS>`.
3. В `.env`: `APP_DOMAIN=observer.example.com`.
4. В приложении URL: `https://observer.example.com`.

### Путь B — без своего домена (запасной, sslip.io / nip.io)

Let's Encrypt **не** рассчитан на «голый» IP. Запасной вариант — имя вида:

```text
<IP-с-точками-заменёнными-на-дефисы>.sslip.io
```

Пример: IP `203.0.113.10` → `203-0-113-10.sslip.io` (резолвится в этот IP). В `.env`:

```env
APP_DOMAIN=<IP-с-дефисами>.sslip.io
```

В приложении после получения сертификата:

```text
https://<IP-с-дефисами>.sslip.io
```

Аналог: `<IP VPS>.nip.io`.

### Временно — cleartext HTTP по IP (до TLS)

Пока сертификат ещё не настроен, можно отладить так:

```text
http://<IP VPS>
```

В App Observer Eva:

- BuildConfig по умолчанию: **пустой** URL и ключ → выгрузка **выключена**
- URL и ключ задаются на экране настроек (или BuildConfig при локальной сборке)
- `network_security_config` по умолчанию **https-only**; для временного HTTP добавьте в XML `domain-config` с вашим `<IP/домен VPS>`
- После TLS укажите `https://…` (домен или sslip.io)

Порт **8080** наружу в prod-compose **не** публикуется — снаружи только 80/443 через Caddy.

---

## 1. Подготовка VPS

```bash
ssh root@<IP VPS>
# или ваш пользователь с sudo
```

### Docker Engine + Compose plugin

```bash
sudo apt-get update
sudo apt-get install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg | sudo gpg --dearmor -o /etc/apt/keyrings/docker.gpg
sudo chmod a+r /etc/apt/keyrings/docker.gpg

echo \
  "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/ubuntu \
  $(. /etc/os-release && echo \"$VERSION_CODENAME\") stable" | \
  sudo tee /etc/apt/sources.list.d/docker.list > /dev/null

sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
sudo usermod -aG docker "$USER"
# перелогиньтесь, затем:
docker version
docker compose version
```

(На Debian/другом дистрибутиве — аналогично с [docs.docker.com](https://docs.docker.com/engine/install/).)

### Firewall (ufw)

```bash
sudo ufw allow OpenSSH
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable
sudo ufw status
```

В панели хостера тоже откройте **80** и **443**, если есть отдельный firewall.

---

## 2. Код и `.env`

```bash
git clone https://github.com/gauttama-cloud/app-observer.git
cd app-observer/server
git checkout develop   # или ветка с этим PR после merge

cp .env.example .env
nano .env
```

Сгенерируйте секреты (не коммитьте `.env`):

```bash
openssl rand -hex 32   # → POSTGRES_PASSWORD
openssl rand -hex 32   # → DEVICE_SHARED_KEY  (вписать тот же ключ в приложение)
openssl rand -hex 32   # → ADMIN_TOKEN
openssl rand -base64 24  # → GRAFANA_ADMIN_PASSWORD
openssl rand -base64 24  # → GRAFANA_PG_PASSWORD (read-only Postgres)
```

Минимум в `.env`:

```env
APP_DOMAIN=<ваш-домен-или-sslip>
APP_IP=<IP VPS>
ACME_EMAIL=you@your-domain.tld
POSTGRES_PASSWORD=...
DEVICE_SHARED_KEY=...
ADMIN_TOKEN=...
GRAFANA_ADMIN_USER=ilia
GRAFANA_ADMIN_PASSWORD=...
GRAFANA_PG_PASSWORD=...
MAX_BODY_BYTES=2097152
```

Для **раздачи APK** (email `/d/{token}`, QR, `GET /apk/latest`) дополнительно:

```env
PUBLIC_BASE_URL=https://<тот-же-APP_DOMAIN>
APK_STORAGE_DIR=/data/apk
SMTP_HOST=...
SMTP_PORT=587
SMTP_USER=...
SMTP_PASSWORD=...
SMTP_FROM=App Observer <noreply@your-domain.tld>
SMTP_STARTTLS=true
```

Том `apk_data` в `docker-compose.prod.yml` монтируется в `APK_STORAGE_DIR` — APK переживают recreate контейнера. Без `SMTP_HOST`/`SMTP_FROM` инвайты по почте недоступны; скачивание `/apk/latest` после публикации через admin API всё равно работает.

`DEVICE_ALLOWED_TOKENS` — опциональный список через запятую, если нужны разные ключи на устройство вместо общего.

---

## 3. Запуск production stack

Из каталога `server/`:

```bash
docker compose -f docker-compose.prod.yml --env-file .env up -d --build
docker compose -f docker-compose.prod.yml ps
docker compose -f docker-compose.prod.yml logs -f --tail=100
```

Сервисы:

| Сервис | Роль |
|--------|------|
| `postgres` | Данные сессий, том `postgres_data` |
| `server` | Ktor, healthcheck `GET /health`, раздача APK (`apk_data`) |
| `grafana` | Дашборды (mem ≤128 MiB), путь `/grafana/` |
| `caddy` | Реверс-прокси, порты 80/443, автосертификат |

### Публикация APK на сервер

После `up` залейте подписанный release APK (multipart admin API):

```bash
curl -fsS -X POST "https://<домен>/admin/distribution/versions" \
  -H "X-Admin-Token: $ADMIN_TOKEN" \
  -F "versionCode=1" \
  -F "versionName=0.1.0" \
  -F "releaseNotes=App Observer Eva release" \
  -F "file=@app-release.apk;type=application/vnd.android.package-archive"
```

Проверка: `curl -fsSI https://<домен>/apk/latest` → `200` и заголовки `X-APK-Version-Code` / `X-APK-SHA256`.

### Grafana (после первого `up`)

1. Создайте read-only роль и (при необходимости) демо-данные:

```bash
chmod +x deploy/scripts/setup-grafana-db.sh
SEED_DEMO=1 ./deploy/scripts/setup-grafana-db.sh
docker compose -f docker-compose.prod.yml --env-file .env up -d grafana caddy
```

2. Откройте `https://<домен-или-sslip>/grafana/` (логин = `GRAFANA_ADMIN_USER` / `GRAFANA_ADMIN_PASSWORD`).
3. Дашборд **App Observer overview** (папка App Observer): latency, timeline сессий, фильтры **Eva / Mary** и **Session**.
4. Анонимный доступ выключен. Строки с id `demo-grafana-*` — тестовые замаскированные данные для графиков.

На VPS ~1 ГБ RAM Grafana ограничена `mem_limit: 128m` — следите, чтобы `postgres` / `server` / `caddy` оставались healthy.

---

## 4. Проверка curl

Подставьте свой `<IP/домен VPS>` или sslip-имя и ключ из `.env`.

### Health (без ключа)

```bash
curl -fsS https://<домен-или-sslip>/health
# ожидается: {"status":"ok"}
```

Временно по HTTP (если ещё отлаживаете до TLS и добавили cleartext в NSC):

```bash
curl -fsS http://<IP VPS>/health
```

### Создание сессии (с ключом)

```bash
export DEVICE_KEY='вставьте-DEVICE_SHARED_KEY'
curl -fsS -X POST "https://<домен-или-sslip>/sessions" \
  -H "Content-Type: application/json" \
  -H "X-Device-Token: $DEVICE_KEY" \
  -d '{"id":"test-sess-1","targetPackage":"com.example","startedAtMs":1700000000000,"status":"ACTIVE"}'
```

Ожидается **201**. Без заголовка или с неверным ключом — **401**.

### События (идемпотентность)

```bash
curl -fsS -X POST "https://<домен-или-sslip>/sessions/test-sess-1/events" \
  -H "Content-Type: application/json" \
  -H "X-Device-Token: $DEVICE_KEY" \
  -H "Idempotency-Key: batch-1" \
  -d '{"batchId":"batch-1","events":[{"id":"e1","sessionId":"test-sess-1","timestampMs":1700000000100,"source":"TARGET_APP","type":"view_clicked","payloadJson":"{}"}]}'
```

Повтор того же `Idempotency-Key` должен вернуть **200** с `duplicate`.

### Админ

```bash
curl -fsS "https://<домен-или-sslip>/admin/ai-analysis" \
  -H "X-Admin-Token: $ADMIN_TOKEN"
```

### Пароль экрана настроек тоглов (AO-26) — для Ilia

Пароль **не** передавать в чат / репозиторий / историю шелла. На VPS пишется только bcrypt-хэш `ADMIN_PASSWORD_HASH`. Без хэша экран настроек **закрыт** (fail-closed, HTTP 503).

На Beget (каталог сервера, обычно `/opt/app-observer/server`):

```bash
cd /opt/app-observer/server
chmod +x scripts/set-admin-password.sh
./scripts/set-admin-password.sh
```

Скрипт спросит пароль дважды **без эха**, запишет только хэш в `.env` (`chmod 600`), затем перезапустите Ktor:

```bash
docker compose -f docker-compose.prod.yml --env-file .env up -d --no-deps --force-recreate server
```

Проверка «закрыто без пароля» (до `set-admin-password` или с пустым хэшем):

```bash
curl -sS -o /dev/null -w '%{http_code}\n' -X POST "https://<домен-или-sslip>/admin/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"password":"x"}'
# ожидается: 503
```

После задания хэша неверный пароль → `401`; верный → JSON с `token` (сессия `X-Admin-Session`).

---

## 5. Подключение App Observer Eva

1. На VPS задайте `DEVICE_SHARED_KEY` в `.env` и перезапустите stack при смене ключа.
2. В приложении: **Выгрузка на свой сервер** → URL + тот же ключ → **Сохранить сервер**.
3. По умолчанию BuildConfig URL и ключ **пустые** → выгрузка **выключена**, пока оба не заданы.
4. Предпочтительно HTTPS (`https://<домен>` или sslip.io). Для временного HTTP добавьте хост в `network_security_config`.
5. Выгрузка идёт **только** на этот адрес, по любой сети с учётом дневного mobile-бюджета.

---

## 6. Обновление сервера

```bash
cd ~/app-observer   # или ваш путь
git pull
cd server
docker compose -f docker-compose.prod.yml --env-file .env up -d --build
```

---

## 7. Бэкап Postgres

```bash
# дамп
docker compose -f docker-compose.prod.yml exec -T postgres \
  pg_dump -U "$POSTGRES_USER" "$POSTGRES_DB" > "backup-$(date +%F).sql"

# восстановление (осторожно: перезапишет данные)
cat backup-YYYY-MM-DD.sql | docker compose -f docker-compose.prod.yml exec -T postgres \
  psql -U "$POSTGRES_USER" "$POSTGRES_DB"
```

Том Docker: `postgres_data` (см. `docker volume ls`).

---

## 8. Локальная разработка (без Caddy)

Только БД:

```bash
cd server
docker compose up -d
./gradlew run
```

Прод-файл: `docker-compose.prod.yml`. Секреты — только в `.env` (есть `.env.example` без реальных значений).

---

## Частые проблемы

| Симптом | Что проверить |
|---------|----------------|
| Caddy не выдаёт сертификат | DNS A / sslip резолвится в `<IP VPS>`; порты 80/443 открыты снаружи |
| `401` на `/sessions` | `X-Device-Token` = `DEVICE_SHARED_KEY` (или токен из `DEVICE_ALLOWED_TOKENS`) |
| Приложение не шлёт данные | Заданы URL **и** ключ на экране настроек; URL без хвостового `/` |
| Cleartext blocked | По умолчанию https-only; для HTTP добавьте `<IP/домен VPS>` в `network_security_config` |
