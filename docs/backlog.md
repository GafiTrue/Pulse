# Backlog (предлагаемые GitHub Issues)
В таблице указаны предварительные зоны ответственности. Фактическое выполнение задач фиксируется отдельно в коммитах, PR и отчётах о проверках. Работа ведётся через ветки и PR. P01 соответствует GitHub Issue #1.

| ID | Задача | Ответственный по плану | Срок | Зависимости |
|---|---|---|---|---|
| P01 | Android scaffold, Gradle wrapper, Compose navigation, CI skeleton | Николай | 2 дек | — |
| P02 | FastAPI + OpenAPI contracts + Docker Compose | Николай | 4 дек | P01 |
| P03 | Prometheus, node exporter, queries, alert rules | Николай | 6 дек | P02 |
| P04 | Dashboard + servers UI, loading/error/empty | Асмар | 6 дек | P01, P02 |
| P05 | Retrofit, repository, Room offline + retry | Асмар | 9 дек | P02, P04 |
| P06 | Metrics detail, графики и units | Асмар | 11 дек | P03, P05 |
| P07 | Alertmanager webhook, incident store, mobile incident screen | Николай | 11 дек | P03, P05 |
| P08 | LLM adapter, redaction, schema, timeout, diagnosis screen | Николай | 14 дек | P07 |
| P09 | Unit/integration/UI tests и CI | Асмар | 16 дек | P05–P08 |
| P10 | Безопасность и проверка чистого запуска | Николай | 17 дек | P09 |
| P11 | Ручная приёмка, скриншоты, результаты, README/ADR/AI журнал | Асмар | 19 дек | P10 |
| P12 | Репетиция защиты, тег exam-v1.0 и доступ преподавателя | Асмар | 20 дек | P11 |

## Definition of Done
Каждая задача: код/документация в PR, тесты для изменённого поведения, фактические команды проверки, описание ошибок/ограничений, AI-журнал, review второго участника. Не закрывать задачу при красных тестах без явно описанного блокера.

## Приёмка по задачам
P01: чистая debug сборка, экран запуска, CI с Gradle test. P02: /health и OpenAPI, контейнер стартует с примером env. P03: живые метрики с правильными единицами, тест порога и пропусков. P04: доступность, список/детали, loading/error/empty. P05: кеш переживает process death, retry обновляет данные. P06: графики реальных рядов, пропуски видны. P07: идемпотентный webhook, active/resolved, ack. P08: валидный структурированный ответ с evidence, таймаут, явно подписанный fixture. P09: backend и Android тесты зелёные, отчёт. P10: секреты отсутствуют, release без cleartext, чистый клон. P11: A01–A10 с реальными доказательствами и известными ограничениями. P12: оба объясняют код, альтернативу и тестируемую правку; тег соответствует проверенной версии.
