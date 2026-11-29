# Проверки P01 — 29 ноября 2026

Windows, ветка feature/P01-android-foundation, базовый коммит f51878f. Из android запущена команда .\gradlew.bat --no-daemon clean testDebugUnitTest assembleDebug. Wrapper скачал Gradle 8.7. Сборка завершилась с кодом 1 на конфигурации :app — текущая Java 1.8.0_401 несовместима с AGP. Тесты не стартовали. JAVA_HOME и ANDROID_HOME не заданы, стандартный каталог Android SDK отсутствует, adb не найден в PATH. Экран на эмуляторе локально не проверен.
GitHub Actions для 238278e: запуск 46236008172 остановился до Gradle (sdkmanager: command not found, код 127). Добавлен шаг установки Android CLI.
