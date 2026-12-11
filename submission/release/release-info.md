# Проект описания GitHub Release exam-v1.0

**Статус.** Рабочий комплект защиты. Тег и GitHub Release не созданы. Будущий exam-v1.0 должен указывать на конкретный интегрированный SHA с зелёными проверками. Human review открытых PR и выпуск с ключом владельца ожидаются.

Pulse объединяет графики шести метрик с окнами 15m и 1h, настройку Dashboard, список целей, инциденты, структурированную диагностику GigaChat, кеш Room и экспорт PDF/Markdown на Android API 26+. Выделенная VM работает на предшествующей версии. [Ограничения](../known-limitations.md)

## Временный APK

- Имя файла pulse-cloud-debug.apk, package dev.pulse.app, versionCode 1, versionName 0.1. Адрес https://153-51-182-113.sslip.io/.
- Канал ci-debug. GitHub PR checkout 69356fa8de25691288fa734b9ec3637791e1d462, программная база head df04377391ddfa987bc36a5debef308cc57d9c90.
- SHA-256 APK 1d8e10a64b94e5f55c68e7504859a65120a9dc71d62c56cf65a5d1df5e11c77e.
- SHA-256 сертификата 31901a2e7e7d0fd5200782805cc1a08f5e2e9ea75def9033a1dd258c13166e04. Это сертификат Android Debug конкретной сборки.
- [Скачать артефакт](https://github.com/GafiTrue/Pulse/actions/runs/48631316865/artifacts/16449014740) · [Установка](../../docs/installation.md) · [Android CI](https://github.com/GafiTrue/Pulse/actions/runs/48631316865) · [Backend CI](https://github.com/GafiTrue/Pulse/actions/runs/48631316961) · [Security CI](https://github.com/GafiTrue/Pulse/actions/runs/48631316932).

## Постоянный выпуск

1. Получить человеческие ревью, слить зависимости, обновить базы дочерних PR и проверить финальный CI на защищённой main.
2. Открыть Actions → Cloud APK signing, выбрать main, подтвердить deployment в pulse-cloud-signing. [Порядок подписи](../../docs/release-signing.md)
3. Скачать выданный артефакт и проверить apksigner verify --print-certs, SHA256SUMS, package ID, рост versionCode и публичный fingerprint владельца. Проверить обновление поверх уже подписанной версии при наличии такой базы.
4. Только после проверки создать exam-v1.0 на проверенном полном SHA. Приложить постоянный APK, суммы, отпечаток, инструкции, ссылку на комплект и CI. Временный APK остаётся отдельным от постоянного канала.
