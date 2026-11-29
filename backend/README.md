# Pulse API

Из корня репозитория:

```sh
docker compose -f infrastructure/compose.yaml --env-file infrastructure/.env.example up --build --wait
python -m unittest discover -s backend/tests -v
docker compose -f infrastructure/compose.yaml --env-file infrastructure/.env.example down
```

Сервис доступен на loopback. GET /health возвращает HTTP 200 и {"status":"ok"}. Контракт в формате OpenAPI доступен по /openapi.json, интерактивная документация — по /docs. Пример использует порт 8000. При выборе другого порта задайте PULSE_PORT также в окружении тестов.
