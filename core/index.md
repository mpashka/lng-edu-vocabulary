---
tags: "@tag:markup @tag:accent @tag:part-of-speech @tag:word-forms @tag:wiktionary"
---

# Ядро словаря

Модель словаря, разбор исходной разметки и языковые правила; ни Spring, ни базы, ни сети.
Родитель: [../docs/index.md](../docs/index.md).

- [README.md](README.md) — страница модуля: разбор разметки, ударение, языковые правила,
  словоформы и почему здесь нельзя API новее Java 17
- [build.gradle.kts](build.gradle.kts) — сборка уровнем выпуска Java 17 и animalsniffer
  с сигнатурой Android 26
- `src/` — исходники (`main/java/org/mpashka/vocabulary/core/`) и 143 проверки в `test/java/`
