# Pulse Backend

FastAPI, Prometheus и SQLite. [Установка](../docs/installation.md) · [API и примеры](../docs/api.md) · [Архитектура](../docs/architecture.md) · [Проверки](../docs/testing.md)

В доверенном локальном режиме OpenAPI доступен на /openapi.json. Caddy закрывает его на публичном стенде. Инциденты и результаты сохраняются в registry-data. История метрик остаётся в prometheus-data.
