# Обновление облачного стенда Pulse до P08

Работайте в существующем checkout `~/Pulse` после ревью P08. Сохраните работающий SHA, резервную копию томов, Caddyfile, имя Compose-проекта, `compose.override.yaml` и защищённый env-файл P07. Не пересоздавайте токены P07. Требуется OpenAI-compatible HTTPS API с `POST /chat/completions`, JSON object mode и поддержкой лимита `max_tokens`. Базовый URL включает версию API, например `https://provider.example/v1`. Корневой сертификат провайдера должен быть доверенным. Используйте ключ с ограниченным бюджетом.

## Обновление

```bash
set -euo pipefail
set +x
umask 022
cd "$HOME/Pulse"
test -f infrastructure/compose.override.yaml
STATE="$HOME/.config/pulse/p07"
test -r "$STATE/secrets.env"
PROJECT=$(cat "$STATE/project")
test -n "$PROJECT"
test ! -e "$STATE/p08-previous-sha"
(umask 077; git rev-parse HEAD > "$STATE/p08-previous-sha")
sudo cp -p /etc/caddy/Caddyfile /etc/caddy/Caddyfile.p08-before
git diff --quiet
git diff --cached --quiet
git fetch origin feature/P08-ai-diagnostics
read -r -p "Проверенный полный SHA P08: " P08_SHA
[[ "$P08_SHA" =~ ^[0-9a-f]{40}$ ]]
git switch --detach "$P08_SHA"
test -f infrastructure/compose.override.yaml

# Исправляет только затронутые каталоги и отслеживаемые исходники/конфиги.
find backend/app infrastructure/prometheus infrastructure/alertmanager -type d -exec chmod a+rx {} +
git ls-files -z backend/app infrastructure/prometheus infrastructure/alertmanager |
  xargs -0 -r chmod a+r

P08_ENV="$STATE/p08.env"
test ! -e "$P08_ENV"
read -r -p "HTTPS base URL: " LLM_BASE
read -r -p "Provider model: " LLM_MODEL
read -rs -p "Provider API key: " LLM_KEY
printf '\n'
[[ "$LLM_BASE" =~ ^https://[A-Za-z0-9./:-]+$ ]]
[[ "$LLM_MODEL" =~ ^[A-Za-z0-9._:/-]+$ ]]
[[ "$LLM_KEY" =~ ^[A-Za-z0-9._~+/=-]+$ ]]
(
  umask 077
  {
    printf 'PULSE_LLM_MODE=live\nPULSE_LLM_TIMEOUT=15\n'
    printf 'PULSE_LLM_BASE_URL=%s\nPULSE_LLM_MODEL=%s\nPULSE_LLM_API_KEY=%s\n' "$LLM_BASE" "$LLM_MODEL" "$LLM_KEY"
    printf 'PULSE_DIAGNOSTIC_TOKEN='
    openssl rand -hex 32
  } > "$P08_ENV"
)
unset LLM_KEY LLM_BASE LLM_MODEL

cd infrastructure
base_env=()
[[ ! -f .env ]] || base_env+=(--env-file .env)
unset PULSE_LLM_API_KEY PULSE_LLM_BASE_URL PULSE_LLM_MODEL PULSE_LLM_MODE PULSE_LLM_TIMEOUT PULSE_DIAGNOSTIC_TOKEN
dc=(docker compose -p "$PROJECT" "${base_env[@]}" --env-file "$STATE/secrets.env" --env-file "$P08_ENV"
    -f compose.yaml -f compose.override.yaml --profile incidents)
"${dc[@]}" config --quiet
"${dc[@]}" up -d --build --wait backend prometheus node-exporter alertmanager
"${dc[@]}" exec -T backend sh -c 'test "$(id -u)" = 65534 && test -r /app/app/main.py'
curl -fsS http://127.0.0.1:8000/internal/health >/dev/null
sudoedit /etc/caddy/Caddyfile
sudo caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile
sudo systemctl reload caddy
```

На этапе `sudoedit` добавьте путь `/v1/incidents/<uuid>/diagnosis` в существующий matcher чтения GET и отдельный matcher POST, сохраняя правила доступа и лимиты P07. Можно расширить шаблон чтения инцидентов до `^/v1/incidents(/[0-9a-fA-F-]{36}(/diagnosis)?)?$`. Для POST используйте `^/v1/incidents/[0-9a-fA-F-]{36}/diagnosis$`. Оба запроса проксируются на уже используемый localhost backend. Webhook и внутренний health остаются закрыты снаружи. После обновления проверьте прежние GET, 401 без токена, 403 для POST диагностики с токеном чтения, 404 webhook снаружи и один анализ с отдельным токеном диагностики. Передавайте мобильному оператору только токен диагностики. Ключ провайдера остаётся на сервере.

`fixture` предназначен для изолированной проверки и маркируется в ответе и приложении. Для приёмки с реальной моделью используйте `live`. Счётчик затрат ограничивает попытки, включая ошибки провайдера. Содержимое логов и аннотаций поставщику не отправляется.

## Откат

```bash
set -euo pipefail
set +x
umask 022
cd "$HOME/Pulse"
STATE="$HOME/.config/pulse/p07"
PROJECT=$(cat "$STATE/project")
git switch --detach "$(cat "$STATE/p08-previous-sha")"
cd infrastructure
base_env=()
[[ ! -f .env ]] || base_env+=(--env-file .env)
docker compose -p "$PROJECT" "${base_env[@]}" --env-file "$STATE/secrets.env" \
  -f compose.yaml -f compose.override.yaml --profile incidents \
  up -d --build --wait backend prometheus node-exporter alertmanager
sudo caddy validate --config /etc/caddy/Caddyfile.p08-before --adapter caddyfile
sudo cp -p /etc/caddy/Caddyfile.p08-before /etc/caddy/Caddyfile
sudo systemctl reload caddy
curl -fsS http://127.0.0.1:8000/internal/health >/dev/null
```

Откат использует прежний проект, авторизацию и тома. Публичный HTTPS-адрес сохраняется. Файлы env и Compose-конфигурацию с развёрнутыми переменными не выводите в лог.
