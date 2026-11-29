# Проверки P01 — 29 ноября 2026

Windows, ветка feature/P01-android-foundation, базовый коммит f51878f. Из android запущена команда .\gradlew.bat --no-daemon clean testDebugUnitTest assembleDebug. Wrapper скачал Gradle 8.7. Сборка завершилась с кодом 1 на конфигурации :app — текущая Java 1.8.0_401 несовместима с AGP. Тесты не стартовали. JAVA_HOME и ANDROID_HOME не заданы, стандартный каталог Android SDK отсутствует, adb не найден в PATH. Экран на эмуляторе локально не проверен.
GitHub Actions для 238278e: запуск 46236008172 остановился до Gradle (sdkmanager: command not found, код 127). Добавлен шаг установки Android CLI.

GitHub Actions, ca6b4f3, Ubuntu 24.04 и Temurin 17. После исправления пути к sdkmanager команда ./gradlew --no-daemon clean testDebugUnitTest assembleDebug завершилась успешно. Проверены unit-тест и сборка debug APK из чистого checkout. Запуск приложения на устройстве остаётся пунктом ручной приёмки. [Журнал CI](https://github.com/GafiTrue/Pulse/actions/runs/46236163468).

Повторная проверка Windows, 29.11.2026. java -version показывает Oracle JRE 1.8.0_401. Get-Command javac обнаружил Temurin 25.0.2. JDK 17 в проверенных каталогах не найден. Android SDK, adb, emulator и AVD в PATH и стандартных каталогах не обнаружены. Локальный запуск APK и переходы Dashboard / Servers / Incidents не проверены. GitHub Actions публикует APK после успешных тестов и сборки под именем pulse-debug.
