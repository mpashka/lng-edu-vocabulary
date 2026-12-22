---
tags: "@tag:word-forms @tag:word-roots @tag:accent"
---

# Бэкенд

Spring Boot на Java 25: REST API словаря на `http://localhost:8180`, данные из Postgres.
Родитель: [../docs/index.md](../docs/index.md).

- [README.md](README.md) — страница модуля: что в каком классе, запуск, сборка для сервера
- [build.gradle.kts](build.gradle.kts) — сборка; `bootJar` забирает внутрь и веб-оболочку
- `src/` — исходники (`main/java/org/mpashka/vocabulary/backend/`), настройки
  (`application.yaml`) и миграции схемы (`db/migration/`)
