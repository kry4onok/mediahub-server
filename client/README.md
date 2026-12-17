# MediaHub Client

Клиент MediaHub на Kotlin Multiplatform и Compose Multiplatform: Android и iOS. Общие экраны и состояния находятся в `shared/src/commonMain`, платформенные HTTP engines, Keystore/Keychain и запуск — в `androidMain`/`iosMain` и тонких native host-проектах.

Backend: [mediahub-server](https://github.com/kry4onok/mediahub-server). В серверном репозитории этот проект подключается как Git submodule `client/`: Git фиксирует конкретный коммит совместимого клиента. Клиент собирается самостоятельным Gradle build и не включает исходники сервера.

## Подготовка

Требуются JDK 21, Android SDK (platform 37.1, build-tools 36.0.0) и, на macOS, Xcode с iOS Simulator. Версии Kotlin, Compose, AGP и библиотек закреплены в `gradle/libs.versions.toml`, Gradle wrapper проверяет SHA-256 дистрибутива.

1. В checkout backend запустить `server/scripts/dev-up.sh` и дождаться готовности сервисов.
2. Затем запускать один мобильный симулятор. На машине с 8 GB RAM холодные сборки и подготовку симуляторов выполнять последовательно.
3. Для Android указать SDK в игнорируемом `local.properties`: `sdk.dir=/absolute/path/to/Android/sdk`.

Адреса Debug по умолчанию: Android Emulator — `http://10.0.2.2:8080`, iOS Simulator — `http://localhost:8080`. Адрес меняется в приложении. Release принимает HTTPS. Android 17 требует разрешения локальной сети; iOS Debug допускает локальный HTTP. Токен хранится в Keystore/Keychain по origin; пароль существует только в памяти формы.

## Сборка

Из корня этого репозитория:

```sh
./gradlew ktlintCheck :shared:testAndroidHostTest :androidApp:assembleDebug
```

APK: `androidApp/build/outputs/apk/debug/androidApp-debug.apk`.

На macOS:

```sh
xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
  -sdk iphonesimulator -configuration Debug \
  -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath build/ios ARCHS=arm64 ONLY_ACTIVE_ARCH=YES \
  CODE_SIGN_IDENTITY=- CODE_SIGNING_REQUIRED=NO build
```

Xcode сам вызывает Gradle для общего framework. Simulator использует ad hoc signing с entitlements для Keychain; платный аккаунт Apple не требуется. Для физического iPhone нужно выбрать собственную signing team в Xcode.

## Сценарии и проверка

[USE_CASES.md](USE_CASES.md) описывает вход, регистрацию, поиск, медиатеку, прогресс и оценку, конфликт версий, удаление, профиль и восстановление после сетевой ошибки. [Условие лабораторной](docs/lab-4/assignment.md). Настоящие снимки экранов хранятся в `screens/`.

Сейчас завершены сборки Android APK и iOS `.app`, проверка стиля и 33 общих/host-теста. Полные сценарии с реальным API, демонстрация сбоя и комплект скриншотов ещё проверяются; итоговые результаты будут добавлены после фактического выполнения.

Каталог для демонстрации заполняется реальными REST-запросами:

```sh
python3 scripts/seed-demo.py --email lab4.demo@example.test
```

Скрипт запросит пароль без отображения ввода. Он не печатает и не сохраняет пароль/токен, не перезаписывает существующие произведения. Шесть исходных записей и ссылки на источники — в `tools/demo-catalog.json`; внешние рейтинги не выдумываются. Для автоматического локального запуска можно указать имя переменной окружения через `--password-env`.
