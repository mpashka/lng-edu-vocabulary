---
tags: "@tag:import @tag:dump @tag:source-db @tag:wiktionary @tag:hjp @tag:lesson-findings"
---

# Перенос данных и отчёты

Конвертация исходной sqlite-базы в Postgres, пополнение из внешних источников, выгрузка для
телефона и отчёты о качестве правил. Родитель: [../docs/index.md](../docs/index.md).

- [README.md](README.md) — страница модуля: перенос, викисловарь, находки уроков, выгрузка,
  отчёты — класс за классом вместе с командами запуска
- [build.gradle.kts](build.gradle.kts) — сборка и задачи прогонов (`migrate`, `dumpSqlite`,
  отчёты)
- `src/` — исходники (`main/java/org/mpashka/vocabulary/importer/`), выверенные списки
  (`main/resources/*.tsv`) и тесты выгрузки (`test/java/.../dump/`)
