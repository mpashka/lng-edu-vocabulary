---
tags: "@tag:android @tag:dump"
---

# Приложение Android

Родительский индекс: [../docs/index.md](../docs/index.md) ·
Договор с сайтом: [../docs/specification/dump.md](../docs/specification/dump.md)

Словарь на телефоне: поиск и карточка слова без сети, база скачивается с сайта при первом
запуске и обновляется разницей или целиком. Отдельная сборка Gradle: корневой сборке бэкенда
Android SDK не нужен.

## Сборка и проверка

```bash
cd android
JAVA_HOME=/opt/java/jdk-21 ./gradlew :dictionary:check :core:check   # тесты на JVM и проверка API Android
JAVA_HOME=/opt/java/jdk-21 ./gradlew :app:testDebugUnitTest          # тесты app на JVM (без Android)
JAVA_HOME=/opt/java/jdk-21 ./gradlew :app:assembleDebug              # app/build/outputs/apk/debug/app-debug.apk
```

`JAVA_HOME` задаётся явно: по умолчанию на машине JDK 8, а Gradle 9 требует 17+. Путь к SDK —
`local.properties` (`sdk.dir=/opt/java/impl/android-sdk`), файл вне git.

## Модули

- `core/` — исходники корневого [../core/](../core/index.md), собранные уровнем выпуска Java 17
  (`options.release`): корневая сборка выпускает байт-код 25, его d8 не принимает. Копии
  исходников нет — `srcDir` смотрит в `../../core/src/main/java`.
- `dictionary/` — словарь без зависимостей от Android (Kotlin, JVM), поэтому проверяется
  тестами на JVM той же SQLite, что едет в APK (`androidx.sqlite:sqlite-bundled` на JVM
  подтягивает свой вариант с библиотекой под хост).
- `app/` — приложение: Compose, WorkManager, соединение с базой. Выбор экрана по ходу
  обновления вынесен из `DictionaryViewModel` в `Screen.withUpdate` — чистую функцию без
  Android, поэтому обязательства «Оболочки телефона» проверяются тестами на JVM
  (`app/src/test/`, `ScreenUpdateTest`).

**API Android в `core` и `dictionary` проверяет animalsniffer** с сигнатурой
`gummy-bears-api-26:coreLib2` (API 26 плюс то, что даёт `coreLibraryDesugaring`); задача
`animalsnifferMain` входит в `check`. Lint этого не делает: проверка `NewApi` работает только
в модулях Android, на модулях JVM она молчит (проверено: `java.util.HexFormat` в `dictionary`
lint пропустил, animalsniffer поймал). Записи (`record`) из проверки исключены — их переписывает
d8.

animalsniffer 2.0.1 (последний выпуск) зовёт устаревший `ReportingExtension.file(String)`, который
Gradle 10 уберёт, поэтому `--warning-mode=fail` на `:core:check` и `:dictionary:check` падает;
сборка `:app:assembleDebug` с этим флагом проходит. При переходе на Gradle 10 — новая версия
плагина или своя проверка.

## Код `dictionary`

`src/main/kotlin/org/mpashka/vocabulary/dictionary/`:

- `DumpContract.kt` — версия схемы, ключи `meta`, таблицы содержимого — сторона телефона
  договора; сторона сайта — `importer/.../dump/DictionaryDump.java`
- `DictionaryIndexes.kt` — указатели, которые телефон строит после скачивания полной
  выгрузки, и FTS5 по `translation.text_plain`
- `DumpPatch.kt` — применение файла разницы одной транзакцией со сверкой `kind`,
  `schema_version`, `base_version`
- `OfflineDictionary.kt` — поиск и карточка, повтор `backend/.../PostgresDictionary.java`
- `WordCard.kt` — найденное слово и карточка — те же поля, что у сайта
- `Sql.kt` — привязка параметров, чтение строк, транзакция

`update/` — обновление с сайта:

- `DumpManifest.kt` — разбор `manifest.json`; ответ не тем (страница перехвата Wi-Fi, ошибка
  сервера) — это `BadManifestException`, то есть `IOException`: сайт недоступен, а не поломка
- `UpdatePlan.kt` — что делать: ничего, цепочка разниц, полная выгрузка или `Impossible` —
  обновиться нельзя и это видно до скачивания (`AppOutdated` — схема сайта новее,
  `DumpOutdated` — старее; у обоих `reason` для человека)
- `DumpServer.kt` — сайт за интерфейсом (тесты подменяют его); `HttpDumpServer` —
  `If-None-Match`, `Range`
- `DumpDownloader.kt` — скачивание в `.part` с докачкой, сверка размера и sha256, распаковка gzip
- `DictionaryStore.kt` — каталог словаря: база, недокачанные файлы, `ETag` описания, отказ
  последнего обновления (`update-failure.txt`), соединение поиска (`openReadOnly`) и очередь
  обновлений (`whileUpdating`)
- `DictionaryUpdater.kt` — что сайт предлагает (`check`) и обновление целиком (`update`:
  сверка с сайтом и применение под одной блокировкой)

## Код `app`

`src/main/kotlin/org/mpashka/vocabulary/android/`:

- `VocabularyApplication.kt` — словарь приложения и ежедневное обновление
- `DictionaryRepository.kt` — одно соединение только на чтение, все обращения одним потоком,
  один `DictionaryUpdater` на приложение
- `DictionaryUpdates.kt` — работы WorkManager: раз в сутки по сети без оплаты трафика
  (`NetworkType.UNMETERED`), по кнопке первого запуска — по любой сети
- `Screen.kt` — экраны, ход обновления (`UpdateState`) и переход между ними (`withUpdate`)
- `DictionaryViewModel.kt`, `MainActivity.kt` — минимальный интерфейс для проверки руками:
  первый запуск «скачать N МБ» с прогрессом, поиск, карточка. Оформления нет — веха 2

## Обновление, пока словарём пользуются

- **Работ обновления две, а каталог словаря один.** Работа по расписанию
  (`dictionary-update`) и работа по кнопке (`dictionary-download`) — разные уникальные имена
  WorkManager, поэтому запускаются независимо и могут совпасть по времени. Общее имя им не
  подходит: уникальное имя у работы по расписанию занято всегда (она не кончается, а снова
  встаёт в очередь), и `enqueueUniqueWork` с `ExistingWorkPolicy.KEEP` отбросил бы скачивание
  по кнопке, а с `REPLACE` снял бы само расписание. В очередь их ставит каталог словаря — `DictionaryStore.whileUpdating`,
  под которым идёт весь `DictionaryUpdater.update`: второй пришедший ждёт первого и сверяется с
  сайтом заново, поэтому обычно ему уже нечего делать. Без этого две работы сходились на одном
  файле `downloads/<файл>.part` (проверено: вторая удаляла его из-под первой,
  `NoSuchFileException`).
- **Отказ обновления переживает работу.** Работа по расписанию не кончается ни успехом, ни
  отказом — между запусками она снова стоит в очереди, и `WorkInfo` её отказа не хранит. Поэтому
  чем кончилась последняя попытка, пишет сам `DictionaryUpdater` в `update-failure.txt` каталога
  словаря; удачное обновление запись убирает.

## Поиск на телефоне

Повторяет `PostgresDictionary.search` в режиме по умолчанию API (`alphabet=current`,
`forms=true`): начало заглавного слова кириллицей и латиницей, начало любой словоформы,
для запроса кириллицей — подстрока русского перевода. Другие режимы `alphabet` не перенесены.

- **Начало строки — диапазоном `>= ? and < ?`, а не `like`.** `like` в SQLite без учёта
  регистра только для ASCII и указателем пользуется лишь при `case_sensitive_like` или
  `collate nocase`. Колонки `*_plain` в выгрузке уже строчные и без ударений, запрос
  приводится к тому же виду. План запроса на живой выгрузке (31 МБ) — все четыре ветви идут
  по указателям (`SEARCH … USING INDEX word_form_form_plain (form_plain>? AND form_plain<?)`);
  запрос «в» — 55 мс на ноутбуке, «вода» — 1 мс.
- **Перевод — FTS5 с `tokenize = 'trigram'`.** Сайт ищет перевод подстрокой (`like '%x%'`),
  поиск по началу слова FTS5 по умолчанию дал бы другой ответ. Тройки букв дают подстроку по
  указателю для запросов от трёх букв (короче — просмотр указателя целиком). Цена на живой
  выгрузке: +4,5 МБ к 31 МБ, построение 0,25 с на ноутбуке. Указатель хранит не текст, а
  ссылку на `translation` (`content = 'translation'`), поэтому разница снимает с него старые
  переводы до замены строк и ставит новые после.
- **Отличие от сайта в порядке:** первыми идут слова, чьё заглавное слово начинается с
  запроса, и для латиницы тоже. Сайт поднимает только кириллицу: его `headword_latin`
  хранит ударение (`vòda`), и `voda` с ним не совпадает.

Парадигма существительного достраивается через `core/NounDeclension`, как в карточке сайта.

## Резервное копирование выключено

`android:allowBackup="false"` в манифесте — решение на сейчас, а не умолчание: единственное,
что приложение держит на устройстве, — словарная база (около 40 МБ), и копировать её незачем,
она скачивается с сайта заново. Квота Android Auto Backup — 25 МБ на приложение, так что с
базой копирование всё равно не сработало бы.

Появятся свои данные человека (история, избранное — [ui.md](../docs/specification/ui.md),
«Оболочка телефона»: «Словарная база заменяется, пользовательские данные — нет»), копирование
включается: `allowBackup="true"` плюс правила `android:dataExtractionRules`, в которых каталог
базы (`files/dictionary`) исключён, а база истории и избранного — нет.

## Распространение

APK раздаётся мимо Google Play (Play — покупка аккаунта, решение человека). Сведения разведки
на 30.11.2026, по ним пункт о регистрации отложен в плане задачи
[android-offline](../docs/requests/android-offline/plan.md), раздел «Отложено»:

- **Проверка разработчиков Google** действует с 30.09.2026, но пока только для установок из
  участвующих магазинов в Бразилии, Индонезии, Сингапуре и Таиланде. Прямая загрузка APK
  первой фазой не охвачена; глобальной проверка станет в 2027 году.
- **«Ограниченный аккаунт распространения»** — до 50 устройств, без документа и без платы.
  Пакет и ключ подписи стоит зарегистрировать в нём до 2027 года, иначе APK с сайта перестанет
  ставиться.

## Версии сборки

Правило выбора — последняя стабильная версия, выпущенная больше двух недель назад
(на 30.11.2026, даты — заголовок `Last-Modified` в Google Maven и Maven Central).

| Что | Версия | Почему |
|---|---|---|
| Gradle (обёртка) | 9.7.1 | одна версия на машине |
| AGP | 9.5.1 (05.11) | 9.5.2 (20.11) и 9.5.3 (25.11) моложе двух недель |
| Kotlin | 2.4.21 | встроенный Kotlin AGP; объявлен `kotlin.jvm`, чтобы версия была своя, а не та, что тянет AGP |
| Compose BOM | 2026.06.01 (Compose 1.11.4) | BOM 2026.08.00 и новее несут Compose 1.12, которой нужен compileSdk 37; в SDK машины платформы 37 нет |
| lifecycle-runtime-compose | 2.10.0 | 2.11.0 требует compileSdk 37 |
| activity-compose | 1.13.0 | |
| androidx.sqlite (+ bundled) | 2.7.1 | |
| WorkManager | 2.12.0 | |
| kotlinx-serialization-json | 1.13.0 | |
| desugar_jdk_libs | 2.1.5 | |
| animalsniffer / gummy-bears | 2.0.1 / 0.16.0 | |

Переход на compileSdk 37 (и с ним Compose 1.12, lifecycle 2.11) — установить платформу
`platforms;android-37` в SDK и поднять `compileSdk` в `gradle/libs.versions.toml`.
