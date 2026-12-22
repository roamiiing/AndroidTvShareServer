# AndroidTvShareServer

Приложение для Android TV принимает по TCP одну строку JSON на соединение и просит Android открыть её через Intent. Пакет `ru.roamiiing.atsserver`. Единственный модуль — `app`. Android Studio не нужна.

## Где искать код

Kotlin лежит в `app/src/main/java/ru/roamiiing/atsserver/`.

- `MainActivity.kt` показывает `res/layout/activity_main.xml` и запускает службу в `onStart`.
- `MessageReceiverService.kt` слушает порт 8888, разбирает сообщение и вызывает `startActivity`. Тег журнала — `ATSMessageReceiverService`. Проверки отправителя нет. Для теста используй эмулятор, не публикуй порт в сеть.
- `IntentDto.kt` задаёт поля `action`, `data`, `pkg`. Все необязательны. По умолчанию действие — `android.intent.action.VIEW`.
- `BootReciever.kt` содержит класс `BootReceiver` для запуска службы после загрузки. В `App.kt` есть наблюдение за сетью, но класс не подключён в `app/src/main/AndroidManifest.xml`.
- В манифесте также заданы права, компоненты и запуск с экрана Android TV. Ресурсы лежат в `app/src/main/res/`.
- `app/build.gradle.kts` задаёт minSdk 24, compileSdk и targetSdk 36. Версии зависимостей смотри в `gradle/libs.versions.toml`. Используй проектный `./gradlew`.

## Работа из корня проекта

На Mac с Apple Silicon запусти OrbStack. Нужны команды `docker`, `devcontainer` и `make`. Если CLI не виден в PATH, проверь `~/.devcontainers/bin/devcontainer`.

1. На Mac выполни `make up` при первом запуске. Можно также открыть проект через **Dev Containers: Reopen in Container**.
2. Выполни `make build test`. APK появится в `app/build/outputs/apk/debug/app-debug.apk`. Отчёт — `app/build/reports/tests/testDebugUnitTest/index.html`.
3. Для проверки на устройстве в отдельном терминале Mac запусти `make tv`. Для фоновой проверки без окна — `make tv TV_ARGS="-no-window -no-audio"`. Дождись загрузки Android. Остановка — Ctrl+C в том же терминале.
4. Выполни `make android-test`, затем `make run`. Первая команда запускает тесты из `app/src/androidTest`, вторая устанавливает debug APK и открывает MainActivity. На реальный телевизор ставь приложение только по запросу пользователя.

Кроме `up` и `tv`, цели Make работают и на Mac, и в контейнере. На Mac они сами вызывают `devcontainer exec --workspace-folder .`. Для других команд добавляй этот префикс вручную, например `devcontainer exec --workspace-folder . ./gradlew lintDebug`.

## Как устроено окружение

- В контейнере находятся JDK 21, Android SDK, Build Tools и ADB. Тома Docker `ats-gradle` и `ats-android` сохраняют кэш Gradle и ключ подписи debug APK. Через socat контейнер обращается к серверу ADB на Mac (порт 5037). Ключи остаются на Mac. При сборке образа автоматически принимаются лицензии устанавливаемых пакетов Android SDK.
- На Mac `scripts/tv` при первом запуске скачивает локальную Java и инструменты Google в `~/Library/Android/ats`, затем создаёт виртуальный телевизор `ATS_TV_36` (1080p, ARM64). Данные устройства сохраняются в `~/.android/avd`. Эмулятор использует ускорение macOS. В OrbStack на этом Mac нет `/dev/kvm`.
- Команда `make connect` проверяет связь и завершение загрузки. Если устройство недоступно, проверь на Mac `~/Library/Android/ats/sdk/platform-tools/adb devices` и в контейнере `adb devices -l`. Порты 5554 и 5555 должны быть свободны до запуска. Не открывай сервер ADB на всех интерфейсах.

## Проверка после изменений

В `app/src/test` сейчас только пример со сложением, в `app/src/androidTest` — проверка имени пакета. Они не проверяют приём сообщений. После изменений службы выполни `make run`, затем в контейнере отправь сообщение на самом эмуляторе и проверь журнал.

```sh
printf '%s\n' '{"action":"android.settings.SETTINGS"}' | adb -s emulator-5554 shell nc -w 3 127.0.0.1 8888
adb -s emulator-5554 logcat -d -s ATSMessageReceiverService AndroidRuntime | tail -30
adb -s emulator-5554 shell dumpsys activity activities | grep topResumedActivity
```

Ищи в журнале запуск сервера и полученную строку. Отдельно проверь, открылись ли настройки. На образе API 36 ожидается `com.android.tv.settings/.MainSettings`. Сам факт приёма строки этого не гарантирует.

## Сборка и диагностика

- Gradle 8.13, Android Gradle Plugin 8.11.0, Kotlin 2.0.21. Java и Kotlin компилируются для JVM 11. SDK контейнера лежит в `/opt/android-sdk`, Build Tools 35.0.0. Для обновления SDK согласуй `app/build.gradle.kts` и `.devcontainer/Dockerfile`. Версия системы в эмуляторе задаётся отдельно в `scripts/tv`.
- После изменения контейнера используй **Dev Containers: Rebuild Container** или на Mac `devcontainer up --workspace-folder . --remove-existing-container`. Сначала заверши процессы в старом контейнере. Файлы проекта подключены с Mac. Не записывай путь к SDK на Mac в `local.properties`, он помешает сборке в Linux.
- В контейнере один локальный тест запускается через `./gradlew :app:testDebugUnitTest --tests '*ExampleUnitTest.addition_isCorrect'`. Для проверки APK тестов без устройства выполни `./gradlew :app:assembleDebugAndroidTest`. Для анализа кода — `./gradlew :app:lintDebug`, отчёт в `app/build/reports/lint-results-debug.html`.
- Для одного теста на устройстве выполни `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=ru.roamiiing.atsserver.ExampleInstrumentedTest`. Отчёты ищи в `app/build/reports/androidTests/connected/debug/index.html`.
- Если Mac видит эмулятор, а контейнер нет, проверь в контейнере `adb -H host.docker.internal devices -l`. Не подключайся напрямую через `adb connect host.docker.internal:5555`. Он запросит отдельное подтверждение ключа. Не вызывай `adb kill-server` из контейнера, это может прервать другие подключения на Mac.
- Для холодного запуска без удаления данных используй на Mac `make tv TV_ARGS="-no-snapshot-load"`. Для остановки из другого терминала — `~/Library/Android/ats/sdk/platform-tools/adb -s emulator-5554 emu kill`. Перед остановкой проверь имя на Mac через `~/Library/Android/ats/sdk/platform-tools/adb -s emulator-5554 emu avd name`.
- В контейнере можно имитировать пульт командой `adb -s emulator-5554 shell input keyevent KEYCODE_DPAD_CENTER`. Другие кнопки — `KEYCODE_DPAD_UP`, `KEYCODE_DPAD_DOWN`, `KEYCODE_BACK`, `KEYCODE_HOME`. Снимок экрана с Mac — `~/Library/Android/ats/sdk/platform-tools/adb -s emulator-5554 exec-out screencap -p > /tmp/ats.png`.
- При запуске тестов Gradle может вывести `Failed to start Emulator console for 5554`. Консоль эмулятора доступна на Mac, в контейнер передаётся только ADB. Проверяй число выполненных тестов и итог Gradle. Команды `adb emu` выполняй на Mac.
