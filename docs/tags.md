---
tags: "@tag:meta"
---

# Реестр тэгов

Родительский индекс: [index.md](index.md) ·
Правила: [llm-wiki-tags](https://github.com/mpashka/llm-wiki-tags)

Тэг — короткий slug в kebab-case, записанный токеном `@tag:<slug>`. **Один и тот же тэг
ставится и в коде, и в документации**, чтобы концепт, охватывающий несколько файлов и
папок, находился одним поиском.

## Тэги проекта

| Тэг | Концепт | Где живёт |
|---|---|---|
| `@tag:meta` | Служебные страницы репозитория: индексы, реестр тэгов, соглашения | `docs/*/index.md`, [testing/levels.md](testing/levels.md) |
| `@tag:plan` | План работ и его отметки о выполнении | [plan.md](plan.md) |
| `@tag:source-db` | Исходная sqlite-база словаря и её формат | [implementation/source-db.md](implementation/source-db.md), `importer/SourceReader` |
| `@tag:markup` | Разбор собственной разметки `$TAG#` из поля `xml` исходной базы | `core/MarkupParser`, `core/EntryParser` |
| `@tag:accent` | Ударение: сербские акценты, заударная долгота, разбор и показ | `core/Accent`, `core/Serbian`, `frontend/` |
| `@tag:part-of-speech` | Определение части речи | [implementation/part-of-speech.md](implementation/part-of-speech.md), `core/PartOfSpeechRules` |
| `@tag:word-forms` | Словоформы: правила образования и поиск по ним | [implementation/word-forms.md](implementation/word-forms.md), `core/*Declension`, `core/VerbConjugation` |
| `@tag:word-roots` | Связи слова с русскими, сербскими и историческими корнями: откуда брать, что измерено, что отброшено | [implementation/word-roots-sources.md](implementation/word-roots-sources.md), `backend/PostgresDictionary`, `importer/WiktionaryRoots` (корень и русское слово из викисловаря), `importer/WiktionaryExtract`, `core/WiktionaryParser.descendants`, `word_root` |
| `@tag:wiktionary` | Викисловарь как источник: выгрузка, выписка сербохорватских разделов, разбор шаблонов, перенос ударения с латиницы | [implementation/wiktionary.md](implementation/wiktionary.md), `core/WiktionaryParser`, `importer/Wiktionary*` |
| `@tag:hjp` | Hrvatski jezični portal как источник ударения: разбор ответа, выверенный список, запись в базу | [implementation/sources.md](implementation/sources.md), `importer/HjpAccents`, `V5__hjp_source.sql` |
| `@tag:lesson-findings` | Находки уроков сербского: выверенные ударения словоформ и связи с языками, формат файла и приём в базу | [implementation/sources.md](implementation/sources.md), `importer/LessonFindings`, `importer/src/main/resources/lesson-*.tsv` |
| `@tag:dump` | Выгрузка словаря для телефона: файл SQLite, файл разницы с прошлой версией, описание выгрузок | [specification/dump.md](specification/dump.md), [implementation/dump.md](implementation/dump.md), [implementation/deploy.md](implementation/deploy.md) (перенос), [testing/dump.md](testing/dump.md) (проверки), `importer/dump/`, `scripts/upload-dump.sh` |
| `@tag:android` | Приложение словаря под Android: офлайн-поиск, карточка слова, обновление с сайта | [specification/dump.md](specification/dump.md) (обновление), [specification/ui.md](specification/ui.md) (раздел «Оболочка телефона»), [testing/dump.md](testing/dump.md) (проверки), [../android/README.md](../android/README.md) |
| `@tag:text-coverage` | Прогон живого сербского текста через словарь: подготовка текста, доля найденного, разбор ненайденного по причинам | [testing/text-coverage.md](testing/text-coverage.md), `importer/TextCoverageReport`, `scripts/extract-texts.py` |
| `@tag:import` | Конвертация исходной базы в целевую | `importer/`, [testing/rules-reports.md](testing/rules-reports.md) |
| `@tag:llm` | Пополнение словаря через LLM | [implementation/llm.md](implementation/llm.md), `importer/llm` (клиент Chat Completions), `importer/RootReferenceRun` (прогон по набору для сверки), `llm-providers.properties` |
| `@tag:book-import` | Импорт книги и двуязычный перевод | пока только план, этап 11 |
| `@tag:feedback` | Обращение к разработчику: кнопки в шапке, журнал действий, состояние в issue | [specification/ui.md](specification/ui.md), `frontend/feedback.js`, `frontend/activity.js`, `frontend/components/FeedbackButtons.vue` |
| `@tag:deploy` | Выкладка на сервер: сборка одного артефакта, окружение, перенос данных | [implementation/deploy.md](implementation/deploy.md), `backend/ShellController`, `scripts/upload-data.sh`, `scripts/upload-dump.sh`, `home-infra @/docs/apps/vocabulary.md` |
| `@tag:secrets` | Секреты вне git: `secrets.properties`, его шаблон и потребители | [README.md](../README.md), `secrets.properties.template`, `application.yaml`, `importer/Secrets`, `importer/MigrateToPostgres` |

Заводя новый тэг — добавь строку в эту таблицу **до** того, как поставишь токен.
Тэг — для сквозного концепта, а не для разовой детали.

## Формат тэга

Slug'и — строчные, в kebab-case (`[a-z0-9-]+`), при желании иерархические через `/`
(`@tag:word-forms/nouns`); поиск по родителю находит и потомков. Один и тот же токен
`@tag:<slug>` ставится и в коде, и в документации.

- **Документация** (`.md`): в **YAML front matter** в самом верху файла, поле `tags`
  со списком токенов через пробел; для директории — во front matter её `index.md`,
  и те же тэги стоят у страницы каталога (`README.md`), где лежит само описание.
  Тэг, относящийся только к одному разделу, можно поставить строкой `@tag:<slug>`
  в теле рядом с этим разделом.

  ```markdown
  ---
  tags: "@tag:accent @tag:word-forms"
  ---
  ```

- **Код**: комментарий в синтаксисе языка с токеном, прямо над элементом. Тэг может
  маркировать **пакет**, **файл**, **класс** (или его аналог) либо **метод/функцию**.
  Куда именно в Java, JavaScript и Vue — [CODE_REQUIREMENTS.md](CODE_REQUIREMENTS.md).
- **Несколько тэгов**: через пробел — `@tag:accent @tag:word-forms`.

## Раскладка документации

Страница относится ровно к одному из трёх деревьев: `specification/` (как словарь
выглядит снаружи), `implementation/` (как устроен внутри), `testing/` (как проверяется).
Рабочие файлы задач — `requests/<задача>/`.

🚨 **`index.md` — только оглавление каталога**: front matter с тэгами, ссылка на родителя,
описание в 2–3 строки и по строке на каждый файл и подкаталог — и ничего больше. Само
описание каталога живёт на его странице: у модуля кода это `README.md`
([core](../core/README.md), [backend](../backend/README.md), [importer](../importer/README.md),
[frontend](../frontend/README.md), [android](../android/README.md)), в деревьях `docs/` —
отдельная страница по смыслу ([testing/levels.md](testing/levels.md)). Таблица, блок кода и
разделы `##` в оглавлении — признак того, что текст пора вынести на страницу.

## Поиск

```bash
grep -rn "@tag:<slug>" .                      # все места тэга и его потомков
grep -oE "@tag:[a-z0-9/-]+" path/to/file      # тэги файла
grep -rhoE "@tag:[a-z0-9/-]+" . | sort -u     # все тэги репозитория
```
