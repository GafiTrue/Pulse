# Вопросы к защите Pulse

Открывайте указанный исходник во время репетиции. Каждый участник должен отвечать по всем разделам.

## Android

### 1. Как Activity подключается к жизненному циклу?

MainActivity размещает Compose, подписки на lifecycle управляют обновлением. Возврат в RESUMED включает повторное чтение через модель состояния.

[MainActivity.kt](../android/app/src/main/java/dev/pulse/app/MainActivity.kt) · MainActivity.

### 2. Как Compose использует состояние?

Композиция читается как функция состояния. Dashboard передаёт действия в модель, а отображение меняется после эмиссии StateFlow.

[PulseState.kt](../android/app/src/main/java/dev/pulse/app/PulseState.kt) · PulseViewModel.

### 3. Что такое recomposition?

Повторный расчёт участков Compose, которые прочитали изменившееся состояние. Вызов сети остаётся в Repository, чтобы рисование не запускало HTTP.

[DashboardFrame.kt](../android/app/src/main/java/dev/pulse/app/DashboardFrame.kt) · Dashboard.

### 4. Как ViewModel переживает поворот?

ViewModel привязана к владельцу lifecycle и хранит экранное состояние, а долговременный снимок лежит в Room.

[PulseState.kt](../android/app/src/main/java/dev/pulse/app/PulseState.kt) · PulseViewModel.

### 5. Что даёт StateFlow?

Он хранит последнее значение, поэтому новый collector сразу получает актуальное экранное состояние.

[PulseState.kt](../android/app/src/main/java/dev/pulse/app/PulseState.kt) · reconcile.

### 6. Где отменяются устаревшие запросы?

Coroutine принадлежит ViewModel, а проверка поколения исключает публикацию ответа прежнего окна.

[PulseState.kt](../android/app/src/main/java/dev/pulse/app/PulseState.kt) · retry.

### 7. Почему Room работает после process death?

Данные в SQLite-файле устройства. Flow читает сохранённый DAO снимок после новой подписки.

[PulseDatabase.kt](../android/app/src/main/java/dev/pulse/app/PulseDatabase.kt) · observe.

### 8. Что делает DAO?

Описывает SQL-чтение, вставки и снимки. Метрики индексируются окном, целью и меткой времени.

[PulseDatabase.kt](../android/app/src/main/java/dev/pulse/app/PulseDatabase.kt) · PulseDao.

### 9. Зачем нужна транзакция?

Список, ряды и sync timestamp обновляются согласованно. Ошибка до полного успеха оставляет старый набор.

[ServerRepository.kt](../android/app/src/main/java/dev/pulse/app/ServerRepository.kt) · refresh.

### 10. Где собираются HTTP и кеш?

Repository проверяет DTO, получает набор и записывает Room. Compose подписывается через ViewModel.

[ServerRepository.kt](../android/app/src/main/java/dev/pulse/app/ServerRepository.kt) · refresh.

### 11. За что отвечает Retrofit?

Типизированные интерфейсы задают путь, метод и параметры, сериализатор формирует DTO.

[PulseApi.kt](../android/app/src/main/java/dev/pulse/app/PulseApi.kt) · PulseApi.

### 12. За что отвечает OkHttp?

Транспорт, TLS, проверка сертификата и время выполнения вызова. Для анализа используется более длинный дедлайн.

[PulseApi.kt](../android/app/src/main/java/dev/pulse/app/PulseApi.kt) · клиенты API.

### 13. Какие данные хранит Keystore?

Криптографический ключ для AES-GCM. Два значения токенов хранятся как независимый ciphertext.

[ApiCredentials.kt](../android/app/src/main/java/dev/pulse/app/ApiCredentials.kt) · шифрование credentials.

### 14. Какие permissions нужны?

INTERNET и ACCESS_NETWORK_STATE объявлены в манифесте. CI дополнительно проверяет merged manifest и экспорт компонентов.

[AndroidManifest.xml](../android/app/src/main/AndroidManifest.xml) · uses-permission.

### 15. Как TalkBack перемещается по данным?

У Canvas есть семантические действия соседней позиции. Они следуют временной сетке, включая null.

[MetricCharts.kt](../android/app/src/main/java/dev/pulse/app/MetricCharts.kt) · MetricPlot.

### 16. Почему чужой APK не обновляет Pulse?

Package ID, сертификат и допустимый versionCode должны соответствовать правилам Android. Release Smoke проверяет обновление на одном одноразовом ключе.

[release-smoke.py](../android/ci/release-smoke.py) · скрипт проверки обновления.

## Backend

### 17. Почему FastAPI?

Типизированные route и Depends связывают схему, валидацию и OpenAPI.

[routes.py](../backend/app/api/routes.py) · metrics.

### 18. Что проверяет Pydantic?

Модель отклоняет лишние поля публичных DTO и нечисловые значения вне контракта, проверяет временную зону.

[models.py](../backend/app/schemas/models.py) · Contract.

### 19. Что такое ASGI?

Контракт между сервером и приложением для асинхронных запросов. Auth читает путь именно из scope ASGI.

[auth.py](../backend/app/core/auth.py) · protect.

### 20. Как REST представлен в Pulse?

GET читает представление, POST выполняет регистрацию, ACK или запускает анализ.

[routes.py](../backend/app/api/routes.py) · add_server.

### 21. Чем 401 отличается от 403?

401 соответствует отсутствующему или неверному ключу, 403 — известному ключу с недостаточной ролью.

[auth.py](../backend/app/core/auth.py) · protect.

### 22. Как связан request_id с журналом?

Middleware присваивает UUID и передаёт его заголовком. Ошибка включает тот же UUID.

[main.py](../backend/app/main.py) · log_request.

### 23. Почему SQLite?

Мониторинговые ряды хранятся в Prometheus, а для прикладных данных одного backend достаточно локальных транзакций.

[incidents.py](../backend/app/repositories/incidents.py) · database.

### 24. Как backup учитывает WAL?

Online Backup API берёт согласованный снимок, включая зафиксированные изменения. integrity_check выполняется отдельно.

[sqlite_snapshot.py](../backend/app/core/sqlite_snapshot.py) · snapshot.

### 25. Где предотвращаются одновременные анализы?

SQLite атомарно резервирует попытку, а конфликт одного инцидента возвращает 409.

[diagnostics.py](../backend/app/repositories/diagnostics.py) · acquire.

### 26. Что делает вебхук идемпотентным?

Стабильная пара fingerprint и starts_at сохраняет UUID при повторной доставке.

[incidents.py](../backend/app/repositories/incidents.py) · ingest.

### 27. Как ограничен webhook?

После auth тело собирается с предельным размером, Pydantic валидирует пакет, затем сохраняется вся группа.

[incidents.py](../backend/app/api/incidents.py) · webhook.

### 28. Что происходит по дедлайну?

Диагностика ограничена fail_after. Завершение попытки сохраняет бюджет и предыдущий успешный результат.

[diagnostics.py](../backend/app/api/diagnostics.py) · diagnose.

### 29. Как устроено Acknowledge?

Отдельная роль подтверждает UUID один раз. ACK не меняет active/resolved.

[incidents.py](../backend/app/api/incidents.py) · acknowledge.

### 30. Почему API не даёт ввести произвольный URL?

Пользователь передаёт ID. Адрес выбирается из контролируемой allowlist оператора.

[routes.py](../backend/app/api/routes.py) · add_server.

### 31. Как узнать, полна ли история?

База читает limit+1 в одном запросе и выставляет X-Incident-History-Complete.

[incidents.py](../backend/app/api/incidents.py) · incidents.

### 32. Где возникает 503 по метрикам?

Неудача транспорта или неверный формат Prometheus отображаются в унифицированной ошибке upstream.

[prometheus.py](../backend/app/services/prometheus.py) · Prometheus.

## Инфраструктура

### 33. Что даёт Docker?

Среда Python, зависимости и входной процесс закреплены в runtime-образе. CI тестирует отдельно.

[Dockerfile](../backend/Dockerfile) · runtime stage.

### 34. Что даёт Compose?

Связывает сеть, зависимости, healthchecks и постоянные тома без ручного старта компонентов.

[compose.yaml](../infrastructure/compose.yaml) · services.

### 35. Кто опрашивает exporter?

Prometheus делает scrape по file_sd-конфигурации, exporter предоставляет состояние.

[prometheus.yml](../infrastructure/prometheus/prometheus.yml) · scrape_configs.

### 36. Что такое recording rule?

Выражение вычисляется заранее и сохраняет ряд с единым названием для запроса API.

[rules.yml](../infrastructure/prometheus/rules.yml) · pulse:cpu_percent и другие записи.

### 37. Как сравнивать instant и range?

Instant нужен для состояния сейчас, query_range возвращает значения по сетке окна.

[prometheus.py](../backend/app/services/prometheus.py) · servers и metrics.

### 38. Что делает Alertmanager?

Группирует события, отправляет и повторяет вебхук, передаёт resolved.

[alertmanager.yml](../infrastructure/alertmanager/alertmanager.yml) · route.

### 39. Что фактически отражает Node Exporter?

Доступные контейнеру Linux CPU, диски и интерфейсы. Docker Desktop добавляет границу VM.

[compose.yaml](../infrastructure/compose.yaml) · node-exporter.

### 40. Где завершается TLS?

На Caddy. FastAPI привязан к 127.0.0.1 на хосте.

[Caddyfile.p08](../infrastructure/alertmanager/Caddyfile.p08) · reverse_proxy.

### 41. Зачем whitelist путей?

Публичная маршрутизация ограничивается HTTPS API. Внутренние health и webhook остаются закрыты.

[Caddyfile.p08](../infrastructure/alertmanager/Caddyfile.p08) · pulseRead и pulseWrite.

### 42. Как устроен TargetDown?

up=0 должно оставаться истинным минуту. Unknown не приравнивается к DOWN.

[rules.yml](../infrastructure/prometheus/rules.yml) · TargetDown.

### 43. Где проверяются пороги?

promtool исполняет фиксированные ряды и сравнивает ожидаемые алерты.

[rules-test.yml](../infrastructure/prometheus/rules-test.yml) · alert_rule_test.

### 44. Как срабатывает порог CPU?

Ресурсный порог учитывает текущую доступность up=1, чтобы устаревший высокий CPU не поддерживал событие.

[rules.yml](../infrastructure/prometheus/rules.yml) · HighCPUUsage.

### 45. Где лежат данные после рестарта?

Prometheus и прикладные БД используют именованные тома. Обычный down сохраняет тома.

[compose.yaml](../infrastructure/compose.yaml) · volumes.

### 46. Зачем healthcheck?

Проверяет readiness и запускает зависимые сервисы после доступности нужного контейнера.

[compose.yaml](../infrastructure/compose.yaml) · healthcheck.

### 47. Чем Docker Desktop отличается от Linux VM?

На Windows контейнеры Linux запущены внутри виртуальной среды, она влияет на охват наблюдений.

[architecture.md](../docs/architecture.md) · Мониторинг и диагностика.

### 48. Обновлялась ли VM этим этапом?

Нет. Проверка облачного HTTPS отделена от CI, хостовый Caddy и TSDB требуют отдельной приёмки.

[security.md](../docs/security.md) · Подтверждённые результаты P10.

## AI

### 49. Как проходит GigaChat OAuth?

Backend передаёт Basic Authorization Key, scope и UUID RqUID, разбирает срок access token.

[gigachat.py](../backend/app/services/gigachat.py) · _access_token.

### 50. Почему access token кешируется?

Снижает число OAuth-запросов. Перед истечением выполняется синхронизированное обновление.

[gigachat.py](../backend/app/services/gigachat.py) · _access_token.

### 51. Что собирает Context Builder?

Агрегаты до и после начала события, покрытие и число соседних инцидентов.

[diagnostics.py](../backend/app/services/diagnostics.py) · collect.

### 52. Что уходит провайдеру?

Агрегаты, кандидаты и идентификаторы наблюдений. Ключи Pulse и тексты аннотаций не входят в запрос.

[diagnostics.py](../backend/app/services/diagnostics.py) · build.

### 53. Как используется structured output?

Поставщик получает схему, а сервер проверяет её независимо и отклоняет неподходящие поля.

[diagnostic_llm.py](../backend/app/services/diagnostic_llm.py) · ModelAnswer.

### 54. Как валидируется evidence?

Каждая ссылка должна присутствовать в допустимом множестве наблюдений для выбранной причины.

[diagnostics.py](../backend/app/services/diagnostics.py) · build.

### 55. Что такое галлюцинация в этом случае?

Неподтверждённая причина или ссылка. Pulse отклоняет неизвестный evidence и требует ручной проверки гипотезы.

[test_diagnostics.py](../backend/tests/test_diagnostics.py) · test_pipeline_rejects_unsupported_claim.

### 56. Как ограничен prompt injection?

Свободный текст аннотаций не участвует в формировании провайдерского контекста. Ответ ограничен кодами.

[diagnostics.py](../backend/app/services/diagnostics.py) · collect.

### 57. Когда выполняется резерв квоты?

После авторизации и проверки инцидента, до вызова провайдера.

[diagnostics.py](../backend/app/api/diagnostics.py) · diagnose.

### 58. Какая квота сохраняется?

До пяти за минуту и настраиваемый предел за сутки учитывают принятые попытки, включая ошибки.

[diagnostics.py](../backend/app/repositories/diagnostics.py) · acquire.

### 59. Какие дедлайны действуют?

У провайдера максимум 30 с, диагностический блок ограничен 40 с, Android POST — 60 с.

[diagnostics.py](../backend/app/api/diagnostics.py) · DIAGNOSIS_WORK_TIMEOUT.

### 60. Чем Live отличается от Fixture?

Live вызывает настроенный внешний адаптер. Fixture строит детерминированный ответ и маркируется.

[diagnostic_llm.py](../backend/app/services/diagnostic_llm.py) · analyze.

### 61. Почему сохраняется прежний диагноз?

Репозиторий заменяет ответ только при успешной валидации. Ошибка отражается отдельно.

[diagnostics.py](../backend/app/repositories/diagnostics.py) · finish.

### 62. Что значит частичное покрытие?

received меньше expected. API различает пропуски, отсутствие истории и недоступность Prometheus.

[diagnostics.py](../backend/app/services/diagnostics.py) · collect.

### 63. Можно ли выполнять предложенные команды?

В текущей архитектуре backend формирует только фиксированные ручные проверки. Автоматических действий на хосте нет.

[diagnostics.py](../backend/app/services/diagnostics.py) · build.

### 64. Подтверждён ли настоящий GigaChat?

Владелец подтвердил на P08.6. На P10 CI использует mock/fixture, а не платные вызовы.

[test-summary.md](../demo/test-summary.md) · P08.6 — ручная приёмка.

## Инженерные практики

### 65. Почему не XML Views?

Compose удобен для отображения текущего состояния. XML и ViewBinding лучше подходят существующим императивным экранам.

[adr.md](../docs/adr.md) · ADR-001.

### 66. Почему не WebSocket?

Polling проще повторяется после сбоя и уже работает в foreground. Push лучше при большем масштабе и требовании низкой задержки.

[adr.md](../docs/adr.md) · ADR-005.

### 67. Зачем unit-тесты?

Они быстро проверяют отдельный алгоритм, например nearest slot и статистику без null.

[MetricAnalysisTest.kt](../android/app/src/test/java/dev/pulse/app/MetricAnalysisTest.kt) · MetricAnalysisTest.

### 68. Что тестирует HTTP integration?

FastAPI выполняет валидацию, middleware и маршрут. Проверяются коды, схемы и request_id.

[test_api_auth.py](../backend/tests/test_api_auth.py) · test_cloud_mutation_permissions_and_malformed_credentials.

### 69. Что является E2E?

Compose получает реальный отказ exporter, Alertmanager создаёт инцидент, API подтверждает и читает итог.

[incident_e2e.py](../infrastructure/incident_e2e.py) · сквозной сценарий __main__.

### 70. Что даёт CI?

Чистый checkout автоматизирует сборку и тесты. Ссылки на run привязывают утверждение к коммиту.

[backend.yml](../.github/workflows/backend.yml) · contract job.

### 71. Что даёт coverage?

Долю выполненных строк. Значение 93,29% не измеряет качество всех сценариев.

[security.md](../docs/security.md) · Проверки и артефакты.

### 72. Что даёт Git?

Полный SHA обозначает дерево и историю. Предыдущий проверенный SHA остаётся точкой воспроизведения.

[development-history.md](../docs/development-history.md) · история этапов.

### 73. Что такое stacked PR?

База дочерней работы — ветка предыдущего этапа. После человеческого ревью и интеграции зависимость переносится на main.

[p09-merge-plan.md](../docs/p09-merge-plan.md) · порядок интеграции.

### 74. Зачем ADR?

Фиксирует контекст и цену решения. Читатель может сопоставить выбор с более масштабным вариантом.

[adr.md](../docs/adr.md) · архитектурные решения.

### 75. Что такое STRIDE?

Классы угроз, через которые обсуждаются границы доверия, меры и остаточные риски.

[threat-model.md](../docs/threat-model.md) · таблица STRIDE.

### 76. Что фактически восстановлено из backup?

UUID, ack, resolved, fixture диагноз и бюджет в отдельном Compose-проекте.

[incident_e2e.py](../infrastructure/incident_e2e.py) · verify_restore.

### 77. Почему контейнерный Trivy зелёный с High?

Workflow публикует полный аудит. Успех означает завершение сканирования, не отсутствие находок.

[security.yml](../.github/workflows/security.yml) · dependencies job.

### 78. Что доказывает Release Smoke?

Повторяемую unsigned сборку и обновление под тем же одноразовым сертификатом. Ключ владельца требует отдельного выпуска.

[build-cloud-release.sh](../android/ci/build-cloud-release.sh) · build.

### 79. Когда выпуск считается завершённым?

После человеческих ревью, интеграции, CI и согласованной подписи с проверкой отпечатка. Тег указывает на проверенный SHA.

[release-signing.md](../docs/release-signing.md) · Выпуск из защищённой main.

### 80. Как проверить небольшую правку?

В тренировочной ветке сформулировать старую и новую границу, изменить ровно одно правило, прогнать целевой тест.

[rules-test.yml](../infrastructure/prometheus/rules-test.yml) · проверка правила.
