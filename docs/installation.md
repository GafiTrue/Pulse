# Установка Pulse

Git, Docker с Compose v2+, JDK 17, Android SDK Platform 34, Build Tools 34.0.0, Platform Tools. На Windows запустите Docker Desktop в режиме Linux containers, на Linux — Docker Engine. Проверьте JAVA_HOME, ANDROID_HOME и docker compose version.

```text
git clone https://github.com/GafiTrue/Pulse.git
cd Pulse
git checkout df04377391ddfa987bc36a5debef308cc57d9c90
```

Это программная база P10. Для окончательной сдачи используется интегрированный и проверенный SHA.

### Linux

```bash
export PULSE_WEBHOOK_TOKEN="$(openssl rand -hex 32)"
export PULSE_ACK_TOKEN="$(openssl rand -hex 32)"
export PULSE_DIAGNOSTIC_TOKEN="$(openssl rand -hex 32)"
export PULSE_LLM_MODE=fixture
docker compose --env-file infrastructure/.env.example -f infrastructure/compose.yaml --profile incidents up --build --wait backend node-exporter alertmanager
curl --fail http://127.0.0.1:8000/health
```

### Windows PowerShell 7

```powershell
$env:PULSE_WEBHOOK_TOKEN=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:PULSE_ACK_TOKEN=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:PULSE_DIAGNOSTIC_TOKEN=[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
$env:PULSE_LLM_MODE='fixture'
docker compose --env-file infrastructure/.env.example -f infrastructure/compose.yaml --profile incidents up --build --wait backend node-exporter alertmanager
Invoke-RestMethod http://127.0.0.1:8000/health
```

Операторский и диагностический токены вводятся в разные поля приложения. Webhook-токен доступен только сервисам. Локальный общий auth отключён по умолчанию. Для внешнего стенда обязательны TLS, PULSE_REQUIRE_AUTH=1 и отдельные роли. На Windows метрики экспортера относятся к Linux-среде Docker.

## Эмулятор и телефон

Создайте AVD API 33/35. Из android выполните ./gradlew clean testDebugUnitTest assembleDebug installDebug. На Windows используйте .\gradlew.bat. APK лежит в android/app/build/outputs/apk/debug/app-debug.apk. Debug использует http://10.0.2.2:8000/. Дождитесь scrape.

На физическом Android API 26+ используйте [Cloud Debug APK](https://github.com/GafiTrue/Pulse/actions/runs/48631316865/artifacts/16449014740), сравните контрольную сумму и установите его системным установщиком. HTTPS-адрес уже задан, токены передаёт владелец отдельно. При несовпадении подписи обновление поверх текущей установки невозможно. Удаление приложения стирает данные. [Подпись](release-signing.md)

## Live и остановка

Fixture работает без ключа. Для Live владелец на backend устанавливает PULSE_LLM_MODE=live, PULSE_LLM_PROVIDER=gigachat, Authorization Key, scope GIGACHAT_API_PERS и CA НУЦ. TLS остаётся обязательным. [Подключение GigaChat](p08-cloud.md)

Остановка из корня: docker compose --env-file infrastructure/.env.example -f infrastructure/compose.yaml --profile incidents down. Тома сохраняются. [Проверки](testing.md)
