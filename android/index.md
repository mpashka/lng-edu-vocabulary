---
tags: "@tag:android @tag:dump"
---

# Приложение Android

Словарь на телефоне: поиск и карточка без сети, база скачивается с сайта и обновляется
разницей или целиком. Отдельная сборка Gradle со своей обёрткой — корневой сборке бэкенда
Android SDK не нужен. Родитель: [../docs/index.md](../docs/index.md).

- [README.md](README.md) — страница приложения: сборка и проверка, модули, что показывают
  список и карточка, обновление на живом словаре, поиск, ключ подписи, распространение,
  версии сборки
- [build.gradle.kts](build.gradle.kts), [settings.gradle.kts](settings.gradle.kts) —
  корень отдельной сборки
- [gradle.properties](gradle.properties) — настройки сборки
- `gradle/` — обёртка Gradle и каталог версий (`libs.versions.toml`)
- `core/` — исходники корневого [../core/](../core/README.md), собранные уровнем выпуска Java 17
- `dictionary/` — словарь без зависимостей от Android (Kotlin, JVM): поиск, карточка,
  применение разницы, обновление с сайта
- `app/` — само приложение: Compose, WorkManager, соединение с базой
