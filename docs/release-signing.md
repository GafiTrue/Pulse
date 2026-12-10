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

После попадания workflow в согласованную `main`: `gh workflow run cloud-signing.yml --repo GafiTrue/Pulse --ref main`. Повторный запуск того же run выдаёт те же номера. Пара последовательных номеров вычисляется как `100000 + 2 × run_number + offset`. Для реального распространения используйте `pulse-cloud-1.apk` последнего принятого run; `pulse-cloud-0.apk` предназначен для теста перехода. Workflow проверяет оба сертификата и устанавливает вторую сборку поверх первой на API 33. Публичный отпечаток и SHA-256 APK входят в архив.

## Установка и проверка обновления

Сверьте контрольную сумму через `sha256sum -c SHA256SUMS`, а сертификат через `apksigner verify --print-certs APK`. При миграции со старой сборки с несовместимым debug-сертификатом Android потребует однократную переустановку, которая удалит локальное состояние. При совместимом сертификате и возрастающем коде устанавливайте поверх текущей версии. Для ручной проверки постоянного канала установите `pulse-cloud-0.apk`, настройте Dashboard и избранное, введите тестовые credentials в UI, загрузите метрики и установите `pulse-cloud-1.apk` без удаления. Проверьте сохранённую раскладку, избранное, доступ к API и кеш в офлайне.

## Резервная копия, восстановление, ротация

Храните две зашифрованные копии PKCS#12 у владельца вне Git и Actions, пароль отдельно в менеджере секретов. Сохраните DER и его публичный SHA-256 для сверки. При восстановлении сначала откройте резервную копию в изолированной среде и сравните DER-отпечаток, затем обновите оба Environment secret с тем же файлом и паролем. GitHub Secrets не используются как резервная копия.

Смена пароля с сохранением пары ключа и сертификата не меняет совместимость. Для смены самой пары при наличии старого ключа подготовьте отдельный согласованный выпуск с lineage через `apksigner rotate` и протестируйте матрицу API. Старые Android API поддерживают разные схемы ротации, включая ограничения ниже API 28. При утрате старого ключа рассчитывайте на миграцию с переустановкой. Действующий workflow фиксирует один сертификат и требует отдельного изменения для lineage.

[Android apksigner](https://developer.android.com/tools/apksigner) · [GitHub Actions environments](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments)
