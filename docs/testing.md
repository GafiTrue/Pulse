# P09 — матрица проверок

Ожидаемые результаты ниже. Фактические отчёты и SHA доступны в тестовом журнале и в артефактах PR. Все автоматические сценарии используют изолированный стенд.

| Сценарий | Среда и команда | Ожидаемый результат / источник фактического результата |
|---|---|---|
| Backend contracts и роли | Linux Compose, `docker compose -f infrastructure/compose.yaml --profile test run --build --rm tests` | Pydantic и OpenAPI, HTTP ошибки, разрешения читателя, оператора и диагностики, отдельный webhook. Pytest XML. |
| Prometheus | Те же unit-тесты и работающий стек | Пропуски, нули, частичная телеметрия, ошибки upstream, allowlist регистрации и живые измерения. Pytest XML и покрытие по модулям. |
| Инциденты | `python3 infrastructure/incident_e2e.py` при запущенном Compose | TargetDown проходит Alertmanager, ack переживает restart, сохраняется тот же ID при resolved. Тесты дополняют проверкой дублей и поздних алертов. |
| Диагностика | `pytest backend/tests/test_diagnostics.py` с окружением backend или Compose | Mock OAuth, обновление токена, дедлайны, квота, конкуренция, ошибка схемы и evidence, кеш при сбое. Реальный платный API в CI отсутствует. |
| JVM Android | Из `android`: `./gradlew testDebugUnitTest` | Coroutine/lifecycle, период, контракты Retrofit, null и ошибки, аналитика графиков и сохранение профиля. JVM XML. |
| Room и сессия | Эмулятор API 33 и 35, `./gradlew connectedDebugAndroidTest` | Keystore, независимые токены, восстановление с флагом незавершённой очистки, Room и экспорт. API 35 проверяет экспорт в авиарежиме. Прерывание очистки моделируется исключением, а не точечным убийством процесса. |
| E2E-01..04 | Compose с fixture и API 33, `python3 android/ci/capture.py` | Healthy, реальный TargetDown, ack и resolved, fixture-диагностика на данных стенда, исчезновение backend, перезапуск, кеш и восстановление. |
| E2E-05 | Те же API 33 и скрипт с переменной `PULSE_UPGRADE_APK` | Обновление двух CI debug APK одним сертификатом и разными versionCode. Проверяются дата первой установки, профиль, избранное, показание Room и зашифрованные credentials. Постоянный канал имеет отдельную проверку установки после выдачи ключа. |

Для E2E запустите из корня `docker compose -f infrastructure/compose.yaml --profile incidents up --build --wait backend node-exporter alertmanager`, предварительно задав `PULSE_LLM_MODE=fixture` и три отдельные случайные тестовые переменные `PULSE_WEBHOOK_TOKEN`, `PULSE_ACK_TOKEN`, `PULSE_DIAGNOSTIC_TOKEN`, как в Android workflow. Установите debug APK в эмулятор API 33. Сценарий останавливает контейнеры тестового стека и изменяет настройки тестового эмулятора.

Метрики производительности — отдельные наблюдения на GitHub Ubuntu CI. Android `am start -W` измеряет холодный запуск. Ожидание экрана, переключение и refresh включают накладные расходы UIAutomator и ADB. PSS берётся из `dumpsys meminfo`, размер БД — из `du -sk`, размер APK — байты. Backend HTTP измеряется из хоста CI, длительность webhook — через FastAPI TestClient, в XML. Это не нагрузочное тестирование.

Ручная приёмка владельцем P08.6 и опубликованное ревью второго участника учитываются отдельно.
