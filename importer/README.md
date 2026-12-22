---
tags: "@tag:import @tag:dump @tag:source-db @tag:wiktionary @tag:hjp @tag:lesson-findings"
---

# Перенос данных и отчёты

Оглавление каталога: [index.md](index.md) · Родительский индекс:
[../docs/index.md](../docs/index.md) ·
Прогоны и их числа: [../docs/testing/rules-reports.md](../docs/testing/rules-reports.md)

Конвертация исходной sqlite-базы в Postgres и отчёты о качестве правил. Исходная база
открывается **только на чтение** — это чужой файл из Android-приложения.

Код: `src/main/java/org/mpashka/vocabulary/importer/`.

## Перенос

- `SourceReader.java` — последовательное чтение всех статей исходной базы
- `MigrateToPostgres.java` — перенос словаря в Postgres, `./gradlew :importer:migrate`
  (схема — [db-schema.md](../docs/implementation/db-schema.md))
- `Homonyms.java` — разделение омонимов, упакованных исходной базой в одну строку;
  ударение каждого восстанавливается из разметки
- `WordForms.java` — сборка словоформ для указателя поиска: порождаются только буквы,
  без ударения

## Викисловарь

Устройство и выгрузка — [wiktionary.md](../docs/implementation/wiktionary.md).

- `WiktionaryPages.java` — последовательное чтение страниц выгрузки (`.bz2`) и выписки (`.gz`)
- `WiktionaryExtract.java` — выписка сербохорватских разделов,
  `./gradlew :importer:wiktionaryExtract`
- `WiktionaryAccentReport.java` — сверка ударений викисловаря с базой, ничего не меняя,
  `./gradlew :importer:runWiktionaryAccents`
- `WiktionaryAccents.java` — запись ударений викисловаря в базу после переноса, расхождения —
  в `discrepancy`, `./gradlew :importer:wiktionaryAccents`
- `WiktionaryPartsOfSpeech.java` — часть речи из викисловаря словам с `UNKNOWN`, с замером
  точности тем же прогоном, `./gradlew :importer:wiktionaryPartsOfSpeech`
- `WiktionaryMatch.java` — сопоставление наших слов и форм со словами викисловаря, общее у
  сверки и записи
- `HjpAccents.java` — ударение заглавного слова из hjp.znanje.hr по выверенному списку
  `src/main/resources/hjp-accents.tsv`, `./gradlew :importer:hjpAccents`
  ([sources.md](../docs/implementation/sources.md), «hjp.znanje.hr»)
- `AccentNotFound.java` — отметка «ударение искали и не нашли» по выверенному списку
  `src/main/resources/accent-not-found.tsv`, `./gradlew :importer:accentNotFound`
- `HeadwordForms.java` — заглавная форма слова по буквам и номеру омонима, общее у
  выверенных списков; `TsvRows.java` — чтение выверенного файла с проверкой строк
- `TargetDatabase.java` — подключение к Postgres из `secrets.properties`, общее у переноса и отчётов

## Находки уроков

Формат файлов и правила приёма — [sources.md](../docs/implementation/sources.md),
«Находки уроков».

- `LessonFindingsParser.java` — разбор и проверка `src/main/resources/lesson-accents.tsv` и
  `lesson-roots.tsv`; тесты — `src/test/java/.../LessonFindingsParserTest.java`
- `LessonFindings.java` — запись ударений словоформ и связей с языками,
  `./gradlew :importer:lessonFindings`

## Выгрузка для телефона

Устройство и замеры — [dump.md](../docs/implementation/dump.md), договор с приложением —
[specification/dump.md](../docs/specification/dump.md). Пакет `dump/`:

- `DictionaryDump.java` — схема файла выгрузки и `meta`
- `DumpBuilder.java` — Postgres → полная выгрузка
- `DumpPatch.java` — две выгрузки → файл разницы
- `DumpDirectory.java` — имена файлов, сжатие, `manifest.json`
- `BuildDump.java` — точка входа, `./gradlew :importer:dumpSqlite`

Тесты — `src/test/java/.../dump/`: разница (добавление, правка, удаление, применение даёт ту
же базу) и каталог выгрузок; на файлах, которые тест создаёт сам, без Postgres.

## Отчёты о качестве правил

Печатают сводку в консоль, ничего не меняя. Что и с чем сверяется и какая точность
достигнута — [rules-reports.md](../docs/testing/rules-reports.md).

- `PartOfSpeechReport.java` — часть речи вслепую, `./gradlew :importer:run`
- `NounFormsReport.java` — родительный падеж, `./gradlew :importer:runNounForms`
- `VerbFormsReport.java` — настоящее время, `./gradlew :importer:runVerbForms`
- `AdjectiveFormsReport.java` — формы родов, `./gradlew :importer:runAdjectiveForms`
