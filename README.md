# Pulse — AI-Powered Infrastructure Monitoring

Учебный проект MAD 2026, НИУ ВШЭ. Команда: Николай Саушкин и Асмар. Предварительное распределение задач: Николай — P01, P02, P03, P07, P08, P10. Асмар — P04, P05, P06, P09, P11, P12. Фактически выполненную работу фиксируем отдельно в коммитах, PR и отчётах о проверках.

Pulse — нативное Android-приложение для DevOps/SRE: просмотр состояния серверов, метрик и инцидентов, контекстная ИИ-диагностика и кеширование данных.

**Статус:** P01 — Android-приложение с навигацией Dashboard / Servers / Incidents. Экраны показывают состояние до подключения мониторинга.

## Основной сценарий
Инженер открывает список серверов, выбирает проблемный сервер, изучает метрики и инцидент, запрашивает ИИ-анализ и получает гипотезы с проверяемыми рекомендациями. При потере сети отображаются последние сохранённые данные с отметкой времени.

## Планируемая среда
Android (Kotlin, Jetpack Compose), JDK 17, minSdk 26 (предварительно), FastAPI, Prometheus, Node Exporter, Alertmanager, PostgreSQL, Docker Compose. Точные версии и проверенный образ эмулятора фиксируются при первом работающем запуске.

## Запуск и тестирование
Для P01 установите JDK 17, Android SDK Platform 34 и Build Tools 34.0.0. Укажите JAVA_HOME и ANDROID_HOME. Используются Gradle 8.7, AGP 8.5.2, Kotlin 1.9.24, Compose Compiler 1.5.14 и Compose BOM 2024.06.00.

Из каталога android выполните ./gradlew clean testDebugUnitTest assembleDebug (Windows — .\gradlew.bat clean testDebugUnitTest assembleDebug). APK появится в app/build/outputs/apk/debug/app-debug.apk. Для запуска на подключённом устройстве API 26+ выполните задачу installDebug и откройте Pulse.

## Документация
- [Техническое задание](docs/specification.md)
- [Архитектура](docs/architecture.md)
- [Приёмка](docs/acceptance.md)
- [Критерии экзамена](docs/grading.md)
- [Безопасность](docs/security.md)
- [Использование ИИ](docs/ai-usage.md)
- [План задач](docs/backlog.md)
- [Результаты тестов](demo/test-summary.md)

## Ограничения
Только Android; одна демонстрационная инсталляция; без управления реальными серверами, обучения и симулятора в приложении. Внешний LLM необязателен для воспроизводимого демо: предусмотрен явно маркированный fixture-режим. Финальная версия будет отмечена тегом `exam-v1.0` после проверок и предоставления доступа преподавателю.

## Мониторинг P03

В каталоге infrastructure запустите `docker compose --env-file .env.example up --build --wait backend node-exporter`. Список серверов доступен по http://127.0.0.1:8000/v1/servers. История появляется после первых сборов и вычисления правил. Для остановки используйте `docker compose down`; история остаётся в томе prometheus-data.

На Docker Desktop под Windows demo-node наблюдает Linux-среду Docker: CPU, память и время загрузки зависят от Linux VM, сеть и файловые системы ограничены пространствами имён контейнера. Эти показатели нельзя интерпретировать как загрузку физического Windows-хоста. [Метрики и агрегация](docs/architecture.md) · [API](backend/README.md).
