# Pulse API

Из каталога infrastructure выполните `docker compose --env-file .env.example up --build --wait backend`. Для проверки запустите `docker compose --profile test run --build --rm tests`, затем `docker compose --profile test down`.

GET /health возвращает HTTP 200 и {"status":"ok"}. OpenAPI доступен по /openapi.json, интерактивная документация — по /docs. Контракты операций /v1 из specification.md опубликованы со схемами будущих успешных ответов. Сейчас корректные запросы к ним возвращают 501. Регистрация серверов по allowlist, хранение инцидентов и интеграции относятся к следующим задачам.

Идентификатор сервера — логическое имя длиной 1–64 символа: первая буква a–z, затем допускаются также цифры, дефис и подчёркивание. Incident.id и request_id — UUID. Время передаётся в ISO 8601 с часовым поясом, ответы сериализуются в UTC. Для CPU, RAM и диска единица %, диапазон 0–100. Для сетевого трафика — bytes/s, для uptime — seconds. Пропущенный замер имеет value=null, измеренный ноль — value=0. Пустой ряд содержит points=[].

Ошибки содержат code, message и request_id. Тот же UUID выдаётся в X-Request-ID. HTTP-журнал приложения содержит JSON с шаблоном маршрута, методом, статусом и UUID. PULSE_PORT задаёт порт хоста (по умолчанию 8000), PULSE_LOG_LEVEL — уровень журнала запросов (INFO). Стенд привязан к loopback.
