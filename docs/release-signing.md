# Подпись демонстрационных APK

Стабильный идентификатор — `dev.pulse.app`. Обычный Android CI публикует `pulse-cloud-debug` для тестов. Постоянный канал `pulse-cloud-signed` использует отдельный PKCS#12, Android SDK Build Tools 34.0.0 и существующий адрес `https://153-51-182-113.sslip.io/`. Workflow запускается вручную на защищённой `main` после согласованных ревью. Pull requests не подписываются этим ключом.

## Настройка владельцем

В Settings → Environments создайте `pulse-cloud-signing`. Ограничьте deployment branch точным именем `main`, включите обязательное одобрение выпуска и защиту ветки согласно правилам проекта. Храните значения в **Environment secrets**, без репозиторных копий. Создайте ключ один раз в интерактивной Bash-сессии на доверенном компьютере, в личном каталоге вне репозитория. JDK предложит ввести пароль скрыто.

```bash
set +x
umask 077
mkdir -p "$HOME/.pulse-signing"
cd "$HOME/.pulse-signing"
keytool -genkeypair -storetype PKCS12 -keystore pulse-cloud.p12 \
  -alias pulse-cloud -keyalg RSA -keysize 4096 -validity 10000 \
  -dname 'CN=Pulse Cloud Demo'
keytool -exportcert -alias pulse-cloud -storetype PKCS12 \
  -keystore pulse-cloud.p12 -file pulse-cloud-cert.der
gh auth status
base64 < pulse-cloud.p12 | tr -d '\r\n' | gh secret set PULSE_KEYSTORE_BASE64 \
  --repo GafiTrue/Pulse --env pulse-cloud-signing
read -r -s -p 'Пароль PKCS12: ' pass
printf '\n'
printf '%s' "$pass" | gh secret set PULSE_KEYSTORE_PASSWORD \
  --repo GafiTrue/Pulse --env pulse-cloud-signing
unset pass
fingerprint=$(sha256sum pulse-cloud-cert.der | cut -d ' ' -f 1)
gh variable set PULSE_CERT_SHA256 --body "$fingerprint" \
  --repo GafiTrue/Pulse --env pulse-cloud-signing
```

## Выпуск из защищённой main

Действующая среда `pulse-cloud-signing` уже создана владельцем, с GafiTrue в Required reviewers, единственной веткой main и отключённым обходом администратора. Используйте существующий PKCS#12. Для запуска нужна действующая защита самой main. После интеграции P09 и зелёного CI запустите в Bash:

```bash
sha=$(gh api repos/GafiTrue/Pulse/branches/main --jq .commit.sha)
gh workflow run cloud-signing.yml --repo GafiTrue/Pulse --ref main -f "reviewed_sha=$sha"
gh run list --repo GafiTrue/Pulse --workflow cloud-signing.yml --limit 1
```

Проверьте, что workflow получил ожидаемый SHA, и одобрите Environment в Actions. После успешного прогона скачайте архив командой `gh run download RUN_ID --repo GafiTrue/Pulse -n pulse-cloud-signed`.

Gradle собирает без доступа к ключу. Первая неподписанная версия собирается дважды с чистого состояния, без кэша результатов Gradle, и сравнивается побайтно. Подпись выполняется в отдельном job с Environment. Его вход — артефакт этого run по ID, с проверкой контрольных сумм, SHA и номера запуска. Оба APK проверяются apksigner и aapt, после чего API 33 проверяет запуск release, локальную установку тестового токена в авиарежиме, сохранение настройки Dashboard в Room и обновление без смены даты первой установки. Штатный CI использует для такого же сценария одноразовый сертификат, который не публикуется вместе с APK.

Два последовательных versionCode вычисляются как `100000 + 2 × run_number + offset`. Новый запуск увеличивает номера, повторная попытка того же запуска сохраняет их. Для распространения используйте `pulse-cloud-1.apk` последнего принятого запуска; `pulse-cloud-0.apk` предназначен для проверки перехода. Не публикуйте повторно уже выпущенный versionCode. Публичный отпечаток, версии, SHA и SHA-256 APK находятся в артефакте. Побайтовая проверка относится к двум неподписанным сборкам одного SHA и одной версии на одном runner.

## Установка и проверка обновления

Сверьте контрольную сумму через `sha256sum -c SHA256SUMS`, а сертификат через `apksigner verify --print-certs APK`. При миграции со старой сборки с несовместимым debug-сертификатом Android потребует однократную переустановку, которая удалит локальное состояние. При совместимом сертификате и возрастающем коде устанавливайте поверх текущей версии. Для ручной проверки постоянного канала установите `pulse-cloud-0.apk`, настройте Dashboard и избранное, введите тестовые credentials в UI, загрузите метрики и установите `pulse-cloud-1.apk` без удаления. Проверьте сохранённую раскладку, избранное, доступ к API и кеш в офлайне.

## Резервная копия, восстановление, ротация

Храните две зашифрованные копии PKCS#12 у владельца вне Git и Actions, пароль отдельно в менеджере секретов. Сохраните DER и его публичный SHA-256 для сверки. При восстановлении сначала откройте резервную копию в изолированной среде и сравните DER-отпечаток, затем обновите оба Environment secret с тем же файлом и паролем. GitHub Secrets не используются как резервная копия.

Смена пароля с сохранением пары ключа и сертификата не меняет совместимость. Для смены самой пары при наличии старого ключа подготовьте отдельный согласованный выпуск с lineage через `apksigner rotate` и протестируйте матрицу API. Старые Android API поддерживают разные схемы ротации, включая ограничения ниже API 28. При утрате старого ключа рассчитывайте на миграцию с переустановкой. Действующий workflow фиксирует один сертификат и требует отдельного изменения для lineage.

[Android apksigner](https://developer.android.com/tools/apksigner) · [GitHub Actions environments](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments)
