# lng-edu-vocabulary — электронный словарь сербского языка

Поиск слова по любой его словоформе, ударение у заглавного слова и форм, значения
раздельно, примеры употребления, связь с корнями. Данные — сербско-русский словарь на
45 633 статьи, перенесённый в Postgres; сверху Spring Boot и веб-оболочка на Vue.

Репозиторий — [`mpashka/lng-edu-vocabulary`](https://github.com/mpashka/lng-edu-vocabulary):
ошибки и пожелания идут в его issue, в том числе кнопками со страницы словаря.

Работающий словарь — **<https://recnik.srpski.pasha-home.ru>** (открыт всем; как он туда
попадает — [docs/implementation/deploy.md](docs/implementation/deploy.md)).

- Что словарь умеет — [docs/specification/dictionary.md](docs/specification/dictionary.md)
- Как устроен — [docs/implementation/index.md](docs/implementation/index.md)
- План работ — [docs/plan.md](docs/plan.md)
- Инструкции для ИИ-агента — [AGENTS.md](AGENTS.md)

## Модули

- [core/](core/README.md) — модель словаря, разбор разметки, правила частей речи
  и словоформ
- [importer/](importer/README.md) — конвертация исходной базы в целевую, пополнение из
  внешних источников, выгрузка для телефона и отчёты о качестве правил
- [backend/](backend/README.md) — Spring Boot: REST API, поиск
- [frontend/](frontend/README.md) — веб-оболочка на Vue
- [android/](android/README.md) — приложение Android: поиск без сети, обновление
  базы с сайта

## Что нужно на машине

Java 25 (`/opt/java/jdk-25`), Node.js 22, PostgreSQL 18 на порту 5432. Gradle отдельно
ставить не надо — в репозитории лежит обёртка. Подробности локального окружения —
[docs/implementation/development.md](docs/implementation/development.md).

## Секреты

**Пароля в репозитории нет.** Настройки подключения к базе и ключи к языковым моделям лежат в файле `secrets.properties` в корне репозитория. Этот файл закрыт
`.gitignore`; в git едет только шаблон
[`secrets.properties.template`](secrets.properties.template) с описанием ключей.

Первый шаг после клонирования:

```bash
cp secrets.properties.template secrets.properties
```

Дальше вписать значения:

| Ключ | Что вписать |
|---|---|
| `vocabulary.db.url` | адрес базы; для локальной разработки `jdbc:postgresql://localhost:5432/vocabulary` |
| `vocabulary.db.username` | роль в Postgres, под которой работает словарь — `vocabulary` |
| `vocabulary.db.password` | **пароль этой роли**; тот, что задан при её создании |
| `vocabulary.llm.openai.api-key` | ключ OpenAI; пусто — берётся переменная окружения `OPENAI_API_KEY` |
| `vocabulary.llm.yandex.api-key` | API-ключ или IAM-токен Yandex AI Studio; пусто — переменная `YANDEX_API_KEY` |

Роль и база заводятся один раз:

```bash
sudo -u postgres createuser --pwprompt vocabulary
sudo -u postgres createdb --owner vocabulary vocabulary
```

Пароль, который спросит `createuser`, и попадает в `vocabulary.db.password`. Схему
накатывать не нужно: миграции Flyway применяются при запуске бэкенда.

Файл читают оба потребителя, и оба ищут его **в корне репозитория**: бэкенд — через
`spring.config.import` в `application.yaml`, конвертер данных — сам при запуске. Поэтому
всё запускаемое стартует из корня (`workingDir` задан в корневом `build.gradle.kts`).

Заводя новый секрет, добавляйте ключ **и в шаблон, с описанием** — иначе о нём узнает
только тот, у кого уже есть заполненный файл. Значения в шаблон не пишутся никогда.

## Запуск

Наполнить базу словарём (один раз, ~45 тыс. статей):

```bash
./gradlew :importer:migrate
```

Дальше две команды в разных терминалах:

```bash
./gradlew :backend:bootRun          # http://localhost:8180
cd frontend && npm install && npm run dev   # http://localhost:8181
```

Словарь открывается на `http://localhost:8181`. Что делать, если не стартует, —
[docs/implementation/development.md](docs/implementation/development.md), раздел
«Если не запускается».

## Проверка

```bash
./gradlew build                     # сборка, 143 теста ядра и 46 тестов конвертера
./gradlew :importer:run             # прогон правил части речи на всей исходной базе
cd frontend && npm test             # преобразование кириллицы в латиницу
```

Что чем проверяется — [docs/testing/levels.md](docs/testing/levels.md).

## Приложение Android

Своя сборка Gradle в `android/` со своей обёрткой; корневой сборке Android SDK не нужен.
`JAVA_HOME` задаётся явно: по умолчанию на машине JDK 8, а Gradle 9 требует 17+. Путь к SDK —
`android/local.properties` (`sdk.dir=/opt/java/impl/android-sdk`), файл вне git.

```bash
cd android
JAVA_HOME=/opt/java/jdk-21 ./gradlew :dictionary:check :core:check   # тесты на JVM
JAVA_HOME=/opt/java/jdk-21 ./gradlew :app:assembleDebug              # app/build/outputs/apk/debug/app-debug.apk

# подписанная сборка: ключ приезжает из vault, на диске живёт только пока идёт подпись
cfg secret run vocabulary-android -- env JAVA_HOME=/opt/java/jdk-21 ./gradlew :app:assembleRelease
# app/build/outputs/apk/release/app-release.apk, отпечаток сертификата SHA-256 3E:6F:DC:D5:…:3C:DE
```

Ключ подписи лежит в `~/Projects/home/secrets/vocabulary.yml` (`ansible-vault`), выдача —
рецепт `vocabulary-android` в `configs @/services/secret-env.yml`. Файл хранилища Gradle
раскладывает в `android/app/build/signing/` правами только владельцу и убирает сразу после
упаковки — устройство в [android/README.md](android/README.md), раздел «Ключ подписи — только
на время подписи». Без переменных окружения
`assembleRelease` собирает **неподписанный** APK, а не падает. 🚨 Сертификат релиза не тот, что
у отладочной сборки: отладочное приложение с устройства перед установкой релизного надо удалить.

Базы в APK нет: при первом запуске телефон скачивает её с сайта, потом обновляется разницей
или целиком. Описание выгрузок — <https://recnik.srpski.pasha-home.ru/android-dump/manifest.json>,
договор с телефоном — [docs/specification/dump.md](docs/specification/dump.md), устройство
приложения — [android/README.md](android/README.md).

Новая выгрузка собирается на ноутбуке из локальной базы и переносится на сервер:

```bash
JAVA_HOME=/opt/java/jdk-25 ./gradlew :importer:dumpSqlite             # в .data/android-dump/
VOCABULARY_SERVER=ubuntu@92.5.226.36 ./scripts/upload-dump.sh
```

Подробности обоих шагов — [docs/implementation/deploy.md](docs/implementation/deploy.md),
раздел «Обновить выгрузку для телефона».
