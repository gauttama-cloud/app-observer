# Развёртывание сервера App Observer на Linux VPS

Сервер принимает сессии **только на ваш VPS** (не на внешний SaaS). Стек: **Docker** — Postgres (том) + Ktor + **Caddy** (авто TLS).

Текущий адрес VPS: **`115.186.9.41`**.

На телефоны Ева и Маша из этой инструкции ничего ставить не нужно — только сервер и (позже) ключ в приложении.

---

## Что нужно от вас

| Что | Зачем |
|-----|--------|
| SSH-доступ к VPS `115.186.9.41` | Установка Docker и запуск compose |
| Открытые порты **80** и **443** (ufw / панель хостера) | HTTP→HTTPS и сертификат Let's Encrypt |
| Домен **или** запасной `sslip.io` | TLS; для голого IP Let's Encrypt обычно **не** выдаёт сертификат |
| Сгенерированные секреты в `.env` | `POSTGRES_PASSWORD`, `DEVICE_SHARED_KEY`, `ADMIN_TOKEN` |

Пока сервер на VPS **не поднят**, выгрузка с телефона некуда слать (даже если в APK уже прописан URL).

---

## Два пути адресации

### Путь A — свой домен (предпочтительно)

1. Купите/возьмите домен, например `observer.example.com`.
2. DNS **A-запись** → `115.186.9.41`.
3. В `.env`: `APP_DOMAIN=observer.example.com`.
4. В приложении URL: `https://observer.example.com`.

### Путь B — без своего домена (запасной, sslip.io)

Let's Encrypt **не** рассчитан на «голый» IP. Запасной вариант — имя вида:

```text
115-186-9-41.sslip.io
```

Оно резолвится в `115.186.9.41`. В `.env`:

```env
APP_DOMAIN=115-186-9-41.sslip.io
```

В приложении после получения сертификата:

```text
https://115-186-9-41.sslip.io
```

Аналог: `115.186.9.41.nip.io` (если sslip.io недоступен).

### Временно — cleartext HTTP по IP (до TLS)

Пока Caddy/сертификат ещё не настроены, можно проверить сервер так:

```text
http://115.186.9.41
```

В App Observer Eva:

- BuildConfig по умолчанию: `http://115.186.9.41`
- `network_security_config` разрешает cleartext **только** для хоста `115.186.9.41`; остальной трафик — https-only
- После TLS смените URL на `https://115-186-9-41.sslip.io` (или свой домен) на экране настроек

Порт **8080** наружу в prod-compose **не** публикуется — снаружи только 80/443 через Caddy.

---

## 1. Подготовка VPS

```bash
ssh root@115.186.9.41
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
```

Минимум в `.env`:

```env
APP_DOMAIN=115-186-9-41.sslip.io
ACME_EMAIL=you@example.com
POSTGRES_PASSWORD=...
DEVICE_SHARED_KEY=...
ADMIN_TOKEN=...
MAX_BODY_BYTES=2097152
```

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
| `server` | Ktor, healthcheck `GET /health` |
| `caddy` | Реверс-прокси, порты 80/443, автосертификат |

---

## 4. Проверка curl

Подставьте свой домен/sslip и ключ из `.env`.

### Health (без ключа)

```bash
curl -fsS https://115-186-9-41.sslip.io/health
# ожидается: {"status":"ok"}
```

Временно по HTTP (если слушаете напрямую только на этапе отладки через временный проброс — в prod снаружи обычно HTTPS):

```bash
curl -fsS http://115.186.9.41/health
```

### Создание сессии (с ключом)

```bash
export DEVICE_KEY='вставьте-DEVICE_SHARED_KEY'
curl -fsS -X POST "https://115-186-9-41.sslip.io/sessions" \
  -H "Content-Type: application/json" \
  -H "X-Device-Token: $DEVICE_KEY" \
  -d '{"id":"test-sess-1","targetPackage":"com.example","startedAtMs":1700000000000,"status":"ACTIVE"}'
```

Ожидается **201**. Без заголовка или с неверным ключом — **401**.

### События (идемпотентность)

```bash
curl -fsS -X POST "https://115-186-9-41.sslip.io/sessions/test-sess-1/events" \
  -H "Content-Type: application/json" \
  -H "X-Device-Token: $DEVICE_KEY" \
  -H "Idempotency-Key: batch-1" \
  -d '{"batchId":"batch-1","events":[{"id":"e1","sessionId":"test-sess-1","timestampMs":1700000000100,"source":"TARGET_APP","type":"view_clicked","payloadJson":"{}"}]}'
```

Повтор того же `Idempotency-Key` должен вернуть **200** с `duplicate`.

### Админ

```bash
curl -fsS "https://115-186-9-41.sslip.io/admin/ai-analysis" \
  -H "X-Admin-Token: $ADMIN_TOKEN"
```

---

## 5. Подключение App Observer Eva

1. На VPS задайте `DEVICE_SHARED_KEY` в `.env` и перезапустите stack при смене ключа.
2. В приложении: **Выгрузка на свой сервер** → URL + тот же ключ → **Сохранить сервер**.
3. По умолчанию в debug BuildConfig URL = `http://115.186.9.41`, ключ пустой → выгрузка **выключена**, пока ключ не задан.
4. После TLS смените URL на `https://115-186-9-41.sslip.io` (или свой домен).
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
| Caddy не выдаёт сертификат | DNS A / sslip резолвится в `115.186.9.41`; порты 80/443 открыты снаружи |
| `401` на `/sessions` | `X-Device-Token` = `DEVICE_SHARED_KEY` (или токен из `DEVICE_ALLOWED_TOKENS`) |
| Приложение не шлёт данные | Задан ключ на экране настроек; URL без хвостового `/` |
| Cleartext blocked | Для IP нужен `network_security_config` (уже в APK для `115.186.9.41`); для https-домена cleartext не нужен |
