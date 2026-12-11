# Обновление Pulse P07 на существующей VM

Команды рассчитаны на Bash, checkout `~/Pulse/infrastructure`, установленный на хосте Caddy и существующий `compose.override.yaml`. Выполняйте после подтверждения проверенного SHA P07. Перед обновлением сделайте снимок диска VM или резервную копию томов во время остановки записи. Документ предполагает одно выделенное имя сайта в Caddyfile. При наличии других сайтов или глобальных настроек сохраняйте их при замене блока Pulse.

## Обновление

```bash
set -euo pipefail
set +x
cd "$HOME/Pulse/infrastructure"
test -f compose.override.yaml
test -f /etc/caddy/Caddyfile
git diff --quiet
git diff --cached --quiet

# Проверьте, что найден ровно один backend текущего стека.
PROJECT=$(docker ps \
  --filter "label=com.docker.compose.project.working_dir=$(pwd -P)" \
  --filter "label=com.docker.compose.service=backend" \
  --format '{{.Label "com.docker.compose.project"}}')
test -n "$PROJECT"
test "$(printf '%s\n' "$PROJECT" | wc -l)" -eq 1
read -r -p "Проверенный полный SHA P07: " P07_SHA
[[ "$P07_SHA" =~ ^[0-9a-f]{40}$ ]]
umask 022
STATE="$HOME/.config/pulse/p07"
install -d -m 700 "$STATE"
test ! -e "$STATE/previous-sha"
git rev-parse HEAD > "$STATE/previous-sha"
printf '%s\n' "$PROJECT" > "$STATE/project"
cp -p compose.override.yaml "$STATE/compose.override.before.yaml"
sudo cp -p /etc/caddy/Caddyfile /etc/caddy/Caddyfile.p07-before
git fetch origin feature/P07-incident-management
git switch --detach "$P07_SHA"
cmp -s compose.override.yaml "$STATE/compose.override.before.yaml"

# Значения генерируются в файл. Ключ регистрации не создаётся по умолчанию.
test ! -e "$STATE/secrets.env"
( umask 077; {
  printf 'PULSE_REQUIRE_AUTH=1\n'
  for key in PULSE_READ_TOKEN PULSE_ACK_TOKEN PULSE_WEBHOOK_TOKEN; do
    printf '%s=' "$key"
    openssl rand -hex 32
  done
  printf 'PULSE_REGISTER_TOKEN=\n'
} > "$STATE/secrets.env" )

env_args=()
[[ ! -f .env ]] || env_args+=(--env-file .env)
unset PULSE_REQUIRE_AUTH PULSE_READ_TOKEN PULSE_ACK_TOKEN PULSE_WEBHOOK_TOKEN PULSE_REGISTER_TOKEN
dc=(docker compose -p "$PROJECT" "${env_args[@]}" --env-file "$STATE/secrets.env"
  -f compose.yaml -f compose.override.yaml --profile incidents)
"${dc[@]}" config --quiet
"${dc[@]}" up -d --build --force-recreate --wait backend prometheus node-exporter alertmanager
curl -fsS http://127.0.0.1:8000/internal/health >/dev/null
test "$(curl -sS -o /dev/null -w '%{http_code}' http://127.0.0.1:8000/health)" = 401

# В редакторе замените только маршруты Pulse блоком из alertmanager/Caddyfile.p07.
# Сохраните существующие настройки TLS, лимитов и контроля сети.
sudoedit /etc/caddy/Caddyfile
sudo caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile
sudo systemctl reload caddy
HOST=https://153-51-182-113.sslip.io
test "$(curl -sS -o /dev/null -w '%{http_code}' "$HOST/health")" = 401
test "$(curl -sS -o /dev/null -w '%{http_code}' -X POST "$HOST/internal/alertmanager")" = 404
test "$(curl -sS -o /dev/null -w '%{http_code}' "$HOST/internal/health")" = 404
read_token=$(sed -n 's/^PULSE_READ_TOKEN=//p' "$STATE/secrets.env")
for path in /health /v1/servers /v1/servers/demo-node/metrics /v1/incidents; do
  test "$(curl -sS -o /dev/null -w '%{http_code}' "$HOST$path")" = 401
  printf 'header = "Authorization: Bearer %s"\n' "$read_token" |
    curl --config - -fsS "$HOST$path" >/dev/null
done
code=$(printf 'header = "Authorization: Bearer %s"\n' "$read_token" |
  curl --config - -sS -o /dev/null -w '%{http_code}' -X POST "$HOST/v1/servers")
test "$code" = 403
unset read_token
"${dc[@]}" ps
```

Compose сохраняет существующее имя проекта и тома. Интерфейсы Prometheus, Node Exporter и Alertmanager не публикуются. Backend остаётся на loopback. В режиме P07 запросы к внешнему API требуют bearer-токен. У ключа чтения только GET, токен оператора добавляет Acknowledge. Регистрация доступна только после выдачи отдельного токена `PULSE_REGISTER_TOKEN` и пересоздания backend. До этого она закрыта даже для оператора. Внутренний webhook принимает свой токен, который монтируется в Alertmanager через Compose Secrets. Публичный Caddy не проксирует ни webhook, ни внутренний health.

Выдайте пользователю токен чтения или операторский токен отдельно от APK по защищённому каналу. После установки нажмите **Доступ к API** и вставьте токен. Приложение шифрует его ключом Android Keystore и повторно использует при запуске. Токен можно заменить или удалить через кнопку с ключом. Перед приёмкой после обновления убедитесь, что `compose.override.yaml` сохранил restart-политику, а Caddy использует прежний домен и действующий публичный сертификат.

## Откат

```bash
set -euo pipefail
set +x
cd "$HOME/Pulse/infrastructure"
STATE="$HOME/.config/pulse/p07"
PROJECT=$(cat "$STATE/project")
PREVIOUS_SHA=$(cat "$STATE/previous-sha")
env_args=()
[[ ! -f .env ]] || env_args+=(--env-file .env)
docker compose -p "$PROJECT" "${env_args[@]}" --env-file "$STATE/secrets.env" \
  -f compose.yaml -f compose.override.yaml --profile incidents stop alertmanager
git switch --detach "$PREVIOUS_SHA"
cmp -s compose.override.yaml "$STATE/compose.override.before.yaml"
docker compose -p "$PROJECT" "${env_args[@]}" -f compose.yaml -f compose.override.yaml \
  up -d --build --force-recreate --wait backend prometheus node-exporter
sudo caddy validate --config /etc/caddy/Caddyfile.p07-before --adapter caddyfile
sudo cp -p /etc/caddy/Caddyfile.p07-before /etc/caddy/Caddyfile
sudo systemctl reload caddy
curl -fsS https://153-51-182-113.sslip.io/health
```

Команды не удаляют тома. После отката P06 продолжает читать метрики по прежнему адресу. Файл истории инцидентов остаётся в томе для повторного обновления.
