# Обновление демостенда до P07

Обновляйте выделенную VM Pulse после технической приёмки PR #20. Сохраните используемый DNS, Docker Compose project name, TLS-конфигурацию и исходные файлы Caddy. Для защиты REST и webhook используются разные случайные токены. Токен оператора нужен только для записи и не входит в APK.

## Подготовка и запуск

1. В каталоге текущего развёртывания сохраните рабочий SHA, используемый Compose project name, конфигурацию и список томов. Убедитесь, что `registry-data`, `prometheus-data` и том Caddy доступны. Сделайте snapshot системного диска VM или резервную копию томов на остановленных сервисах. SQLite с инцидентами хранится рядом с реестром. Не применяйте удаление volumes.
2. Разверните согласованный SHA P07 в рабочем каталоге. В защищённом файле окружения владельца (режим 0600) задайте `PULSE_WEBHOOK_TOKEN` и `PULSE_ACK_TOKEN`. Генерируйте каждое значение независимо командой `openssl rand -hex 32`; не вставляйте их в терминальный вывод CI, Git или APK.
3. Запустите сервисы с прежним именем проекта и конфигурацией публикации портов. Пример для запуска из корня checkout, где `BOOT_ENV` — путь к защищённому env-файлу, а `PROJECT` — существующее имя проекта.

```sh
docker compose -p "$PROJECT" --env-file "$BOOT_ENV" -f infrastructure/compose.yaml --profile incidents config --quiet
docker compose -p "$PROJECT" --env-file "$BOOT_ENV" -f infrastructure/compose.yaml --profile incidents \
  up -d --build --wait backend node-exporter alertmanager
docker compose -p "$PROJECT" --env-file "$BOOT_ENV" -f infrastructure/compose.yaml --profile incidents \
  up -d --force-recreate --wait prometheus alertmanager
```

Команды предполагают Caddy на хосте и backend на 127.0.0.1:8000. Если Caddy работает в Compose, укажите его существующий overlay-файл в каждой команде. При таком размещении оставьте backend доступным по Docker-сети. Backend, Prometheus, Alertmanager и Node Exporter не должны принимать публичный трафик напрямую. Секрет webhook монтируется в Alertmanager как файл; при его ротации пересоздайте backend и Alertmanager.

## Caddy и клиент

Добавьте GET /v1/incidents и GET /v1/incidents/{uuid} к действующим правилам чтения, используя существующий лимит запросов. Не расширяйте matcher до всех методов или префиксов. Публичный маршрут /internal/alertmanager остаётся запрещённым. Для подтверждения инцидентов оператор может открыть отдельный точный matcher только после проверки настройки backend и TLS. Пример для сайта с reverse_proxy на localhost, с сохранением действующего ограничения по сети, если оно используется:

```caddyfile
@incidentRead {
    method GET
    path_regexp incidentRead ^/v1/incidents(/[0-9a-fA-F-]{36})?$
}
handle @incidentRead {
    reverse_proxy 127.0.0.1:8000
}

# Добавить только после настройки PULSE_ACK_TOKEN и на время нужной приёмки.
@incidentAck {
    method POST
    path_regexp incidentAck ^/v1/incidents/[0-9a-fA-F-]{36}/ack$
}
handle @incidentAck {
    reverse_proxy 127.0.0.1:8000
}
```

Сохраните действующий отказ по умолчанию. Прогоните `caddy validate --config /etc/caddy/Caddyfile` и перезагрузите конфигурацию Caddy. Сначала проверьте GET /v1/incidents и HTTP 403 для webhook. Если маршрут ack открыт, пробный запрос без учётных данных должен получить 401. В Pulse оператор вводит токен в диалоге Acknowledge. Приложение хранит его только в памяти на время операции и подтверждает результат после ответа backend. Для общего доступа используйте индивидуальную аутентификацию. Текущий операторский токен предназначен только для ограниченного демостенда.

## Откат

Сначала верните сохранённый Caddyfile, проверьте его и перезагрузите Caddy. Затем в выделенном checkout, где PREVIOUS_SHA — сохранённый SHA работающей сборки, выполните:

```sh
docker compose -p "$PROJECT" --env-file "$BOOT_ENV" -f infrastructure/compose.yaml --profile incidents stop alertmanager
git switch --detach "$PREVIOUS_SHA"
docker compose -p "$PROJECT" --env-file "$BOOT_ENV" -f infrastructure/compose.yaml \
  up -d --force-recreate --build --wait backend prometheus node-exporter
```

Если Caddy работает в Compose, добавьте его прежний overlay и на этом этапе. Проверьте /health, список серверов, метрики и HTTPS. После отката P06 APK продолжает читать метрики. Файл истории P07 в томе сохранится для следующего обновления. Восстанавливайте резервную копию только после остановки сервиса, который пишет в соответствующий том.
