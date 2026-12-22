---
tags: "@tag:dump @tag:android"
---

# Проверка выгрузки для телефона

Родительский индекс: [index.md](index.md) · Что обещано телефону —
[../specification/dump.md](../specification/dump.md), как собирается —
[../implementation/dump.md](../implementation/dump.md), приложение —
[../../android/README.md](../../android/README.md)

У договора две стороны, и каждая проверяется своим набором: сторона сайта — тесты
`importer`, сторона телефона — тесты на JVM в `android/dictionary/` и `android/app/`. В сеть
и в Postgres ни один из них не ходит: файлы выгрузки тест создаёт сам, сайт подменён
(`FakeDumpServer`), SQLite на телефоне — та же сборка, что едет в APK. Выбор экрана по ходу
обновления вынесен из `DictionaryViewModel` в чистую функцию `Screen.withUpdate`, поэтому
проверяется на JVM, без Android.

```bash
JAVA_HOME=/opt/java/jdk-25 ./gradlew :importer:test                     # сторона сайта
cd android && JAVA_HOME=/opt/java/jdk-21 ./gradlew :dictionary:test :app:testDebugUnitTest
```

01.12.2026 оба набора зелёные: 20 проверок выгрузки в `importer` (всего в модуле 46) и 68 на
стороне телефона — 51 в `android/dictionary` и 17 в `android/app`. Числа — из
`build/test-results/*/TEST-*.xml` прогона, а не на память.

## Сторона сайта: разница — `importer/.../dump/DumpPatchTest`

Образец — две выгрузки по шесть строк: у «воде» поменялся статус, «кућа» удалена, добавлен
«хлеб». Это и есть разница трёх видов — правка, удаление, добавление — в одном случае.

| Проверка | Что закрепляет |
|---|---|
| `patchHoldsOnlyAddedAndChangedRows` | в разнице только добавленная и правленая строки (`word` 1 и 3); неизменные не попадают |
| `patchListsDeletedRows` | удалённое — в таблице `deleted`: `word:2` и зависевшие от него `sense:20`, `translation:200` |
| `patchMetaNamesBothVersions` | `meta` разницы: `kind=patch`, `base_version=1`, `dump_version=2` |
| `patchAppliedToBaseGivesCurrent` | **применение разницы даёт ту же базу, что полная выгрузка**: по каждой таблице содержимого построчно, и `dump_version` поднят |
| `identicalDumpsGiveEmptyPatch` | словарь не менялся — разница пустая; по этому признаку новая версия не выпускается |
| `refusesDumpsOfDifferentSchemas` | выгрузки разных версий схемы — отказ, в сообщении номер чужой схемы |
| `createReplacesStalePatchFile` | на месте разницы лежит остаток оборванного прогона — файл заменяется, а не дополняется |

Разницу применяет сам тест тем же `attach` и `insert or replace`, что записаны в договоре
([../specification/dump.md](../specification/dump.md), «Применение разницы»), — то есть
сверяется с договором, а не с кодом телефона.

## Сторона сайта: каталог и описание выгрузок — `DumpDirectoryTest`

| Проверка | Что закрепляет |
|---|---|
| `latestVersionIsTheHighestUncompressedFullDump` | номер последней версии считается по несжатым полным выгрузкам; `.part` недособранной и `.gz` за версию не идут |
| `emptyDirectoryHasNoVersion` | пустой каталог — версии нет, следующая будет первой |
| `compressKeepsContent` | сжатие даёт `dict-NNNN.sqlite.gz` с тем же содержимым |
| `manifestDescribesLatestFullDumpAndPatchesUpToIt` | описание выгрузок сверяется с текстом целиком: последняя полная выгрузка, разницы по порядку, размеры и `sha256`; несжатая выгрузка в описание не попадает |
| `manifestWithoutPatchesHasEmptyList` | разниц нет — `"patches": []`, а не пропущенное поле |
| `manifestWithoutFullDumpNamesTheFix` | в каталоге нет полной выгрузки — отказ называет команду `:importer:dumpSqlite` |
| `removesOnlyOlderFullDumps` | убираются только полные выгрузки старше новой; разницы остаются |

Ожидаемый `sha256` в тесте — опубликованный пример для строки «abc» (FIPS 180-2), а не
посчитанный тем же кодом.

## Сторона сайта: что выпускаем — `importer/.../dump/DumpReleaseTest`

| Проверка | Что закрепляет |
|---|---|
| `baseOfCurrentSchemaFitsPatch` | прошлая выгрузка той же версии схемы годится основанием для разницы |
| `baseOfOtherSchemaDoesNotFitPatch` | схема сменилась — разница не считается, телефоны качают целиком |
| `baseWithoutMetaDoesNotFitPatch` | выгрузка без `meta` основанием не годится |
| `patchSmallerThanHalfOfFullIsPublished` | разница меньше половины сжатой полной публикуется |
| `patchOfExactlyHalfOfFullIsPublished` | ровно половина — ещё публикуется |
| `patchLargerThanHalfOfFullIsNotPublished` | больше половины — не публикуется (защита от перенумерации `id` повторным `:importer:migrate`) |

## Сторона телефона: применение разницы — `android/.../DumpPatchTest`

| Проверка | Что закрепляет |
|---|---|
| `patchAppliedToVersion1GivesSameContentsAsFullVersion2` | та же база, что полная выгрузка этой версии: все таблицы содержимого и `meta` |
| `translationIndexFollowsPatch` | полнотекстовый указатель по переводам идёт за разницей: «хлеб» находится, а перевод «жилище» удалённого слова — нет |
| `patchForAnotherVersionIsRefusedAndLeavesDictionaryIntact` | разница от чужой версии — отказ «Разница применяется к версии 5, а версия базы 1», база остаётся как была |

## Сторона телефона: разбор описания выгрузок — `DumpManifestTest`

| Проверка | Что закрепляет |
|---|---|
| `descriptionOfSpecificationIsParsed` | пример описания **из самого договора** разбирается: версия схемы, полная выгрузка со всеми полями, разницы по порядку |
| `captivePortalPageIsRefusedAsUnreachableSite` | по адресу описания пришла страница перехвата Wi-Fi — отказ `IOException` (`BadManifestException`), а не разбор наполовину |
| `descriptionWithoutFullDumpIsRefusedAsUnreachableSite` | в описании нет полной выгрузки — тот же отказ |

Образец описания в тесте скопирован из [../specification/dump.md](../specification/dump.md), так
что расхождение договора с разбором тест поймает.

## Сторона телефона: выбор между разницей и полной — `UpdatePlanTest`

| Проверка | Что закрепляет |
|---|---|
| `noDictionaryDownloadsFull` | базы нет — полная выгрузка |
| `sameVersionIsUpToDate` | версия та же — не качать ничего |
| `chainSmallerThanFullIsApplied` | цепочка дешевле полной — цепочка, выстроенная по порядку из описания, где разницы лежали не по порядку |
| `chainLargerThanFullGivesFull` | цепочка весит больше полной — полная |
| `brokenChainGivesFull` | в цепочке дыра — полная |
| `cheaperOfTwoChainsIsChosen` | есть прямая разница и две коротких — берётся та, что весит меньше |
| `dictionaryOfOlderSchemaDownloadsFull` | база старой версии схемы — полная, разница не применяется |
| `newerSchemaAsksToUpdateApp` | в описании версия схемы выше нашей — «обновите приложение», база не трогается |
| `olderSchemaOnSiteIsRefusedWithNothingToDownload` | в описании версия схемы **ниже** нашей — `DumpOutdated`, и качать нечего: `downloadSize` = 0 |
| `olderSchemaOnSiteLeavesInstalledDictionaryAlone` | то же при стоящей базе — тот же отказ, а не замена базы на старую выгрузку |

## Сторона телефона: обновление целиком — `DictionaryUpdaterTest`

Сайт подменён: описание выгрузок и файлы лежат в памяти, `ETag` описания — номер его версии,
обрыв связи и подложный `sha256` задаются полем.

| Проверка | Что закрепляет |
|---|---|
| `firstRunInstallsFullDumpWithIndexes` | первый запуск без базы: полная выгрузка скачана, указатели построены, слово находится |
| `patchChainGivesSameDictionaryAsFullDump` | путь обновления целиком — от описания до применения — даёт ту же базу, что полная выгрузка той же версии |
| `unchangedManifestIsNotDownloadedAgain` | описание не менялось — `If-None-Match` с прошлым `ETag` и ответ «обновлять нечего» |
| `corruptedFileIsDeletedAndDictionaryStaysAsBefore` | `sha256` не совпал — файл удалён, каталог загрузок пуст, база осталась прежней версии |
| `brokenDownloadIsResumedFromWhereItStopped` | связь оборвалась на 100-м байте — следующая попытка просит файл с места обрыва и доводит скачивание до конца |
| `twoUpdatesAtOnceGoOneAfterAnother` | работа по расписанию и работа по кнопке пущены разом: ни одна не падает, скачивание **одно**, база поставлена и слово находится |
| `olderSchemaOnSiteIsRefusedBeforeDownload` | версия схемы на сайте ниже нашей — отказ до скачивания: за файлом не обращались вовсе, базы нет, причина записана |
| `pageInsteadOfManifestLeavesDictionaryAsBefore` | вместо описания пришла страница перехвата Wi-Fi — `BadManifestException`, прежняя база на месте, в записанной причине сказано про Wi-Fi |
| `failureIsRememberedUntilTheNextUpdateSucceeds` | причина отказа лежит в каталоге словаря (`DictionaryStore.readFailure`) до следующего удачного обновления, после него — убрана |
| `progressOnlyGrowsWhenPatchTurnsIntoFullDump` | разница от чужой версии увела обновление на полную выгрузку — счёт скачанного и всего только растёт и в конце сходится: полоса на экране не едет назад |

За тем, что отказ человек увидит, следят `olderSchemaOnSiteIsRefusedBeforeDownload`,
`pageInsteadOfManifestLeavesDictionaryAsBefore` и `failureIsRememberedUntilTheNextUpdateSucceeds`:
обновление по расписанию идёт без человека, поэтому причина кладётся файлом в каталог словаря,
а не только возвращается вызвавшему.

Счёт скачанного общий на всё обновление (`DownloadCount` в `DictionaryUpdater`): откат с
цепочки разниц на полную выгрузку добавляет к прежнему счёту, а не начинает заново.

## Сторона телефона: занятая база и запись об отказе — `SearchUnderUpdateTest`

| Проверка | Что закрепляет |
|---|---|
| `searchSaysDictionaryIsBusyWhileUpdateHoldsIt` | запись держит базу — поиск и карточка отвечают `DictionaryBusyException`, а не неразборчивой ошибкой SQLite; запись кончилась — ищется как раньше |
| `installedVersionSaysDictionaryIsBusyWhileUpdateHoldsIt` | версию базы спрашивает и интерфейс: `DictionaryStore.installed()` на занятой базе отвечает тем же `DictionaryBusyException` — раньше на экран шло «Сайт словаря недоступен: database is locked» |
| `emptyRecordOfFailureIsNoFailure` | пустая запись об отказе читается как «отказа не было», а не как отказ без текста |

Перевод `SQLITE_BUSY` в `DictionaryBusyException` лежит в одном месте —
`Sql.readingDictionary`, — и работает на оба входа в базу: поиск и `installed()`. Саму запись
об отказе `DictionaryStore` подменяет целиком (`ATOMIC_MOVE`), а не перезаписывает: читатель
приходит без очереди и застал бы обрезанный файл.

Поиск идёт по тому же файлу и тем же соединением только на чтение, каким его открывает
приложение (`DictionaryStore.openReadOnly`). Ожидание блокировки тест укорачивает
параметром `DictionaryStore(busyTimeoutMillis = 100)` — проверяется, чем кончится ожидание, а
не его длина; в приложении оно 5 с. Базу занимает настоящая запись — та, которой не хватило
страниц в памяти, как при применении большой разницы.

## Сторона телефона: экран по ходу обновления — `app/.../ScreenUpdateTest`

Обязательства раздела [«Оболочка телефона»](../specification/ui.md). Проверяются
`Screen.withUpdate` и `Screen.NoDictionary.offer()` — чистые функции, вынесенные из
`DictionaryViewModel`, поэтому Android для этих проверок не нужен.

| Проверка | Что закрепляет |
|---|---|
| `goodUpdateSaysNothingOnSearch` | удачное обновление на поиске не показывается — «обновление не спрашивает и не хвалится» |
| `runningUpdateIsSeenOnSearch` | ход обновления на поиске виден тому, кто сам за ним пришёл |
| `refusedUpdateIsSeenOnSearch` | отказ обновления на поиске назван текстом, а не проглочен |
| `refusedSearchIsSeenOnSearch` | отказ самого поиска — своё состояние (`UpdateState.SearchFailed`), а не отказ обновления: причина видна строкой состояния |
| `updateDoesNotTouchQueryFoundOrCard` | сообщение об обновлении меняет только состояние обновления: набранное, найденное и карточка остаются — «набранное не пропадает» |
| `firstDownloadShowsProgressInsteadOfOffer` | базы нет и скачивание пошло — вместо предложения скачать виден ход |
| `queuedDownloadIsNotCalledProgress` | работа ждёт сети — на экране `UpdateState.Queued`, то есть очередь, а не ход с нулями: числа и полоса появляются только с настоящими байтами |
| `firstDownloadEndsOnSearch` | первое скачивание кончилось — экран поиска с пустым запросом |
| `endOfUpdateWithoutDictionaryKeepsTheScreen` | обновление кончилось, а базы так и нет — экран остаётся прежним |
| `refusedFirstDownloadIsNamedWhereTheOfferWas` | первое скачивание не удалось — причина названа там, где было предложение скачать |
| `impossibleUpdateKeepsItsScreenOnRefusalAndWhenNothingHappens` | обновление приложению не по силам (`UpdatePlan.AppOutdated`) — экран остаётся собой и когда ничего не происходит, и на отказе очередной попытки: причина уже на экране, второй текст о том же был бы миганием |
| `impossibleUpdateGivesWayToDictionaryWhenItArrives` | база всё-таки приехала — экран «обновиться нельзя» уступает место поиску |
| `offerIsSizeWhenKnownAndRetryAfterRefusal` | три варианта предложения на экране без базы: известен размер — `Download`, был отказ — `TryAgain`, иначе — `WaitingSize` |
| `typedQueryAndOpenCardAreRemembered` | запоминаются набранное и `id` открытой статьи, и только они: найденное и саму карточку читают из базы заново |
| `screenWithoutDictionaryHasNothingToRemember` | до поиска запоминать нечего — экраны первого скачивания памяти не оставляют |
| `dictionaryOpenedAfterRestartReturnsWithWhatWasTyped` | приложение открыто заново: удачное обновление, о котором WorkManager помнит с прошлого запуска, возвращает поиск **с тем же запросом**, а не чистым |

Надписи этих трёх вариантов — «Скачать N МБ», «Попробовать снова», «Узнаю размер…» — живут в
`MainActivity` и тестом не закреплены: он следит за тем, какой из вариантов выбран.

Рядом `DictionaryViewModelTest.modelIsBuiltByTheHarnessWithSavedState` — одна проверка
отражением: модель создаёт `SavedStateViewModelFactory`, и конструктор `(Application,
SavedStateHandle)` он ищет по сигнатуре. Пропади эта сигнатура — приложение упало бы при
открытии экрана, а ни компилятор, ни остальные тесты на JVM этого не видят.

## Сторона телефона: подписи помет и показ карточки — `dictionary/.../LabelsTest`

Подписи на телефоне обязаны совпадать с сайтом, поэтому ожидаемые значения взяты из
`frontend/src/labels.js` и правил [ui.md](../specification/ui.md), а не посчитаны тем же кодом.

| Проверка | Что закрепляет |
|---|---|
| `caseLabelFollowsTheSetting` | `dat.pl` подписан по настройке «Названия падежей»: «Dativ množine · дательный, мн. ч.», «дательный, мн. ч.», «Dativ množine», `dat.pl` |
| `caseNameIsRussianWhereverTheCaseIsNamed` | русское название падежа есть у любой падежной пометы: `gen.sg`, `loc.pl`, `nom` |
| `markWithoutCaseHasItsOwnName` | непадежные пометы (`inf`, `praes.1sg`, `nom.sg.вариант`) названы целиком, а не разобраны как падеж |
| `unknownMarkIsShownAsItsCode` | пометы, которой в перечне нет, показывается её код; пометы нет вовсе — «форма» |
| `listSaysByWhichFormAndCaseTheWordWasFound` | строка списка: «нашлось по форме во́дама — дательный падеж, множественное число» |
| `formWithoutMarkIsStillNamedInTheList` | у формы без пометы строка не обрывается на тире |
| `partOfSpeechIsRussianAndUnknownOneIsSilent` | часть речи по-русски; `UNKNOWN` и отсутствие кода не показываются |
| `statusIsSilentOnTheNormOfTheDictionary` | `IMPORTED` не показывается вовсе, «ждёт проверки» и «нет перевода» — показываются |
| `languageGapIsNamedWithItsReason` | языковой пробел назван с причиной; у проверенной статьи текста нет |
| `accentFromOutsideTheDictionaryCarriesLinkToItsSource` | ударение из викисловаря и из HJP несёт имя источника и ссылку на статью — условие лицензии |
| `accentPutByRuleIsCalledAGuessAndTheDictionaryOneIsNotMarked` | тон, выведенный правилом, — «предположительно»; напечатанный в словаре — без пометки |
| `sourceWithoutItsArticleIsNotShownAsLink` | источник есть, а статьи нет — ссылки нет (на сайте так же) |
| `savedSettingIsKeptAndBrokenValueIsTheDefaultOne` | сохранённый выбор подписи читается; чужое значение равно ненастроенному — «по-сербски и по-русски» |
| `rootKindIsRussianAndUnknownOneIsShownAsItsCode` | вид корня по-русски, неизвестный — кодом |

Показ самой карточки (Compose) тестами не закреплён — проверяется руками на устройстве;
тестами закреплено то, что он показывает: подписи, пометки и то, о чём словарь молчит.

Поиск и карточку по готовой выгрузке закрепляет `OfflineDictionaryTest` (8 проверок:
кириллица, латиница, словоформа, перевод подстрокой — и без указателя формы, потому что
объяснять нечего, переводы в списке найденного, парадигма в карточке, неизвестный `id`) —
разбор отличий от сайта в
[../../android/README.md](../../android/README.md), «Поиск на телефоне».

## Что проверяется руками

### Раздача по HTTPS — проверено 30.11.2026

```bash
base=https://recnik.srpski.pasha-home.ru/android-dump
curl -sS -D - -o /dev/null "$base/manifest.json"                     # 200, ETag, Cache-Control
curl -sS -r 100-199 -D - -o /dev/null "$base/dict-0001.sqlite.gz"    # 206, 100 байт
```

Получено: `manifest.json` и `dict-0001.sqlite.gz` отдаются, `sha256` полной выгрузки из
описания совпадает с файлом на ноутбуке, запрос с середины отвечает `206`,
`Content-Encoding` в ответе нет (nginx `.gz` не пережимает), у `manifest.json` строгий
`ETag` и `Cache-Control: no-cache`, у файлов — `Accept-Ranges: bytes`. Сверку хэша и
размера делает и сам перенос — `scripts/upload-dump.sh`, шаг 5
([../implementation/deploy.md](../implementation/deploy.md), «Обновить выгрузку для телефона»).

### На устройстве — ещё не проходило

Устройство — Lenovo Tab P12 (Android 15), подключено по `adb`
([../../android/README.md](../../android/README.md)). Порядок проверки:

1. поставить debug-APK: `cd android && JAVA_HOME=/opt/java/jdk-21 ./gradlew :app:assembleDebug`,
   затем `adb install -r app/build/outputs/apk/debug/app-debug.apk`;
2. **первый запуск без базы**: приложение предлагает скачать, называет размер, показывает
   прогресс; после скачивания слово находится;
3. **поиск без сети**: включить режим полёта — поиск и карточка отвечают так же;
4. **применение цепочки разниц**: собрать на ноутбуке две версии (`:importer:dumpSqlite`
   дважды, между прогонами правка базы), перенести `scripts/upload-dump.sh`, запустить
   обновление на телефоне — версия базы растёт по цепочке, правка видна в карточке;
5. **обрыв связи при скачивании**: выключить сеть посреди скачивания и включить снова —
   файл докачивается с места обрыва, а не начинается заново.

Что из этого увидит человек: на экране планшета появляется приложение, и шаги 3 и 5 требуют
трогать сеть устройства, — поэтому прогон делается с ведома человека, а не в фоне.

## Чего ещё нет

- **Прогона на живом устройстве — ни одного.** Ни один пункт списка выше на Lenovo Tab P12 не
  проходил; тесты на JVM идут на той же сборке SQLite, что в APK, но настоящего телефона
  не заменяют (этап 12 [плана](../plan.md), пункт «Проверка на живом устройстве»).
- **Вида приложения глазами.** Интерфейс не видел никто: ни скриншота, ни запуска на
  устройстве или в эмуляторе. `ScreenUpdateTest` закрепляет **выбор** экрана — какое состояние
  во что переходит, — а не то, как экран выглядит и читается; разметка Compose
  (`MainActivity`) тестами не затронута.
- **Лечения испорченной базы.** Отказ назван — поиск по испорченному файлу отвечает
  `UpdateState.SearchFailed` и причина видна строкой состояния, — но починить нечем:
  «скачать заново» для этого случая на экране нет. `DictionaryStore.installed()` на
  испорченном файле отвечает отказом, а не «базы нет», так что на экран предложения скачать
  приложение само не возвращается. Проверок на это нет ни одной.
- **`DictionaryUpdates` и `DictionaryViewModel`.** Обе опираются на Android — WorkManager и
  `ViewModel`, — а тестам на JVM для этого нужен Robolectric: в проекте он не заведён и своё
  окружение Android качает из сети, а в сеть проверки выгрузки не ходят вовсе — ни
  на стороне сайта, ни на стороне телефона. Поэтому решающая часть вынесена
  туда, где её проверяют без Android: выбор экрана — в `Screen.withUpdate` и
  `Screen.NoDictionary.offer()`, очередь обновлений, запись причины отказа и перевод
  `SQLITE_BUSY` — в `DictionaryStore` и `Sql.readingDictionary`, счёт скачанного — в
  `DictionaryUpdater`, поиск — в `OfflineDictionary`. Непроверенным остаётся переходник:
  условия и метки работ WorkManager, перевод `WorkInfo` в состояние обновления, подписка
  модели на него и перехват отказов в самой модели
  (`DictionaryViewModel.readingDictionary`, выбор текста про недоступный сайт).
- **Сборки выгрузки из Postgres.** `DumpBuilder` — шесть таблиц, материализованные
  колонки через `core/Serbian` — тестом не покрыт: ему нужна живая база. Проверялся он
  прогоном `:importer:dumpSqlite` с замером размера
  ([../implementation/dump.md](../implementation/dump.md), «Замеры»). В тестах разницы
  файлы создаются схемой из `DictionaryDump`, то есть той же, что в выгрузке, а строки
  вписываются вручную; на телефоне DDL в `TestDumps` — **своя копия**, и расхождение её
  со схемой выгрузки тест не поймает.
- **Прочих решений точки входа `BuildDump`.** Пустая разница отменяет новую версию —
  закреплён только признак, на который решение опирается (`identicalDumpsGiveEmptyPatch`);
  само `BuildDump.main` тестом не покрыто, ему нужен Postgres. Правила «прошлая выгрузка
  другой схемы основанием не годится» и «разница больше половины полной не публикуется»
  с 30.11.2026 вынесены в `DumpRelease` и закреплены `DumpReleaseTest`.
- **Цепочки из нескольких разниц подряд.** В `patchChainGivesSameDictionaryAsFullDump`
  цепочка из одной разницы; порядок нескольких проверен только при составлении плана
  (`chainSmallerThanFullIsApplied`), но не при применении.
- **Отката на полную выгрузку — только счёт скачанного.** `DictionaryUpdater.apply` ловит
  отказ `DumpPatch` и качает полную выгрузку; `progressOnlyGrowsWhenPatchTurnsIntoFullDump`
  доводит этот путь до поставленной базы версии 2, но следит за полосой на экране — что к
  концу откат даёт ту же базу, что полная выгрузка, построчно не сверялось.
  При расхождении `sha256` отката нет и в самом коде: файл удаляется,
  обновление кончается ошибкой и повторяется в следующий раз — так записано и в договоре
  ([../specification/dump.md](../specification/dump.md), «Как приложение обновляется»).
- **Настоящего обращения по HTTP.** `HttpDumpServer` с `If-None-Match` и `Range` тестами
  не затронут — в них сайт подменён; заголовки проверены `curl`'ом выше.
- **Замены базы с сохранением истории и избранного.** Проверять пока нечего: истории и
  избранного в приложении нет вовсе (`grep` по `android/` их не находит), пользовательские
  данные отдельной базой — незакрытый пункт задачи. Полная выгрузка при этом готовится в
  отдельном файле и подменяет базу переименованием, то есть соседние файлы каталога не
  трогает.
