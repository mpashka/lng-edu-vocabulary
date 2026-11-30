---
tags: "@tag:meta"
---

# Документация

Электронный словарь сербского языка. Общее описание и первый запуск — в
[README.md](../README.md), инструкции для агента — в [AGENTS.md](../AGENTS.md).

Документация ведётся по соглашению [llm-wiki-tags](https://github.com/mpashka/llm-wiki-tags):
вики с `index.md` в каждой значимой директории плюс тэги `@tag:<slug>`, связывающие код
и документацию поперёк дерева.

## Страницы

- [plan.md](plan.md) — план работ по проекту, отмечается по ходу выполнения
- [tags.md](tags.md) — реестр тэгов
- [CODE_REQUIREMENTS.md](CODE_REQUIREMENTS.md) — требования к коду словаря и куда ставить тэги в коде

## Поддиректории

- [specification/](specification/index.md) — как словарь выглядит снаружи: что он умеет,
  REST API
- [implementation/](implementation/index.md) — как он устроен внутри: окружение, схема базы,
  правила разбора, источники сведений, работа с моделями
- [testing/](testing/index.md) — как он проверяется: модульные тесты и прогоны правил
  на всей исходной базе
- [requests/](requests/index.md) — исходные постановки задач от пользователя

## Код

- [../core/index.md](../core/index.md) — модель словаря, разбор разметки, правила частей речи
  и словоформ
- [../importer/index.md](../importer/index.md) — конвертация исходной базы в целевую и отчёты
  о качестве правил
- [../backend/index.md](../backend/index.md) — Spring Boot: REST API, поиск
- [../frontend/index.md](../frontend/index.md) — веб-фронтенд на Vue
- [../android/index.md](../android/index.md) — приложение Android: поиск без сети, обновление
  базы с сайта
