# Pulse API

Из каталога infrastructure выполните `docker compose --env-file .env.example up --build --wait backend node-exporter`. Для проверки запустите `docker compose --profile test run --build --rm tests`, затем `docker compose --profile test down`.

GET /health возвращает HTTP 200 и {"status":"ok"}. OpenAPI доступен по /openapi.json, интерактивная документация — по /docs. Контракты операций /v1 из specification.md опубликованы со схемами будущих успешных ответов. Операции инцидентов и диагностики документированы ниже.

Идентификатор сервера — логическое имя длиной 1–64 символа: первая буква a–z, затем допускаются также цифры, дефис и подчёркивание. Incident.id и request_id — UUID. Время передаётся в ISO 8601 с часовым поясом, ответы сериализуются в UTC. Для CPU, RAM и диска единица %, диапазон 0–100. Для сетевого трафика — bytes/s, для uptime — seconds. Пропущенный замер имеет value=null, измеренный ноль — value=0. Пустой ряд содержит points=[].

Ошибки содержат code, message и request_id. Тот же UUID выдаётся в X-Request-ID. HTTP-журнал приложения содержит JSON с шаблоном маршрута, методом, статусом и UUID. PULSE_PORT задаёт порт хоста (по умолчанию 8000), PULSE_LOG_LEVEL — уровень журнала запросов (INFO). Стенд привязан к loopback.

## Серверы и метрики

GET /v1/servers перечисляет зарегистрированные логические ID. POST /v1/servers с JSON {"target_id":"demo-node"} идемпотентно регистрирует разрешённую цель и возвращает HTTP 200. Файл infrastructure/prometheus/targets.json связывает каждый ID ровно с одним адресом exporter. Адрес задаёт оператор. После изменения конфигурации перезапустите backend. demo-node зарегистрирован по умолчанию; дополнительные регистрации хранятся в томе registry-data. Удаление ID из allowlist сразу после перезапуска исключает его из API.

GET /v1/servers/{id}/metrics принимает window=15m (по умолчанию) или 1h. Ответ содержит 31 или 121 точку на ряд, на сетке UTC с шагом 30 секунд. Availability имеет единицу boolean: 1 означает успешный scrape, 0 — неудачный, null — нет данных. Статус сервера соответственно up, down или unknown. При down ресурсные измерения отсутствуют. При недоступности самого Prometheus API отвечает 503 с request_id. Неизвестный ID даёт 404, неверный формат ID или окна — 422. Все шесть рядов за выбранное окно запрашиваются одним query_range с общим дедлайном 3 секунды на сетевой обмен. Некорректная структура ответа Prometheus даёт HTTP 503 с request_id.

В MetricsResponse поле window_end задаёт включительную правую границу окна UTC, совпадающую с параметром end запроса Prometheus. Левая граница — window_end минус 900 или 3600 секунд; обе включены. Шаг ровно 30 секунд. Отсутствие измерения в конце не меняет границы.

## P07 Incident API

GET /v1/incidents принимает status=active|resolved, severity=info|warning|critical, server_id, limit от 1 до 100 (50 по умолчанию). Порядок starts_at DESC, id DESC. Ответ содержит один согласованный снимок последних записей, без offset-пагинации. X-Incident-History-Complete сообщает, поместились ли все записи с учётом фильтра. GET /v1/incidents/{id} возвращает один инцидент. POST /v1/incidents/{id}/ack принимает Authorization: Bearer с отдельным операторским токеном, сохраняет первое acknowledged_at и возвращает обновлённый объект. Модель передаёт starts_at, ends_at и acknowledged_at в UTC. 401, 404 и 422 используют общий формат code, message, request_id.

Внутренний POST /internal/alertmanager принимает группу firing/resolved максимум из 100 событий, тело до 128 КиБ и отдельный секрет. Для resolved требуется endsAt не раньше startsAt. Усечённые пакеты и некорректные события отклоняются целиком. Эндпоинт исключён из публичной маршрутизации и автоматически генерируемой OpenAPI.

При PULSE_REQUIRE_AUTH=1 весь внешний API требует Authorization: Bearer. PULSE_READ_TOKEN разрешает чтение. PULSE_ACK_TOKEN разрешает чтение и подтверждение. PULSE_REGISTER_TOKEN разрешает чтение и регистрацию. Отсутствие соответствующего ключа оставляет операцию закрытой. Внутренний health доступен контейнеру. Webhook использует свой секрет отдельно от внешнего API.

## P08 Diagnosis API

POST /v1/incidents/{id}/diagnosis требует отдельный PULSE_DIAGNOSTIC_TOKEN. GET того же маршрута возвращает последний сохранённый результат по обычному токену чтения. Контракт DiagnosticResponse дополнен полями summary, observations, manual_commands, telemetry и coverage. telemetry различает complete, partial, no_history и unavailable. Для прежнего сохранённого результата без покрытия используется unknown. coverage содержит expected и received для каждого из шести рядов. Сетка 15 минут включает 31 отметку с шагом 30 секунд. Связанные инциденты подсчитываются для того же сервера в пределах ±15 минут от начала. При превышении верхней границы ответ указывает «20 или более». Hypothesis.evidence содержит ключи из observations. fixture использует реальные входные наблюдения, но результаты помечены как демонстрационные. В live выбор провайдера задаётся PULSE_LLM_PROVIDER. OpenAI-compatible (openai по умолчанию) использует PULSE_LLM_BASE_URL, PULSE_LLM_API_KEY и PULSE_LLM_MODEL. GigaChat (gigachat) использует PULSE_GIGACHAT_AUTHORIZATION_KEY, PULSE_GIGACHAT_SCOPE=GIGACHAT_API_PERS и PULSE_GIGACHAT_CA_FILE с сертификатами НУЦ Минцифры. Модель GigaChat-3-Ultra и официальные HTTPS-адреса заданы в адаптере. Неверные учётные данные провайдера дают HTTP 503 с llm_provider_auth. Ошибки 409, 429, 502, 503 и 504 возвращают code, message и request_id. Сохранённый результат остаётся доступным после ошибки повторного анализа. Бюджет выполнения блока сбора и генерации составляет 40 с, провайдера — от 1 до 30 с (15 с по умолчанию), клиента Android на POST — 60 с. Остальные операции Android используют прежние 12 с. PULSE_LLM_DAILY_LIMIT (0–10000, по умолчанию 30) ограничивает допущенные попытки за скользящие 24 часа, включая неудачные. Счётчик хранится в томе SQLite, общий минутный предел — 5 попыток.

Оператору доступен токен Pulse. Ключ поставщика хранится только на backend. Полный порядок обновления и отката VM приведён в docs/p08-cloud.md.
