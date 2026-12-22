# AndroidTvShareServer

Приложение для Android TV объявляет HTTP-сервис через mDNS и принимает команды для запуска Intent. Старый протокол «строка JSON по TCP» заменён HTTP на том же порту. Пакет `ru.roamiiing.atsserver`. Единственный модуль — `app`. Android Studio не нужна.

## Где искать код

Kotlin лежит в `app/src/main/java/ru/roamiiing/atsserver/`.

- `MainActivity.kt` показывает `res/layout/activity_main.xml` и запускает службу в `onStart`.
- `MessageReceiverService.kt` запускает HTTP на порту 8888, затем публикует сервис через `NsdManager`. При остановке снимает регистрацию и закрывает сервер. Тип службы — `connectedDevice` для связи по сети. Тег журнала — `ATSMessageReceiverService`. Проверки отправителя нет. Для теста используй эмулятор, не публикуй порт в сеть.
- `IntentDto.kt` задаёт поля `action`, `data`, `pkg`. Также поддерживаются `type` (MIME) и `extras`. Нужно передать хотя бы `action` или `data`. По умолчанию действие — `android.intent.action.VIEW`.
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

## Веб-пульт и QR-код

- [Пульт](https://ats-remote-roamiiing.vercel.app/) устанавливается с Vercel. Статика лежит только в `web/`. Телевизор раздаёт HTTP API. В `RemoteLink.kt` формируется ссылка `https://ats-remote-roamiiing.vercel.app/#tv=192.168.1.20:8888&id=UUID`. ZXing строит QR локально. `LanMonitor` следит за адресами Wi-Fi и Ethernet, в том числе без интернета.
- Сканируй код камерой телефона или введи IP вручную. Разреши браузеру доступ к локальной сети. В правом верхнем углу пульта есть кнопка установки. Для первой загрузки и обновлений нужен интернет. После подготовки кэша повторное открытие и команды работают в общей сети без Vercel. Поддержка обращений с HTTPS к HTTP зависит от браузера. Проверяй в актуальном Chrome. Если браузер блокирует такие запросы, одна установка PWA это не исправит.
- `web/app.js` принимает адреса частных сетей IPv4 на порту 8888 и запоминает последнее подключение в localStorage. При смене IP отсканируй код заново. При переустановке APK меняется UUID. Новый код или «Забыть телевизор» позволяет подключиться снова.
- `TvHttpServer.kt` разрешает межсайтовые запросы только с точного `REMOTE_ORIGIN`, включая OPTIONS. Если меняешь домен, обнови константу, собери и установи APK. Уникальные домены предпросмотра Vercel не допущены. CORS не заменяет авторизацию. Обычные HTTP-клиенты без Origin по-прежнему работают.
- Сборка — `node web/build.mjs` из корня без установки пакетов. Она копирует явный список файлов в `web/dist` и обновляет версию кэша по содержимому. При добавлении ресурса проверь список в `build.mjs`. В `sw.js` запросы к ТВ не кэшируются. Не ставь команды в очередь для повторной отправки.
- `web/update.js` проверяет обновления при возвращении на вкладку, появлении сети и раз в минуту в активном окне. При наличии готовой версии нажми «Обновить». Текущая вкладка, фильтр и черновики восстанавливаются после смены Service Worker. Только при переходе со старой версии без баннера потребуется один раз закрыть все окна и открыть пульт снова.
- Системное меню «Поделиться» на Android требует установленной PWA с актуальным манифестом. Если после обновления пункта «Пульт» нет, проверь обновление WebAPK в Chrome или переустанови PWA. Сначала подключи телевизор. `POST /share` обрабатывает Service Worker. Он передаёт поля url, text, title через одноразовую запись в Cache Storage. Окно забирает её в течение минуты и удаляет. Неизвестные адреса требуют ручной отправки.
- `web/share.mjs` разбирает подписи и ссылки. YouTube открывается через `org.smarttube.stable`, Яндекс Музыка через `kpatv://music/…` в `ru.kinopoisk.tv`, Rutube через `rutube://rutube.ru/…` в `ru.rutube.app`. Проверка обработчика ссылки не подтверждает воспроизведение конкретного трека. На вкладке «Ссылка» явный выбор приложения или заполненные параметры Intent отключают автоматический маршрут. Тесты — `node --test web/share.test.mjs`.
- В Vercel проект `ats-remote-roamiiing` подключён к репозиторию через Git Integration. Корень проекта — `web`, ветка публикации — `master`, правила сборки — `web/vercel.json`. Vercel сам запускает сборку после push. Для проверки сверь SHA коммита с production-деплоем в статусе READY и проверь статус Vercel у коммита в GitHub. Отдельная задача GitHub Actions не нужна, иначе запускаются две сборки.
- Для проверки с эмулятором адрес 10.0.2.15 находится внутри его виртуальной сети. `adb forward` открывает порт на Mac. Сам по себе QR эмулятора не делает его доступным с телефона. Для физической проверки используй телевизор с новой версией APK.

## Протокол для клиента

- Ищи тип `_atsserver._tcp.` через DNS-SD/mDNS в локальной сети. Разреши найденную запись в адрес и порт. Не сохраняй IP как идентификатор. В TXT есть `id` (UUID установки) и `apiVersion=1`. Имя вида `Android TV 1ff165` Android может изменить при конфликте.
- UUID хранится в `noBackupFilesDir/device-id`. Он сохраняется при перезапуске и обновлении. Очистка данных или удаление приложения его меняет. Это возможно и после `make android-test`.
- `TvHttpServer.kt` использует NanoHTTPD. HTTP без TLS и авторизации. Любой, кто имеет доступ к порту, может отправить команду. Используй только доверенную сеть.
- `GET /health` → `200 {"status":"ok"}`. `GET /info` → `200` с полями `id`, `name`, `port`, `apiVersion`. Сверяй `id` с TXT.
- `POST /intent` принимает JSON в UTF-8 с `Content-Type: application/json` и `Content-Length` до 16 КиБ. Передавай только поля из `IntentDto`. Пример — `{"data":"https://example.org","pkg":"com.example.player"}`.
- `202 {"status":"accepted"}` означает передачу команды системе. Для запуска приложения это вызов `startActivity`. Android может заблокировать открытие экрана в фоне без исключения. Для проверки без специального доступа оставляй MainActivity на экране.
- Ошибки API возвращают JSON с полем `error`. Коды — 400 (тело), 403 (нет разрешения или обработчика Intent), 404 (путь), 405 (метод), 409 (операция сейчас недоступна), 411 (нужен Content-Length, chunked не поддерживается), 413 (размер), 415 (тип содержимого).

## HTTP-пульт

Сначала запроси `GET /capabilities`. Флаги `volume`, `mute`, `apps`, `intents`, `mediaKeys`, `mediaSessions`, `remoteKeys`, `textInput`, `backgroundLaunch` описывают доступность функций, включая выданные права. Повтори запрос после настройки доступа. Команды без параметров можно отправлять с JSON `{}`. Для нативного клиента без заголовка Origin у кнопок звука и плеера допустим пустой POST. Остальные команды требуют JSON. Используй только доверенную сеть. Авторизации нет.

| Запрос | Параметры и результат |
| --- | --- |
| `GET /volume` | `current`, `min`, `max`, `muted`, `fixed` для звука мультимедиа. Шкала зависит от устройства. |
| `PUT /volume` | `{"level":4}`. Сверяй с min и max. При фиксированной громкости — 409. |
| `POST /volume/{кнопка}` | `up`, `down`, `mute`, `unmute`, `toggle`. В ответе — состояние звука. |
| `GET /apps` | Массив объектов `package` и `name`. Приложения с доступным экраном запуска, включая обычный Android и TV. |
| `POST /apps/launch` | `{"package":"com.google.android.youtube.tv"}`. Приоритет у TV-версии экрана запуска. |
| `POST /intent` | `{"action":"android.intent.action.VIEW","data":"https://example.org/a.mp4","type":"video/mp4","extras":{"position":12000,"title":"Фильм"}}`. В extras допустимы строки, boolean и числа (Int, Long, Double). Поддержку конкретного поля определяет получатель. |
| `POST /media/{кнопка}` | `play`, `pause`, `toggle`, `next`, `previous`, `stop`. Android сам направляет кнопку плееру. 202 не гарантирует реакцию плеера. |
| `GET /media` | Если нет сеанса, вернётся `{"active":false}`. Иначе доступны `package`, `title`, `artist`, `playing`, `durationMs`, `positionMs`, `canSeek`. Некоторые поля могут быть null. |
| `POST /media/seek` | `{"positionMs":12000}`. Нужна активная сессия с поддержкой перемотки. |
| `POST /remote/key` | `{"key":"DPAD_CENTER"}`. Другие кнопки — `DPAD_UP`, `DPAD_DOWN`, `DPAD_LEFT`, `DPAD_RIGHT`, `HOME`, `BACK`, `MENU`. |
| `POST /remote/text` | `{"text":"Поиск 123"}` заменяет содержимое выбранного поля. Пустая строка очищает его. Пароли отклоняются. Без подходящего поля — 409. |

### Специальный доступ

- `TvControls.kt` отвечает за громкость, список приложений и возможности. Для звука объявлено `MODIFY_AUDIO_SETTINGS`. Системные и скрытые пакеты не запрашиваются через `QUERY_ALL_PACKAGES`.
- **Пульт и ввод текста** открывает специальные возможности. Включи «Пульт AndroidTvShareServer». Служба `RemoteService` получает доступ к элементам активного окна. Она не пересылает их содержимое. Без неё — 403 `accessibility_required`. На Android 13+ стрелки и OK используют системные действия, на старых версиях — перемещение фокуса и нажатие элемента. MENU на Android 16 — системная кнопка, раньше — долгое нажатие. Поддержка зависит от интерфейса приложения. Если цели фокуса нет, команда известной кнопки принимается без ошибки. На API 28 это не гарантирует показ скрытой панели плеера. Особых правил навигации для отдельных приложений нет.
- **Управление плеером** открывает доступ к уведомлениям. Выбери «Медиаплеер AndroidTvShareServer». Это широкое системное разрешение. `MediaAccessService` не обрабатывает уведомления. `MediaControls.kt` использует доступ для чтения медиасессий и перемотки. Приоритет у воспроизводящей сессии, иначе берётся первая в списке Android. Без разрешения — 403 `notification_access_required`. Базовые медиакнопки работают отдельно.
- Оба доступа можно отключить в тех же разделах. Если прошивка не открывает нужный раздел по кнопке, найди его в системных настройках. Не выдавай эти права на физическом ТВ без явной просьбы владельца.

## Запуск приложений из фона

- На Android 9 (API 28) и ниже системного ограничения Android 10 ещё нет. Кнопка доступа скрыта. Прошивка телевизора может вводить собственные ограничения.
- На Android 10+ запусти AndroidTvShareServer и выбери «Настроить запуск из фона». В системном списке «Поверх других приложений» выбери именно AndroidTvShareServer и разреши доступ. Вернись назад, статус обновится в `onResume`. Отключение — в том же меню.
- Это специальное разрешение `SYSTEM_ALERT_WINDOW`. Приложение не рисует поверх других окон. Служба с уведомлением сама по себе права открывать приложения из фона не даёт. Учитывай отсутствие авторизации, не включай доступ в недоверенной сети.
- Проверка на API 36 — выполни HTTP-пример ниже дважды, с разрешением и без него. Перед POST нажми Home и подожди 10 секунд. Проверь активный экран и `adb -s emulator-5554 logcat -d -s ActivityTaskManager | grep -E 'BAL_BLOCK|BAL_ALLOW_SAW_PERMISSION'`. Без доступа возможен ответ 202 при заблокированном запуске. С доступом ожидай `BAL_ALLOW_SAW_PERMISSION` и экран настроек. Удаление приложения при тестах сбрасывает разрешение.

### Результаты проверки 23 декабря 2026 года

На эмуляторе Android TV 16 (API 36) после Home без разрешения сервер вернул HTTP 202, но на экране остался лаунчер. В журнале был `BAL_BLOCK`. После выдачи разрешения через системное меню открылись настройки и YouTube. Для обоих запусков Android записал `BAL_ALLOW_SAW_PERMISSION`. После проверки разрешение вернули в исходное состояние.

Чтобы повторить проверку YouTube, убедись, что на устройстве установлен `com.google.android.youtube.tv`. Отправь в `POST /intent` тело `{"data":"https://www.youtube.com/","pkg":"com.google.android.youtube.tv"}`. Проверь, что в `topResumedActivity` появился этот пакет.

По данным диагностики в соседнем проекте `zbertv` за ноябрь 2026 года, на Sber 55″ стоял Android 9 (API 28), на Sber 43″ — Android 13 (API 33). На этих телевизорах запуск из фона пока не проверяли. Перед проверкой уточни версию командой `adb -s SERIAL shell getprop ro.build.version.sdk`, подставив идентификатор нужного устройства.

## Проверка после изменений

1. `make test` запускает в том числе `TvHttpServerTest` с настоящими HTTP-запросами на локальный порт и подменой запуска Intent.
2. На загруженном эмуляторе выполни `make android-test`. `ControlsTest` проверяет API при текущих правах. Без специальных прав он проверяет отказы 403. В режиме `-e requireControls true` для `am instrument` тест требует включённых служб и проверяет фактическую замену текста и перемотку тестовой медиасессии. При запуске инструментальных тестов Android может переподключить службу специальных возможностей. `DiscoveryTest` запускает приложение, на том же устройстве ищет сервис через NSD, проверяет SRV/TXT и запрашивает `/info` по найденному адресу. Для этого нужна активная сеть.
3. Выполни `make run`, затем на **Mac** проверь HTTP через временный порт ADB. При запуске из контейнера порт всё равно открывается на Mac.

```sh
adb="$HOME/Library/Android/ats/sdk/platform-tools/adb"
port=$("$adb" -s emulator-5554 forward tcp:0 tcp:8888)
base="http://127.0.0.1:$port"
curl -i "$base/health"
curl -i "$base/info"
curl -i -H 'Content-Type: application/json' -d '{"action":"android.settings.SETTINGS"}' "$base/intent"
"$adb" -s emulator-5554 shell dumpsys activity activities | grep topResumedActivity
"$adb" -s emulator-5554 forward --remove "tcp:$port"
```

Ожидай `com.android.tv.settings/.MainSettings`. Журнал службы — `adb -s emulator-5554 logcat -d -s ATSMessageReceiverService`. Для проверки пакетов запусти эмулятор с `make tv TV_ARGS="-tcpdump /tmp/ats-mdns.pcap"`, затем `make run`. На Mac выполни `tcpdump -nr /tmp/ats-mdns.pcap udp port 5353 | grep _atsserver`. Снимок содержит и другой трафик эмулятора, не добавляй его в Git.

Проброс HTTP через ADB не передаёт mDNS. Для проверки с телефона нужны два устройства в одной сети без изоляции клиентов. На Mac в этой сети можно искать физический телевизор через `dns-sd -B _atsserver._tcp local.`.

## Сборка и диагностика

- Gradle 8.13, Android Gradle Plugin 8.11.0, Kotlin 2.0.21. Java и Kotlin компилируются для JVM 11. SDK контейнера лежит в `/opt/android-sdk`, Build Tools 35.0.0. Для обновления SDK согласуй `app/build.gradle.kts` и `.devcontainer/Dockerfile`. Версия системы в эмуляторе задаётся отдельно в `scripts/tv`.
- После изменения контейнера используй **Dev Containers: Rebuild Container** или на Mac `devcontainer up --workspace-folder . --remove-existing-container`. Сначала заверши процессы в старом контейнере. Файлы проекта подключены с Mac. Не записывай путь к SDK на Mac в `local.properties`, он помешает сборке в Linux.
- В контейнере один локальный тест запускается через `./gradlew :app:testDebugUnitTest --tests '*TvHttpServerTest.statusAndRoutes'`. Для проверки APK тестов без устройства выполни `./gradlew :app:assembleDebugAndroidTest`. Для анализа кода — `./gradlew :app:lintDebug`, отчёт в `app/build/reports/lint-results-debug.html`.
- Для одного теста на устройстве выполни `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=ru.roamiiing.atsserver.DiscoveryTest`. Отчёты ищи в `app/build/reports/androidTests/connected/debug/index.html`.
- Если Mac видит эмулятор, а контейнер нет, проверь в контейнере `adb -H host.docker.internal devices -l`. Не подключайся напрямую через `adb connect host.docker.internal:5555`. Он запросит отдельное подтверждение ключа. Не вызывай `adb kill-server` из контейнера, это может прервать другие подключения на Mac.
- Для холодного запуска без удаления данных используй на Mac `make tv TV_ARGS="-no-snapshot-load"`. Для остановки из другого терминала — `~/Library/Android/ats/sdk/platform-tools/adb -s emulator-5554 emu kill`. Перед остановкой проверь имя на Mac через `~/Library/Android/ats/sdk/platform-tools/adb -s emulator-5554 emu avd name`.
- В контейнере можно имитировать пульт командой `adb -s emulator-5554 shell input keyevent KEYCODE_DPAD_CENTER`. Другие кнопки — `KEYCODE_DPAD_UP`, `KEYCODE_DPAD_DOWN`, `KEYCODE_BACK`, `KEYCODE_HOME`. Снимок экрана с Mac — `~/Library/Android/ats/sdk/platform-tools/adb -s emulator-5554 exec-out screencap -p > /tmp/ats.png`.
- При запуске тестов Gradle может вывести `Failed to start Emulator console for 5554`. Консоль эмулятора доступна на Mac, в контейнер передаётся только ADB. Проверяй число выполненных тестов и итог Gradle. Команды `adb emu` выполняй на Mac.
