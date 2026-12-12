#!/usr/bin/env bash
# AO-26: задать ADMIN_PASSWORD_HASH на сервере (Beget).
# Пароль читается с терминала без эха, в историю шелла / git / логи не пишется.
# В .env сохраняется только bcrypt-хэш. Права файла → 600.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="${ENV_FILE:-$ROOT/.env}"
cd "$ROOT"

if [[ ! -t 0 ]]; then
  echo "Запускайте интерактивно в терминале (нужен TTY)." >&2
  exit 1
fi

# Не пишем пароль в историю bash/zsh.
unset HISTFILE
set +o history 2>/dev/null || true

echo "Пароль для экрана настроек тоглов (не отображается)."
read -r -s -p "Новый пароль: " PASS1
echo
read -r -s -p "Ещё раз: " PASS2
echo

if [[ -z "$PASS1" ]]; then
  echo "Пустой пароль запрещён." >&2
  exit 1
fi
if [[ "$PASS1" != "$PASS2" ]]; then
  echo "Пароли не совпадают." >&2
  exit 1
fi

# Хэш через JVM/bcrypt проекта — без передачи пароля в argv (только stdin).
HASH="$(
  printf '%s' "$PASS1" | ./gradlew -q setAdminPasswordHash
)"
# Затираем переменные с plaintext как можно раньше.
PASS1=""
PASS2=""
unset PASS1 PASS2

if [[ -z "$HASH" || "$HASH" != \$2* ]]; then
  echo "Не удалось получить bcrypt-хэш." >&2
  exit 1
fi

touch "$ENV_FILE"
chmod 600 "$ENV_FILE"

if grep -q '^ADMIN_PASSWORD_HASH=' "$ENV_FILE" 2>/dev/null; then
  # portable in-place: temp file, без echo пароля
  TMP="$(mktemp)"
  chmod 600 "$TMP"
  awk -v h="$HASH" '
    BEGIN { done=0 }
    /^ADMIN_PASSWORD_HASH=/ {
      print "ADMIN_PASSWORD_HASH=" h
      done=1
      next
    }
    { print }
    END { if (!done) print "ADMIN_PASSWORD_HASH=" h }
  ' "$ENV_FILE" > "$TMP"
  mv "$TMP" "$ENV_FILE"
else
  printf '\nADMIN_PASSWORD_HASH=%s\n' "$HASH" >> "$ENV_FILE"
fi
chmod 600 "$ENV_FILE"

echo "Готово: ADMIN_PASSWORD_HASH записан в $ENV_FILE (chmod 600)."
echo "Перезапустите Ktor, чтобы подхватить env, например:"
echo "  docker compose -f docker-compose.prod.yml --env-file .env up -d --no-deps --force-recreate server"
echo "Проверка fail-closed до задания хэша уже не нужна; после перезапуска:"
echo "  curl -sS -o /dev/null -w '%{http_code}\n' -X POST https://\$APP_DOMAIN/admin/auth/login -H 'Content-Type: application/json' -d '{\"password\":\"wrong\"}'"
echo "  # ожидается 401; без хэша было бы 503"
