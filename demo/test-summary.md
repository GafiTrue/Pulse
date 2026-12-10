# Проверки P01 — 29 ноября 2026

Windows, ветка feature/P01-android-foundation, базовый коммит f51878f. Из android запущена команда .\gradlew.bat --no-daemon clean testDebugUnitTest assembleDebug. Wrapper скачал Gradle 8.7. Сборка завершилась с кодом 1 на конфигурации :app — текущая Java 1.8.0_401 несовместима с AGP. Тесты не стартовали. JAVA_HOME и ANDROID_HOME не заданы, стандартный каталог Android SDK отсутствует, adb не найден в PATH. Экран на эмуляторе локально не проверен.
GitHub Actions для 238278e: запуск 46236008172 остановился до Gradle (sdkmanager: command not found, код 127). Добавлен шаг установки Android CLI.

GitHub Actions, ca6b4f3, Ubuntu 24.04 и Temurin 17. После исправления пути к sdkmanager команда ./gradlew --no-daemon clean testDebugUnitTest assembleDebug завершилась успешно. Проверены unit-тест и сборка debug APK из чистого checkout. Запуск приложения на устройстве остаётся пунктом ручной приёмки. [Журнал CI](https://github.com/GafiTrue/Pulse/actions/runs/46236163468).

Повторная проверка Windows, 29.11.2026. java -version показывает Oracle JRE 1.8.0_401. Get-Command javac обнаружил Temurin 25.0.2. JDK 17 в проверенных каталогах не найден. Android SDK, adb, emulator и AVD в PATH и стандартных каталогах не обнаружены. Локальный запуск APK и переходы Dashboard / Servers / Incidents не проверены. GitHub Actions публикует APK после успешных тестов и сборки под именем pulse-debug.

## P02 — 29.11.2026

Windows, Docker Engine 29.5.3. Проверка compose config прошла. Команда docker compose -p pulse-p02-check -f infrastructure/compose.yaml --env-file infrastructure/.env.example up --build --wait собрала образ и дождалась healthy. Запрос с Windows к http://127.0.0.1:8000/health вернул status=ok. Команда python на хосте оказалась псевдонимом WindowsApps, поэтому два HTTP-теста из backend/tests/test_contract.py выполнены интерпретатором Python 3.12 контейнера через docker exec. Оба прошли: ответ сервиса и схема ответа в /openapi.json. Стенд остановлен через compose down.
## P02 после ревью — 29.11.2026

Windows, Linux-контейнеры Docker, Python 3.12.10 и Pytest 8.3.5. Из infrastructure выполнены docker compose -p pulse-p02-check --profile test build --no-cache и docker compose -p pulse-p02-check --env-file .env.example up --wait backend. Оба образа собрались, healthcheck прошёл. Запрос с хоста на /health вернул ok. Команда docker compose -p pulse-p02-check --profile test run --rm tests: 19 passed, одно предупреждение Starlette об устаревшем псевдониме AnyIO в TestClient. Две исходные проверки обращались к работающему сервису по HTTP; дополнительные тесты проверяли модели, схему OpenAPI и обработку запросов. После проверки выполнен compose down.
## P03 — 29.11.2026

Docker Desktop, Linux-контейнеры, Prometheus 3.5.0, Node Exporter 1.9.1. Из infrastructure: promtool check config /etc/prometheus/prometheus.yml проверил конфигурацию и 10 правил; promtool test rules /etc/prometheus/rules-test.yml успешно проверил границы и for четырёх алертов. Проверки выполнены утилитой из образа Prometheus.

docker compose -p pulse-p03 up --build --wait backend node-exporter: три healthy-сервиса. docker compose -p pulse-p03 --profile test run --build --rm tests: 24 passed, 1 предупреждение Starlette TestClient. Интеграционный тест прочитал шесть реальных рядов для 15m и проверил 121 точку на ряд для 1h. В новой базе часть интервала закономерно пустая.

Пример через API в 17:04:00 UTC: CPU 40.31%, RAM 31.31%, наиболее заполненная ФС 7.93%, сеть 804.04 bytes/s, uptime 1097.98 seconds, availability 1. После docker compose -p pulse-p03 stop node-exporter список серверов вернул down. Затем выполнен compose down. Снимок относится к Linux-среде Docker Desktop.

## P03 после ревью 6104284213 — 29.11.2026

В Docker выполнены promtool check config /etc/prometheus/prometheus.yml (10 правил) и promtool test rules /etc/prometheus/rules-test.yml (SUCCESS). Проверены пороги, выдержка, severity, аннотации и снятие ресурсных алертов при потере цели. После docker compose -p pulse-review up --build --wait backend node-exporter команда docker compose -p pulse-review --profile test run --build --rm tests дала 37 passed за 10.55 с. Осталось одно предупреждение Starlette TestClient об AnyIO. Включены реальные шесть рядов, отрицательные тесты вложенных vector/matrix, значения 0/100, разрывы сетки при down и проверка одного range-запроса на окно.

## P04 — Android UI

На GitHub Actions с JDK 17 выполнены clean testDebugUnitTest assembleDebug. APK установлен на эмулятор Android API 30. Проверены Dashboard, переключение тем, перезапуск, Servers → worker-03 с отсутствующими измерениями, Incidents и AI с сообщениями о недоступности. Данные демонстрационные. Первоначальный поиск карточки через UI Automator и одна конфигурация слишком узкого дисплея потребовали исправления сценария. Успешный прогон с дисплеем 640×1280, 240 dpi: [Android CI](https://github.com/GafiTrue/Pulse/actions/runs/46300072043). [Светлая тема](screenshots/p04/light.png) · [Тёмная тема](screenshots/p04/dark.png). Снимки сделаны на английском языке. Отдельная проверка TalkBack, русской локали на устройстве и физического телефона не проводилась.

## P04 после ревью 6104511258

Коммит 8e99690: clean testDebugUnitTest assembleDebug и установка APK на эмулятор Android API 33. Пройдены тесты ViewModel для Loading, Error, Empty, Offline, повторного чтения при Retry, поиска с фильтром, регистрации и смены окна графика. UI Automator проверил английский поиск и переход к недоступному worker-03; после переключения локали на ru-RU проверены Dashboard в обеих темах, регистрация demo-cache и переход к его сведениям без измерений. В первом прогоне селектор нажал текст в поле поиска вместо строки; исправление подтверждено повторным запуском. [Android CI](https://github.com/GafiTrue/Pulse/actions/runs/46304498517).

[RU светлая](screenshots/p04/ru-light.png) · [RU тёмная](screenshots/p04/ru-dark.png) · [EN светлая](screenshots/p04/light.png) · [EN тёмная](screenshots/p04/dark.png). Проверено на эмуляторе 640×1280, 240 dpi. Вкладки используют группу выбора, роль Tab и признак selected. Ручная проверка озвучивания TalkBack на физическом устройстве остаётся открытой.

## P05 — Retrofit, Room и офлайн-приёмка

На GitHub Actions, коммит 185c23b: clean testDebugUnitTest assembleDebug успешно. JVM-тесты проверили DTO (null и ноль), некорректный ответ, HTTP 503 с request_id, таймаут, восстановление ViewModel, фильтрацию и отмену при смене окна. connectedDebugAndroidTest на API 33 выполнил один тест: реальный файловый Room, успешная запись репозитория, ошибка при следующем запросе, сверка прежних данных и повторное открытие файла.

Запущен настоящий Docker Compose. После установки APK эмулятор прочитал demo-node через 10.0.2.2 → FastAPI → Prometheus → Node Exporter. На первом снимке CPU 65%, RAM 26%, Disk 44%, сеть 900.5 B/s, uptime 313 s. После остановки экспортера обновление показало Unavailable. При остановке backend появились Offline и Stale data. После am force-stop и перезапуска сценарий сверил имя цели и прежний Last updated с последней успешной синхронизацией. После восстановления обоих контейнеров Refresh вернул Online, более новую отметку времени и Available. Неполная история на графике соответствует времени работы свежего стенда. У снимка Offline время позднее снимка Online: между ними приложение успешно записало переход цели в DOWN.

[Журнал CI](https://github.com/GafiTrue/Pulse/actions/runs/46306494757) · [Online](screenshots/p05/online.png) · [Offline после перезапуска](screenshots/p05/offline.png). Разрыв связи с backend проверен на эмуляторе; отсутствие активной сети — в тесте ViewModel. Для сквозного сценария использовалась кнопка Refresh. Отдельный ручной прогон жеста и физического телефона не выполнялся.

## P05 после ревью 6104707563

Проверенный коммит 589bc22. На JDK 17 прошли testDebugUnitTest и assembleDebug. Проверены задержка выдачи Room после commit, смена окна с разными снимками, ошибка наблюдения и повторная подписка, отмена регистрации с повтором, HTTP 404 и переход Pending → Success после ответа. Тест преобразования проверил все шесть значений Double для одной временной метки, включая null, дробь и 0. Первый запуск тестов ViewModel завершился ошибкой; после явной отмены scope перед восстановлением Main повторный прогон прошёл.

connectedDebugAndroidTest на API 33: шесть целей, измеренный максимум трёх одновременных вызовов. При отказе одной цели или коротком общем дедлайне сохранён последним весь предыдущий снимок, включая метку commit. Повторное открытие файла Room подтвердило сохранение данных.

В живом сценарии эмулятор получил demo-node, увидел DOWN, пережил остановку backend и перезапуск процесса. После восстановления Compose жест вниз на Dashboard обновил метку Last Updated и вернул Online/UP. Затем проверены детали сервера, вкладки Incidents и AI, перезапуск с ru-RU и русский Dashboard. Ручное прослушивание TalkBack и проверка на физическом телефоне остаются открытыми. [Журнал CI](https://github.com/GafiTrue/Pulse/actions/runs/46308822610).

## P06 — 30.11.2026

На коммите a22c07e прошли clean testDebugUnitTest assembleDebug, инструментальный тест Room и сценарий Android API 33 с FastAPI, Prometheus и Node Exporter. JVM-тесты проверили статистику по доступным Double, 0/100%, дроби, пустой и одиночный ряд, разрыв сетки, выбор по времени, десятичные единицы сети, uptime и покрытие обоих окон.

На установленном APK проверены все шесть метрик demo-node, выбор точки жестом, переключение 15m → 1h → 15m и обе темы. Первый прогон выявил сброс выбранной метрики при смене окна. После исправления выбор Availability сохранился при получении нового снимка. На часовом снимке стенд накопил 5 известных замеров из 121; все пять были UP. После остановки backend и перезапуска процесса детали и подсказка работали по истории Room. Прошли также восстановление через Pull-to-Refresh, проверка состояния экспортера, навигация и запуск Dashboard в ru-RU. Ручная проверка TalkBack, физического телефона и ревью второго участника остаются открытыми.

[Android CI](https://github.com/GafiTrue/Pulse/actions/runs/46363960725) · [Светлая тема](screenshots/p06/metrics-light.png) · [Тёмная тема](screenshots/p06/metrics-dark.png) · [Offline](screenshots/p06/metrics-offline.png).

## P06 после ревью 6109554153 — 30.11.2026

Тесты JVM проверяют перемещение по пустым позициям, обе границы, шкалу длительности, локализованные единицы, последнее доступное измерение, границы 15m и 1h, некорректные и повторные временные метки, а также долю UP и покрытие. Backend отдельно проверяет, что переданная правая граница совпадает с последней позицией всех шести рядов.

Сценарий API 33 сравнивает выбранную точку Availability и время синхронизации на экране с записью из базы Room установленного приложения. Проверяются оба интервала, сохранение активной метрики при смене окна и совпадение кешированной истории до отключения backend и после перезапуска. Журналы актуальных запусков привязаны к SHA в PR #18.

## P07 — 01.12.2026

Локально в Docker Engine 29.5.3 запущены backend, Prometheus, Node Exporter и Alertmanager v0.31.1 в проекте pulse-p07. amtool check-config, promtool check config (10 правил) и promtool test rules успешны. docker compose -p pulse-p07 --profile test --profile incidents run --build --rm tests: 39 passed; одно предупреждение Starlette TestClient об устаревшем API AnyIO.

Реальная проверка backend: остановка node-exporter, получение critical TargetDown, защищённый POST ack, restart backend, проверка сохранённого ack, восстановление node-exporter. В API остался один инцидент с тем же ID, статусом resolved и сохранённым подтверждением. Проверка выполнена локально. Для облачной установки и отката см. docs/p07-cloud.md. Yandex Cloud в рамках этой задачи не обновлялся.

Для кода c3b49b3 [Backend CI](https://github.com/GafiTrue/Pulse/actions/runs/46589578593) повторил 39 тестов и живой сценарий TargetDown с перезапуском backend. [Android CI](https://github.com/GafiTrue/Pulse/actions/runs/46589578310) выполнил testDebugUnitTest, assembleDebug, два инструментальных теста Room и сценарий на API 33. Эмулятор получил critical TargetDown от реального стенда, подтвердил его через UI, сохранил запись после остановки backend и перезапуска приложения, затем показал тот же ID как resolved после восстановления экспортера. Пройдены прежние проверки P05/P06 с шагами offline, Pull-to-Refresh и выбором временного окна.

Первый запуск Android выявил ошибку привязки onRefresh, второй остановился на неоднозначном селекторе Acknowledge. После исправлений повторный запуск прошёл. В логах эмулятора остались предупреждения графического драйвера. Ручная приёмка P07 на телефоне и облачный E2E не проводились.

[Active](screenshots/p07/p07-active.png) · [Details](screenshots/p07/p07-details.png) · [Acknowledged](screenshots/p07/p07-acknowledged.png) · [Offline](screenshots/p07/p07-offline.png) · [Resolved](screenshots/p07/p07-resolved.png) · [Cloud debug APK](https://github.com/GafiTrue/Pulse/actions/runs/46589578310/artifacts/15459217255).

### P07 после технического ревью — 01.12.2026

На отдельном локальном Compose-стенде Pulse передал токены через защищённый временный env-файл и проверил конфигурацию Caddy 2.11.9. Через TLS localhost /health, /v1/servers, метрики demo-node и /v1/incidents вернули 401 без токена и 200 с токеном чтения. Регистрация с токеном чтения вернула 403. Внешний POST webhook и внутренний health через Caddy вернули 404. Секреты в журнал не выводились. Локальный TLS использовал тестовый сертификат Caddy. Операции на VM не выполнялись.

В CI сценарий использует тот же реальный Docker Compose и эмулятор API 33. Тесты охватывают роли, лимит истории и заголовок полноты, передачу токена Retrofit, ошибку 503, сохранение времени и метаданных в Room и повторное открытие Android Keystore. Ссылки зелёных запусков для принятого SHA фиксируются в PR #20.

## P08

Локальный Docker Compose проекта pulse-p08 поднял FastAPI, Alertmanager, Prometheus и Node Exporter. Проверено, что runtime UID 65534 читает /app/app/main.py. Команда docker compose -p pulse-p08 --profile test run --build --rm tests прошла 49 тестов с одним прежним предупреждением Starlette/AnyIO. Тесты P08 покрыли историческое окно resolved, null и ноль, исключение недоверенных аннотаций, токен, сохранение и повторный запуск, отсутствующий ключ, timeout, 429, 503, повреждённый JSON и ошибку схемы. Серверный live-запрос не выполнялся из-за отсутствия API-ключа. Ссылки на проверку Android и итоговый backend SHA фиксируются в PR #21.

### P08 после технического ревью — 01.12.2026

Локально проверены синтаксис трёх блоков VM через bash -n, Caddyfile.p08 через Caddy 2.11.9 и разрешённая конфигурация Compose. При значении PULSE_REQUIRE_AUTH=0 в окружении конфигурация cloud сохраняет 1. Через локальный TLS с отдельным CA подтверждены 401 без токена, 200 с токеном чтения для health и метрик, 403 для регистрации и диагностики при недостаточных правах, 404 для обоих внутренних маршрутов. Проверено наличие Compose Secret у Alertmanager без вывода его значения. Изменения на облачную VM не применялись.

Полный локальный Compose-прогон с Node Exporter и межпроцессной проверкой суточного лимита дал 56 passed (один прежний DeprecationWarning Starlette/AnyIO). Новые тесты backend проверяют HTTP-пайплайн с mock OpenAI-compatible API, недопустимые гипотезы, выдуманный evidence ID, параллельный запрос, минутный и скользящий суточный лимиты, отсутствие вызова провайдера при отказе авторизации, таймаут и сохранение результата. Android проверяет отдельный таймаут POST диагностики, независимость токенов Keystore, сохранение Room при таймауте и сценарий анализа с Acknowledge. Актуальные результаты запусков и файлы публикуются в PR #21. Live-провайдер не вызывался.

### P08 — GigaChat, 04.12.2026

В Docker Desktop 29.5.3 в проекте pulse-p08-giga с Node Exporter и Prometheus выполнено docker compose -p pulse-p08-giga --profile test run --build --rm tests. Результат: 66 passed, одно прежнее предупреждение Starlette/AnyIO. В тестах GigaChat через HTTP mock проверены форма OAuth, уникальные RqUID, кэш и единое обновление под конкурентной нагрузкой, оба формата expires_at, ошибки доступа, общий дедлайн и строгая проверка ответа и evidence. Выполнены регрессионные тесты OpenAI-compatible API и реальные запросы метрик к локальному Prometheus.

CA НУЦ скачаны по HTTPS. OpenSSL подтвердил цепочку. В Docker оба рукопожатия прошли с TLS 1.3 и проверкой имени хоста. Compose overlay сохранил обязательную авторизацию при PULSE_REQUIRE_AUTH=0 в окружении. Три команды Bash проверены через bash -n. Запросы OAuth с реальным ключом и генерация GigaChat не выполнялись. Облачная VM не обновлялась. Актуальные ссылки CI указаны в PR #21.

### P08.5 — 04.12.2026

Базовый SHA P08 1aea7d082e0dfb2b3fb0b0035bab67fd531593ef имел зелёные Android и Backend CI. Владелец подтвердил, что живая диагностика GigaChat была продемонстрирована на физическом Android-устройстве. Подтверждения отдельных действий или скриншотов ручной проверки P08.5 пока нет.

В первом Android CI для UX01–UX04 сборка и модульные тесты прошли. Сценарий эмулятора прервался на проверке целочисленного процента. Проверка обновлена для дробных значений новых виджетов. Для полной реализации Android CI запускает модульные и инструментальные тесты, сценарий с живыми метриками и fixture-диагностикой на API 33 и инструментальные тесты API 35. Фактические результаты и артефакты итогового SHA указаны в PR #23.

### Повторная проверка P08.5 после технического ревью

В регрессию вошли раздельные снимки 15m и 1h без изменения Dashboard, сброс credentials и временных отчётов, архивная диагностика вне текущей выборки, запись и открытие PDF и Markdown с диска. Тест PDF проверяет рендеринг нескольких страниц с длинными строками и кириллицей. На API 35 проверка открытия файлов выполняется при отключённых Wi-Fi и мобильных данных и включает извлечение первой и последней русской строки. Фактические результаты Android API 33/35, Backend CI и скриншоты приведены в PR #23. TalkBack и визуальная проверка тематической иконки требуют подготовленного эмулятора или физического устройства.

### P08.6 — визуальный этап Dashboard

Android CI запускает Dashboard с Prometheus и Node Exporter на API 33. Сценарий меняет тему и вводит токены через Settings. Журналы запуска и два снимка связываются с SHA в PR. Решение о визуальной приёмке принимает владелец.

### P08.6 — доработка Dashboard (06.12.2026)

Добавлены проверки чтения прежней и пользовательской раскладок Room и классификации состояния при неполных инцидентах. Сценарий API 33 фиксирует обе темы на одном стенде, Default, пользовательский макет, предпросмотр редактора, аварийное и офлайн-состояния и крупный русский шрифт. Фактические запуски и артефакты привязаны к SHA в PR #25.

### P08.6 — все основные экраны

Сценарий сравнивает светлую и тёмную темы на Dashboard, Servers, деталях сервера, полноэкранном графике, Incidents, деталях инцидента, AI, Settings и предпросмотре отчёта. Прогоны и артефакты по SHA фиксируются в PR #25.

### P08.6 — финальная полировка

Сценарий Android API 33 проверяет компактную панель серверов, управление группами и наличие структурированного заголовка в предпросмотре отчёта. Результаты полного прогона, обновлённые снимки и облачный APK публикуются в PR #25.

### P08.6 — ручная приёмка 10.12.2026

Владелец подтвердил все 12 проверок на физическом Android для SHA 70b96141b4295d04c1b792174104a0f961fd2d2f: установка и иконка, обе темы, Dashboard, жест переноса, Servers/группы/избранное, полноэкранные графики, реальный TargetDown, живая диагностика GigaChat, PDF/Markdown, офлайн, TalkBack, выход и повторный вход. См. PR #25. Приёмка владельца не заменяет ревью второго участника. Зафиксированы Feature Freeze и Design Freeze.

### P09 — автоматизированные проверки

Матрица и команды приведены в docs/testing.md. Отчёты JUnit, покрытие, измерения тестовой среды и APK привязаны к SHA в PR P09. Постоянный сертификат и выпуск ожидают защищённой среды владельца и согласованной main.
