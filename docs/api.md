# API Pulse

Контракты FastAPI из [routes](../backend/app/api/routes.py), [incidents](../backend/app/api/incidents.py), [diagnostics](../backend/app/api/diagnostics.py) и [Pydantic models](../backend/app/schemas/models.py). В локальном доверенном режиме /openapi.json доступен для проверки схем, на внешнем Caddy закрыт. Примеры синтетические, значения в угловых скобках — обозначения credentials. Read включает действительные Read, Register, Acknowledge или Diagnostics токены. Запись требует своей роли.

Ответ об ошибке имеет поля code, message и request_id, заголовок X-Request-ID совпадает с UUID. 401 означает отсутствующий или некорректный токен. 403 означает действительный токен без права операции. Непредвиденный сбой 500 не раскрывает деталей исключения.

```json
{"code":"unauthorized","message":"Valid bearer token required","request_id":"00000000-0000-4000-8000-000000000002"}
```

Timestamp — ISO 8601 в UTC. value=null означает пропуск, 0 означает замер. window_end — включительная правая граница, слева ровно 900 или 3600 с, шаг 30 с. Метрики cpu/ram/disk (%), network (bytes/s), uptime (seconds), availability (boolean 1/0/null). ID сервера начинается со строчной ASCII-буквы, затем до 63 букв, цифр, дефисов и подчёркиваний. fingerprint поставляет Alertmanager. Пара fingerprint и startsAt определяет экземпляр алерта, UUID выдаёт Pulse. ACK хранит время первого подтверждения.

Диагностика Live использует настроенный backend-провайдер, Fixture детерминирован. У каждого evidence есть запись в observations. Ожидаемые и полученные точки хранятся в coverage. Один анализ на инцидент допускается одновременно. Квота — до 5 попыток за скользящую минуту и до 30 за скользящие сутки по умолчанию, включая неуспешные допущенные попытки. Суточный лимит настраивается. 409 означает конфликт анализа, 429 квоту, 504 дедлайн.

## 1. GET /health

**Роль.** Read. **Параметры и тело.** Нет параметров и тела. **Ответ.** 200, Health. **Ошибки.** 401.

```http
GET /health
Authorization: Bearer <PULSE_ROLE_TOKEN>
```

```json
{
  "status": "ok"
}
```

## 2. GET /v1/servers

**Роль.** Read. **Параметры и тело.** Нет параметров и тела. **Ответ.** 200, Server[]. **Ошибки.** 401, 503.

```http
GET /v1/servers
Authorization: Bearer <PULSE_ROLE_TOKEN>
```

```json
[
  {
    "id": "demo-node",
    "status": "up"
  }
]
```

## 3. POST /v1/servers

**Роль.** Register. **Параметры и тело.** JSON {"target_id":"demo-node"}. Регистрация идемпотентна. **Ответ.** 200, Server. **Ошибки.** 401, 403, 404, 422, 503.

```http
POST /v1/servers
Authorization: Bearer <PULSE_ROLE_TOKEN>
Content-Type: application/json

{"target_id":"demo-node"}
```

```json
{
  "id": "demo-node",
  "status": "up"
}
```

## 4. GET /v1/servers/{id}/metrics

**Роль.** Read. **Параметры и тело.** Path id (target ID), query window=15m или 1h. По умолчанию 15m. **Ответ.** 200, MetricsResponse, пример сокращён до одной точки. **Ошибки.** 401, 404, 422, 503.

```http
GET /v1/servers/demo-node/metrics?window=15m
Authorization: Bearer <PULSE_ROLE_TOKEN>
```

```json
{
  "server_id": "demo-node",
  "window": "15m",
  "window_end": "2026-12-10T09:00:00Z",
  "series": [
    {
      "metric": "cpu",
      "points": [
        {
          "timestamp": "2026-12-10T09:00:00Z",
          "value": null,
          "unit": "%"
        }
      ]
    }
  ]
}
```

## 5. GET /v1/incidents

**Роль.** Read. **Параметры и тело.** Query status, severity, server_id, limit 1–100 (по умолчанию 50), offset допускает только 0. По starts_at DESC, id DESC. **Ответ.** 200, Incident[] и заголовок X-Incident-History-Complete. **Ошибки.** 401, 422.

```http
GET /v1/incidents?status=active&limit=50
Authorization: Bearer <PULSE_ROLE_TOKEN>
```

Заголовок `X-Incident-History-Complete: true`.

```json
[
  {
    "id": "00000000-0000-4000-8000-000000000001",
    "fingerprint": "0000000000000001",
    "alert_name": "TargetDown",
    "server_id": "demo-node",
    "severity": "critical",
    "status": "active",
    "summary": "Пример проверки",
    "description": "Пример учебного события",
    "starts_at": "2026-12-10T09:00:00Z",
    "ends_at": null,
    "acknowledged": false,
    "acknowledged_at": null
  }
]
```

## 6. GET /v1/incidents/{id}

**Роль.** Read. **Параметры и тело.** Path id (UUID), без тела. **Ответ.** 200, Incident. **Ошибки.** 401, 404, 422.

```http
GET /v1/incidents/00000000-0000-4000-8000-000000000001
Authorization: Bearer <PULSE_ROLE_TOKEN>
```

```json
{
  "id": "00000000-0000-4000-8000-000000000001",
  "fingerprint": "0000000000000001",
  "alert_name": "TargetDown",
  "server_id": "demo-node",
  "severity": "critical",
  "status": "active",
  "summary": "Пример проверки",
  "description": "Пример учебного события",
  "starts_at": "2026-12-10T09:00:00Z",
  "ends_at": null,
  "acknowledged": false,
  "acknowledged_at": null
}
```

## 7. POST /v1/incidents/{id}/ack

**Роль.** Acknowledge. **Параметры и тело.** Path id (UUID), без тела. Первое подтверждение сохраняется. **Ответ.** 200, Incident. **Ошибки.** 401, 403, 404, 422.

```http
POST /v1/incidents/00000000-0000-4000-8000-000000000001/ack
Authorization: Bearer <PULSE_ROLE_TOKEN>
```

```json
{
  "id": "00000000-0000-4000-8000-000000000001",
  "fingerprint": "0000000000000001",
  "alert_name": "TargetDown",
  "server_id": "demo-node",
  "severity": "critical",
  "status": "active",
  "summary": "Пример проверки",
  "description": "Пример учебного события",
  "starts_at": "2026-12-10T09:00:00Z",
  "ends_at": null,
  "acknowledged": true,
  "acknowledged_at": "2026-12-10T09:02:00Z"
}
```

## 8. GET /v1/incidents/{id}/diagnosis

**Роль.** Read. **Параметры и тело.** Path id (UUID), без тела. Последний успешный ответ. **Ответ.** 200, DiagnosticResponse. **Ошибки.** 401, 404, 422.

```http
GET /v1/incidents/00000000-0000-4000-8000-000000000001/diagnosis
Authorization: Bearer <PULSE_ROLE_TOKEN>
```

```json
{
  "mode": "fixture",
  "provider": null,
  "incident_server": "demo-node",
  "generated_at": "2026-12-10T09:03:00Z",
  "summary": "Учебные наблюдения",
  "telemetry": "no_history",
  "coverage": {
    "availability": {
      "expected": 31,
      "received": 0
    }
  },
  "observations": {
    "incident": {
      "status": "active"
    }
  },
  "hypotheses": [
    {
      "summary": "Недостаточно данных",
      "evidence": [
        "incident"
      ],
      "uncertainty": "high"
    }
  ],
  "manual_commands": [],
  "checks": [
    "Проверить exporter"
  ],
  "limitations": [
    "Синтетический пример контракта"
  ]
}
```

## 9. POST /v1/incidents/{id}/diagnosis

**Роль.** Diagnostics. **Параметры и тело.** Path id (UUID), без тела. Перед вызовом резервируется квота. **Ответ.** 200, DiagnosticResponse. **Ошибки.** 401, 403, 404, 409, 422, 429, 502, 503, 504.

```http
POST /v1/incidents/00000000-0000-4000-8000-000000000001/diagnosis
Authorization: Bearer <PULSE_ROLE_TOKEN>
```

```json
{
  "mode": "fixture",
  "provider": null,
  "incident_server": "demo-node",
  "generated_at": "2026-12-10T09:03:00Z",
  "summary": "Учебные наблюдения",
  "telemetry": "no_history",
  "coverage": {
    "availability": {
      "expected": 31,
      "received": 0
    }
  },
  "observations": {
    "incident": {
      "status": "active"
    }
  },
  "hypotheses": [
    {
      "summary": "Недостаточно данных",
      "evidence": [
        "incident"
      ],
      "uncertainty": "high"
    }
  ],
  "manual_commands": [],
  "checks": [
    "Проверить exporter"
  ],
  "limitations": [
    "Синтетический пример контракта"
  ]
}
```

## 10. GET /internal/health

**Роль.** Внутренний. **Параметры и тело.** Без тела. Только между проверкой контейнера и FastAPI. **Ответ.** 200, Health. **Ошибки.** Недоступен через Caddy.

```http
GET /internal/health
```

```json
{
  "status": "ok"
}
```

## 11. POST /internal/alertmanager

**Роль.** Webhook. **Параметры и тело.** JSON Group с alerts до 100 и полями fingerprint, status, labels, annotations, startsAt, endsAt. Максимум 128 КиБ. **Ответ.** 204, 204 без тела. **Ошибки.** 401, 413, 422.

```http
POST /internal/alertmanager
Authorization: Bearer <WEBHOOK_TOKEN>
Content-Type: application/json

{"alerts":[{"fingerprint":"0000000000000001","status":"firing","labels":{"alertname":"TargetDown","target_id":"demo-node","severity":"critical"},"annotations":{"summary":"Пример"},"startsAt":"2026-12-10T09:00:00Z"}]}
```

`204 No Content`
