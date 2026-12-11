# Практические правки для репетиции

Выполняйте на отдельной тренировочной ветке от проверенного SHA. Рабочие ветки сдачи оставляйте без учебных правок. Compose должен быть доступен. Команды запускаются из корня в Bash. На Windows используйте android/gradlew.bat. Требуется показать результат до и после, включая границы и отрицательные случаи.

## 1. Уточнить русскую подпись метрики

**Файл.** [strings.xml](../android/app/src/main/res/values-ru/strings.xml).

**Исходная логика.** Подпись берётся из ресурсов.

**Изменение.** Выберите строку метрики и измените формулировку в RU.

**Тест.** Сборка ресурсов и запуск RU на AVD.

```bash
android/gradlew :app:assembleDebug
```

**Ожидаемый результат.** Ключ ресурса сохраняется, меняется только локализованное значение.

## 2. Проверить границу CPU

**Файл.** [rules-test.yml](../infrastructure/prometheus/rules-test.yml).

**Исходная логика.** Сравнение выше 85%.

**Изменение.** Добавьте sample 85 и 86 в учебный набор и проверьте ожидание.

**Тест.** promtool boundary.

```bash
docker compose -f infrastructure/compose.yaml run --rm --no-deps --entrypoint promtool prometheus test rules /etc/prometheus/rules-test.yml
```

**Ожидаемый результат.** Порог strict, равенство не срабатывает.

## 3. Показать другой учебный порог

**Файл.** [rules.yml](../infrastructure/prometheus/rules.yml).

**Исходная логика.** Цель UP и CPU >85% в течение 5m.

**Изменение.** В ветке репетиции временно выставьте 86 и адаптируйте один положительный и один граничный ряд.

**Тест.** promtool regression.

```bash
docker compose -f infrastructure/compose.yaml run --rm --no-deps --entrypoint promtool prometheus test rules /etc/prometheus/rules-test.yml
```

**Ожидаемый результат.** Изменение порога видно на соответствующем ряде.

## 4. Добавить проверку процента 100

**Файл.** [test_models.py](../backend/tests/test_models.py).

**Исходная логика.** Шкала допускает 0–100.

**Изменение.** Добавьте граничный MetricSeries с value=100, затем ожидание отказа для 100.1.

**Тест.** Pydantic models.

```bash
docker compose -f infrastructure/compose.yaml --profile test run --rm tests tests/test_models.py
```

**Ожидаемый результат.** Выявляет изменение доменной границы.

## 5. Добавить контракт на лишнее поле

**Файл.** [test_api_auth.py](../backend/tests/test_api_auth.py).

**Исходная логика.** Публичные схемы запрещают extra.

**Изменение.** Добавьте отдельный тест запроса с безопасным дополнительным ключом.

**Тест.** FastAPI TestClient.

```bash
docker compose -f infrastructure/compose.yaml --profile test run --rm tests tests/test_api_auth.py
```

**Ожидаемый результат.** Проверяет 422 и request_id.

## 6. Проверить нуль и null

**Файл.** [MetricAnalysisTest.kt](../android/app/src/test/java/dev/pulse/app/MetricAnalysisTest.kt).

**Исходная логика.** Null не входит в среднее.

**Изменение.** Добавьте ряд [0, null, 4] и ожидание 2.

**Тест.** JVM-test.

```bash
android/gradlew :app:testDebugUnitTest --tests '*MetricAnalysisTest'
```

**Ожидаемый результат.** Нулевой замер участвует в статистике.

## 7. Проверить шаг через пропуск

**Файл.** [MetricAnalysisTest.kt](../android/app/src/test/java/dev/pulse/app/MetricAnalysisTest.kt).

**Исходная логика.** Навигация движется по слотам.

**Изменение.** Добавьте три последовательных timestamps с null посередине.

**Тест.** JVM-test.

```bash
android/gradlew :app:testDebugUnitTest --tests '*MetricAnalysisTest'
```

**Ожидаемый результат.** Выбор пропущенного слота сохраняет время.

## 8. Уточнить вывод короткого uptime

**Файл.** [MetricAnalysis.kt](../android/app/src/main/java/dev/pulse/app/MetricAnalysis.kt).

**Исходная логика.** Короткая длительность показывает секунды.

**Изменение.** Сделайте проверку на 59/60 секунд и поменяйте только формат строки в репетиции.

**Тест.** MetricAnalysisTest.

```bash
android/gradlew :app:testDebugUnitTest --tests '*MetricAnalysisTest'
```

**Ожидаемый результат.** Численные значения остаются прежними.

## 9. Проверить 503 при чтении

**Файл.** [ApiTest.kt](../android/app/src/test/java/dev/pulse/app/ApiTest.kt).

**Исходная логика.** Транспорт передаёт код ошибки.

**Изменение.** Добавьте MockWebServer ответ 503 и проверьте отсутствие коммита снимка.

**Тест.** ApiTest.

```bash
android/gradlew :app:testDebugUnitTest --tests '*ApiTest'
```

**Ожидаемый результат.** Показывает сохранение последнего результата.

## 10. Проверить read против ACK

**Файл.** [test_api_auth.py](../backend/tests/test_api_auth.py).

**Исходная логика.** Роли разделены.

**Изменение.** Добавьте benign fixture токен чтения и ожидаемый 403 на ack.

**Тест.** TestClient.

```bash
docker compose -f infrastructure/compose.yaml --profile test run --rm tests tests/test_api_auth.py
```

**Ожидаемый результат.** Чтение не предоставляет право записи.

## 11. Проверить дубликат webhook

**Файл.** [test_incidents.py](../backend/tests/test_incidents.py).

**Исходная логика.** Пара ключей определяет один экземпляр.

**Изменение.** Добавьте повторный валидный firing тестового алерта и сравните UUID.

**Тест.** Pytest.

```bash
docker compose -f infrastructure/compose.yaml --profile test run --rm tests tests/test_incidents.py
```

**Ожидаемый результат.** Повтор не создаёт дубликат.

## 12. Проверить неполную историю

**Файл.** [test_incidents.py](../backend/tests/test_incidents.py).

**Исходная логика.** Храним ограниченный снимок.

**Изменение.** Создайте три fixture инцидента и запросите limit=2.

**Тест.** Pytest.

```bash
docker compose -f infrastructure/compose.yaml --profile test run --rm tests tests/test_incidents.py
```

**Ожидаемый результат.** Заголовок полноты должен быть false.

## 13. Проверить границу резервной копии

**Файл.** [test_sqlite_snapshot.py](../backend/tests/test_sqlite_snapshot.py).

**Исходная логика.** Снимок не перезаписывает имеющийся файл.

**Изменение.** Добавьте проверку содержимого прежнего файла после попытки копии.

**Тест.** Pytest snapshot.

```bash
docker compose -f infrastructure/compose.yaml --profile test run --rm tests tests/test_sqlite_snapshot.py
```

**Ожидаемый результат.** Подтверждает сохранность предыдущего бэкапа.

## 14. Уточнить foreground паузу

**Файл.** [PulseSettings.kt](../android/app/src/main/java/dev/pulse/app/PulseSettings.kt).

**Исходная логика.** refreshDelay вычисляет интервал и backoff.

**Изменение.** Измените локальный fixture интервал и проверьте граничный clamp.

**Тест.** JVM профиль.

```bash
android/gradlew :app:testDebugUnitTest --tests '*PersonalizationTest'
```

**Ожидаемый результат.** Замедление работает только на политике обновления.

## 15. Проверить неразрешённое evidence

**Файл.** [test_diagnostics.py](../backend/tests/test_diagnostics.py).

**Исходная логика.** Ссылка должна быть в наблюдениях текущего запроса.

**Изменение.** Добавьте безопасный неизвестный fixture ID и проверьте структурированную ошибку.

**Тест.** Pytest mock.

```bash
docker compose -f infrastructure/compose.yaml --profile test run --rm tests tests/test_diagnostics.py
```

**Ожидаемый результат.** Провайдерский текст не входит в сохранённый результат.
