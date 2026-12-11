# Технологии Pulse

| Компонент | Версия или источник версии | Роль |
|---|---|---|
| Kotlin | 1.9.24 | Нативный Android-код |
| Gradle / AGP / JDK | wrapper 8.7 / AGP 8.5.2 / JDK 17 | Сборка и тесты |
| Android SDK | min 26, target/compile 34, Build Tools 34.0.0 в CI | APK и совместимость. Эмуляторы API 33/35 |
| Compose / Material 3 | BOM 2024.06.00, Compose Compiler 1.5.14, Material 3 1.2.1 из BOM | Декларативный UI и компоненты |
| ViewModel / AndroidX Lifecycle | ветка 2.8.2 в Gradle | Экранное состояние и работа с lifecycle |
| StateFlow / Coroutines | Kotlinx Coroutines, тесты закреплены на 1.8.1. Разрешённый runtime указан в CI dependency report | Реактивное состояние, отмена и синхронизация |
| Retrofit / OkHttp | 2.11.0 / 4.12.0 | Типизированный HTTP-транспорт, TLS и таймауты |
| Kotlinx Serialization / Room | 1.6.3 / 2.6.1 | DTO и постоянные Android-снимки |
| Android Keystore | API Android, отдельной версии зависимости нет | Ключ AES для шифрования токенов |
| Python | 3.12.16, Debian Trixie slim, digest зафиксирован | Среда backend |
| FastAPI / Starlette / Pydantic | 0.166.0 / 1.6.0 / 2.11.4 | HTTP API, ASGI и валидация |
| Uvicorn / HTTPX | 0.34.2 / 0.28.1 | ASGI-сервер и upstream HTTP |
| SQLite | Python stdlib sqlite3. Trivy фиксирует libsqlite3-0 3.46.1-7+deb13u2 в образе P10. На Android движок зависит от ОС | Реестр, инциденты, результаты и бюджет |
| Prometheus / Node Exporter / Alertmanager | 3.16.0 / 1.13.1 / 0.35.1, Compose digests | Ряды, сбор и доставка алертов |
| GigaChat | GigaChat-3-Ultra, API v1, OAuth API v2 | Структурированный выбор гипотез |
| Docker Compose | Compose Specification, локально проверен CLI v5.1.4 | Воспроизводимый стек и тома |
| Caddy | 2.11.9 в аудите CI. Версия хостового пакета VM подлежит проверке | HTTPS и allowlist маршрутов |
| GitHub Actions | Внешние actions закреплены полными SHA в workflows | Сборки, регрессии, signing и артефакты |
| Gitleaks / Trivy / pip-audit | 8.28.0 / 0.76.2 / 2.9.0 | Аудит секретов, образов и Python-зависимостей |

[Gradle](../android/app/build.gradle.kts) · [Python requirements](../backend/requirements.txt) · [Dockerfile](../backend/Dockerfile) · [Compose](../infrastructure/compose.yaml) · [Security workflow](../.github/workflows/security.yml)
