# Обновление Pulse с P07 до P08 и подключение GigaChat

Перед запуском сделайте снимок диска VM или согласованную резервную копию томов. Команды рассчитаны на Bash, checkout `~/Pulse`, Compose-проект P07 и Caddy на хосте. Для одного сайта используется готовый [Caddyfile.p08](../infrastructure/alertmanager/Caddyfile.p08). Если Caddyfile содержит другие сайты, пользовательские правила TLS или глобальные настройки, перенесите только маршруты Pulse в отдельный кандидат и проверьте его до установки.

Этот вариант подключает GigaChat-3-Ultra через личный scope GIGACHAT_API_PERS. Для VM создайте новый Authorization Key в личном кабинете. Ключ вводится в терминале VM скрыто. [Модель и тариф](https://developers.sber.ru/docs/ru/gigachat/models/gigachat-3-ultra), [сертификаты НУЦ Минцифры](https://developers.sber.ru/docs/ru/gigachat/certificates).

## Обновление

```bash
set -euo pipefail
set +x
umask 022
cd "$HOME/Pulse"
STATE="$HOME/.config/pulse/p07"
test -s "$STATE/project"
test -r "$STATE/secrets.env"
test -f infrastructure/compose.override.yaml
git diff --quiet
git diff --cached --quiet
PROJECT=$(cat "$STATE/project")
RUNNING=$(docker ps \
  --filter "label=com.docker.compose.project.working_dir=$(cd infrastructure && pwd -P)" \
  --filter "label=com.docker.compose.service=backend" \
  --format '{{.Label "com.docker.compose.project"}}')
test "$RUNNING" = "$PROJECT"
test ! -e "$STATE/p08-previous-sha"
test ! -e "$STATE/p08.env"
sudo test ! -e /etc/caddy/Caddyfile.p08-before

git fetch origin feature/P08-ai-diagnostics
read -r -p "Проверенный полный SHA P08: " P08_SHA
[[ "$P08_SHA" =~ ^[0-9a-f]{40}$ ]]
git merge-base --is-ancestor "$P08_SHA" origin/feature/P08-ai-diagnostics

command -v openssl >/dev/null
CA_HOST="$STATE/gigachat-ca.pem"
test ! -e "$CA_HOST"
CA_TMP=$(mktemp -d "$STATE/gigachat-ca.XXXXXXXX")
trap 'rm -f -- "$CA_TMP/root.crt" "$CA_TMP/sub.crt" "$CA_TMP/bundle.pem"; rmdir -- "$CA_TMP"' EXIT
CERT_URL=https://gu-st.ru/content/lending
curl --proto "=https" --tlsv1.2 -fsS --max-time 30 "$CERT_URL/russian_trusted_root_ca_pem.crt" -o "$CA_TMP/root.crt"
curl --proto "=https" --tlsv1.2 -fsS --max-time 30 "$CERT_URL/russian_trusted_sub_ca_pem.crt" -o "$CA_TMP/sub.crt"
openssl verify -check_ss_sig -CAfile "$CA_TMP/root.crt" "$CA_TMP/root.crt"
openssl verify -CAfile "$CA_TMP/root.crt" "$CA_TMP/sub.crt"
{ cat "$CA_TMP/root.crt"; printf '\n'; cat "$CA_TMP/sub.crt"; printf '\n'; } > "$CA_TMP/bundle.pem"

read -rs -p "Новый GigaChat Authorization Key (без Basic): " GIGA_KEY
printf '\n'
[[ "$GIGA_KEY" =~ ^[A-Za-z0-9+/]+={0,2}$ ]]
(
  umask 077
  git rev-parse HEAD > "$STATE/p08-previous-sha"
  cp infrastructure/compose.override.yaml "$STATE/p08-compose-override.before.yaml"
  {
    printf 'PULSE_LLM_MODE=live\nPULSE_LLM_TIMEOUT=30\nPULSE_LLM_DAILY_LIMIT=30\n'
    printf 'PULSE_GIGACHAT_SCOPE=GIGACHAT_API_PERS\n'
    printf 'PULSE_GIGACHAT_AUTHORIZATION_KEY=%s\n' "$GIGA_KEY"
    printf 'PULSE_GIGACHAT_CA_HOST=%s\n' "$CA_HOST"
    printf 'PULSE_DIAGNOSTIC_TOKEN='
    openssl rand -hex 32
  } > "$STATE/p08.env"
)
unset GIGA_KEY
# Публичные сертификаты должны читаться непривилегированным процессом внутри Docker.
install -m 644 "$CA_TMP/bundle.pem" "$CA_HOST"
sudo cp -p /etc/caddy/Caddyfile /etc/caddy/Caddyfile.p08-before
git switch --detach "$P08_SHA"
cmp -s infrastructure/compose.override.yaml "$STATE/p08-compose-override.before.yaml"

# umask 022 применяется к checkout. Права исправляются только у отслеживаемых исходников и конфигов.
find backend/app infrastructure/prometheus infrastructure/alertmanager -type d -exec chmod a+rx {} +
git ls-files -z backend/app infrastructure/prometheus infrastructure/alertmanager |
  xargs -0 -r chmod a+r

cd infrastructure
base_env=()
[[ ! -f .env ]] || base_env+=(--env-file .env)
unset PULSE_REQUIRE_AUTH PULSE_READ_TOKEN PULSE_ACK_TOKEN PULSE_REGISTER_TOKEN PULSE_WEBHOOK_TOKEN
unset PULSE_LLM_API_KEY PULSE_LLM_BASE_URL PULSE_LLM_MODEL PULSE_LLM_MODE PULSE_LLM_TIMEOUT
unset PULSE_DIAGNOSTIC_TOKEN PULSE_LLM_DAILY_LIMIT PULSE_LLM_PROVIDER
unset PULSE_GIGACHAT_AUTHORIZATION_KEY PULSE_GIGACHAT_SCOPE PULSE_GIGACHAT_CA_HOST PULSE_GIGACHAT_CA_FILE
dc=(docker compose -p "$PROJECT" "${base_env[@]}" --env-file "$STATE/secrets.env" --env-file "$STATE/p08.env"
  -f compose.yaml -f compose.override.yaml -f compose.p08-cloud.yaml -f compose.p08-gigachat.yaml --profile incidents)
"${dc[@]}" config --quiet

# Для выделенного Caddyfile укажите single. Для общего Caddyfile измените только блок Pulse.
read -r -p "Caddyfile выделен только Pulse и не содержит дополнительных настроек? [single/edit]: " CADDY_LAYOUT
case "$CADDY_LAYOUT" in
  single) sudo install -m 644 alertmanager/Caddyfile.p08 /etc/caddy/Caddyfile.p08-next ;;
  edit)
    sudo cp -p /etc/caddy/Caddyfile /etc/caddy/Caddyfile.p08-next
    sudoedit /etc/caddy/Caddyfile.p08-next ;;
  *) exit 1 ;;
esac
sudo caddy validate --config /etc/caddy/Caddyfile.p08-next --adapter caddyfile

"${dc[@]}" build backend
"${dc[@]}" run --rm --no-deps -T --entrypoint python backend - <<'PY'
import os
import socket

from app.services.gigachat import tls_context

context = tls_context(os.environ["PULSE_GIGACHAT_CA_FILE"])
for host, port in (("ngw.devices.sberbank.ru", 9443), ("api.giga.chat", 443)):
    with socket.create_connection((host, port), timeout=10) as connection:
        with context.wrap_socket(connection, server_hostname=host):
            print(f"Verified TLS: {host}:{port}")
PY
"${dc[@]}" up -d --wait backend prometheus node-exporter alertmanager
"${dc[@]}" exec -T backend sh -c 'test "$(id -u)" = 65534 && test -r /app/app/main.py && test -r /etc/pulse/gigachat-ca.pem'
curl -fsS http://127.0.0.1:8000/internal/health >/dev/null
test "$(curl -sS -o /dev/null -w '%{http_code}' http://127.0.0.1:8000/health)" = 401
sudo cp -p /etc/caddy/Caddyfile.p08-next /etc/caddy/Caddyfile
sudo systemctl reload caddy
```

`compose.p08-cloud.yaml` задаёт облачную авторизацию, а `compose.p08-gigachat.yaml` подключает bundle только для GigaChat и выбирает провайдера. Облачная конфигурация задаёт `PULSE_REQUIRE_AUTH=1` буквально. Compose читает отдельные env-файлы, сохраняет имя проекта, тома, токены P07 и существующие политики перезапуска. В Caddy используются прежнее имя сайта и TLS, а приложение FastAPI проверяет назначение каждого токена.

## Проверка

```bash
set -euo pipefail
set +x
STATE="$HOME/.config/pulse/p07"
HOST=https://153-51-182-113.sslip.io
status() { curl --max-time 65 -sS -o /dev/null -w '%{http_code}' "$@"; }
test "$(status "$HOST/health")" = 401
test "$(status -X POST "$HOST/internal/alertmanager")" = 404
test "$(status "$HOST/internal/health")" = 404

read_token=$(sed -n 's/^PULSE_READ_TOKEN=//p' "$STATE/secrets.env")
test -n "$read_token"
read_request() {
  printf 'header = "Authorization: Bearer %s"\n' "$read_token" | status --config - "$@"
}
for path in /health /v1/servers /v1/servers/demo-node/metrics /v1/incidents; do
  test "$(read_request "$HOST$path")" = 200
done
test "$(read_request -X POST "$HOST/v1/servers")" = 403
read -r -p "ID существующего демонстрационного инцидента: " INCIDENT_ID
[[ "$INCIDENT_ID" =~ ^[0-9a-fA-F-]{36}$ ]]
DIAGNOSIS="$HOST/v1/incidents/$INCIDENT_ID/diagnosis"
test "$(read_request -X POST "$DIAGNOSIS")" = 403
unset read_token
```

В Android оставьте прежний токен под кнопкой **Доступ к API**. Для Acknowledge там нужен операторский токен. В **AI → Доступ к диагностике** сохраните отдельно `PULSE_DIAGNOSTIC_TOKEN` из защищённого `p08.env`. Передавайте мобильные токены отдельно от APK по защищённому каналу. Ключ провайдера предназначен только для backend. Для проверки GigaChat запустите один анализ из приложения, проверьте ответ в режиме Live и Acknowledge в той же сессии. Этот анализ учитывается в лимите. Предварительная проверка TLS проверяет сертификаты и имена хостов без запроса токена или генерации. Настройте `PULSE_LLM_DAILY_LIMIT` в `p08.env` и пересоздайте backend при необходимости. Значение 0 блокирует все новые попытки. Не используйте `docker compose config` без `--quiet` и не выводите env-файлы.

## Откат к P07

```bash
set -euo pipefail
set +x
umask 022
cd "$HOME/Pulse"
STATE="$HOME/.config/pulse/p07"
PROJECT=$(cat "$STATE/project")
PREVIOUS_SHA=$(cat "$STATE/p08-previous-sha")
cmp -s infrastructure/compose.override.yaml "$STATE/p08-compose-override.before.yaml"
sudo caddy validate --config /etc/caddy/Caddyfile.p08-before --adapter caddyfile
git switch --detach "$PREVIOUS_SHA"

cd infrastructure
base_env=()
[[ ! -f .env ]] || base_env+=(--env-file .env)
unset PULSE_REQUIRE_AUTH PULSE_READ_TOKEN PULSE_ACK_TOKEN PULSE_REGISTER_TOKEN PULSE_WEBHOOK_TOKEN
dc=(docker compose -p "$PROJECT" "${base_env[@]}" --env-file "$STATE/secrets.env"
  -f compose.yaml -f compose.override.yaml --profile incidents)
"${dc[@]}" config --quiet
"${dc[@]}" up -d --build --wait backend prometheus node-exporter alertmanager
curl -fsS http://127.0.0.1:8000/internal/health >/dev/null
test "$(curl -sS -o /dev/null -w '%{http_code}' http://127.0.0.1:8000/health)" = 401
sudo cp -p /etc/caddy/Caddyfile.p08-before /etc/caddy/Caddyfile
sudo systemctl reload caddy
test "$(curl -sS -o /dev/null -w '%{http_code}' https://153-51-182-113.sslip.io/health)" = 401
```

Откат использует прежний Compose-проект и прежние тома. История инцидентов, результаты диагностики и счётчик попыток остаются в SQLite для следующего обновления. Закрытое хранилище токенов и резервные файлы сохраняются.
