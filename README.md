<img src="docs/assets/pulse-mark.svg" width="54" alt="Pulse">

# Pulse — AI-Powered Infrastructure Monitoring

Мобильный мониторинг инфраструктуры для дежурных DevOps/SRE. Pulse показывает состояние серверов, историю метрик и инциденты на Android. При пропадании сети можно открыть последний сохранённый снимок. По запросу оператора приложение собирает контекст инцидента и показывает гипотезы с проверяемыми наблюдениями.

[![Android](https://github.com/GafiTrue/Pulse/actions/workflows/android.yml/badge.svg?branch=feature%2FP10-security-reliability)](https://github.com/GafiTrue/Pulse/actions/runs/48631316865)
[![Backend](https://github.com/GafiTrue/Pulse/actions/workflows/backend.yml/badge.svg?branch=feature%2FP10-security-reliability)](https://github.com/GafiTrue/Pulse/actions/runs/48631316961)
[![Security](https://github.com/GafiTrue/Pulse/actions/workflows/security.yml/badge.svg?branch=feature%2FP10-security-reliability)](https://github.com/GafiTrue/Pulse/actions/runs/48631316932)

<img src="demo/screenshots/final/dashboard-light.png" width="205" alt="Дашборд в светлой теме"> <img src="demo/screenshots/final/dashboard-dark.png" width="205" alt="Дашборд в тёмной теме"> <img src="demo/screenshots/final/ai.png" width="205" alt="Экран AI диагностики из тестового стенда">

Скриншоты сделаны на эмуляторе из проверочного запуска P10. Диагностика в CI помечена Fixture. [Происхождение изображений](demo/screenshots/final/README.md)

## Возможности

- Дашборд с пресетами, виджетами и настройкой макета. Локальные группы серверов и избранное.
- Шесть рядов Prometheus с окнами 15 минут и 1 час. Полноэкранные графики, явные пропуски и время последней синхронизации.
- История инцидентов, фильтры, временная шкала и отдельное действие Acknowledge.
- GigaChat 3 Ultra через FastAPI, структурированные наблюдения, PDF и Markdown, локальный кеш Room.
- Русский и английский язык, светлая, тёмная и системная темы, действия доступности на графиках.

## Архитектура и стек

Android использует Kotlin, Jetpack Compose, Material 3, ViewModel, StateFlow, Room, Retrofit и OkHttp. FastAPI читает Prometheus, получает вебхуки Alertmanager и сохраняет историю в SQLite. На облачном стенде TLS завершает Caddy. [Архитектура](docs/architecture.md) · [Версии](docs/technology.md) · [Диаграммы](docs/diagrams/README.md)

## Быстрый запуск

Понадобятся Git, Docker с Compose, JDK 17 и Android SDK Platform 34 с Build Tools 34.0.0. В Linux из корня checkout выполните:

```bash
export PULSE_WEBHOOK_TOKEN="$(openssl rand -hex 32)"
export PULSE_ACK_TOKEN="$(openssl rand -hex 32)"
export PULSE_DIAGNOSTIC_TOKEN="$(openssl rand -hex 32)"
export PULSE_LLM_MODE=fixture
docker compose --env-file infrastructure/.env.example -f infrastructure/compose.yaml --profile incidents up --build --wait backend node-exporter alertmanager
curl --fail http://127.0.0.1:8000/health
cd android && ./gradlew installDebug
```

Эмулятор обращается к `10.0.2.2:8000`. Для телефона используйте [временный APK](https://github.com/GafiTrue/Pulse/actions/runs/48631316865/artifacts/16449014740) с облачным HTTPS-адресом, затем введите разрешённый токен в настройках. Для собственной сборки задайте `-PpulseBackendUrl=https://your-host.example/`. [Windows, сборка, credentials и GigaChat](docs/installation.md) · [Руководство пользователя](docs/user-guide.md)

## Проверка и безопасность

[CI и команды](docs/testing.md) · [Результаты](demo/test-summary.md) · [Матрица A01–A10](docs/acceptance.md)

Роли чтения, подтверждения, регистрации и диагностики разделены. Токены оператора и диагностики хранятся независимо с Android Keystore. На стороне LLM передаётся ограниченный структурированный контекст. Гипотезы требуют проверки оператором. [Матрица прав и аудит](docs/security.md) · [Модель угроз](docs/threat-model.md)

## Ограничения

Проект рассчитан на одну демонстрационную инсталляцию. Контейнерный Node Exporter на Docker Desktop не показывает метрики физического Windows-хоста. Диагностика Live зависит от связи и квоты. Cloud VM работает на предыдущей версии. Остаточные High-находки и проверка TSDB описаны в аудите. Подпись владельца настроена, окончательный выпуск и тег `exam-v1.0` ожидают интеграции и проверок.

## Команда и документация

Николай Саушкин и Асмар, учебный проект MAD 2026 НИУ ВШЭ. Плановые зоны ответственности Николая — P01, P02, P03, P07, P08, P10. Асмар — P04, P05, P06, P09, P11, P12. Фактические действия подтверждаются журналом, PR и результатами проверок.

[ТЗ](docs/specification.md) · [API](docs/api.md) · [ADR](docs/adr.md) · [Журнал ИИ](docs/ai-usage.md) · [История разработки](docs/development-history.md) · [Критерии MAD](docs/grading.md) · [Подпись APK](docs/release-signing.md)
