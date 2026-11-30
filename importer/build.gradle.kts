// Конвертация исходной sqlite-базы словаря в целевую Postgres.
plugins {
    application
}

dependencies {
    implementation(project(":core"))
    implementation(rootProject.libs.sqlite.jdbc)
    implementation(rootProject.libs.postgresql)
    implementation(rootProject.libs.commons.compress)
    implementation(rootProject.libs.jackson.databind)
}

application {
    // Отчёт о качестве правил определения части речи: ./gradlew :importer:run
    mainClass = "org.mpashka.vocabulary.importer.PartOfSpeechReport"
}

// Отчёт о качестве правил склонения существительных.
tasks.register<JavaExec>("runNounForms") {
    group = "application"
    description = "Сверяет порождённый родительный падеж с указанным в исходной базе"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.NounFormsReport"
}

// Отчёт о качестве правил спряжения глаголов.
tasks.register<JavaExec>("runVerbForms") {
    group = "application"
    description = "Сверяет порождённое настоящее время с указанным в исходной базе"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.VerbFormsReport"
}

// Отчёт по формам прилагательных.
tasks.register<JavaExec>("runAdjectiveForms") {
    group = "application"
    description = "Показывает, сколько форм родов есть готовыми и что добирают правила"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.AdjectiveFormsReport"
}

// Перенос словаря из sqlite в Postgres (этап 5).
tasks.register<JavaExec>("migrate") {
    group = "application"
    description = "Переносит словарь из исходной sqlite-базы в Postgres"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.MigrateToPostgres"
}

// Выписка сербохорватских разделов из выгрузки викисловаря (этап 6).
tasks.register<JavaExec>("wiktionaryExtract") {
    group = "application"
    description = "Выписывает сербохорватские разделы из выгрузки викисловаря в .data/wiktionary"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.WiktionaryExtract"
    maxHeapSize = "1g"
}

// Сверка ударений викисловаря с нашей базой (этап 6, задача lev-79).
tasks.register<JavaExec>("runWiktionaryAccents") {
    group = "application"
    description = "Сверяет ударения викисловаря с выписанными в старом словаре и проверяет гипотезу о тильде"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.WiktionaryAccentReport"
    maxHeapSize = "2g"
}

// Запись ударений викисловаря в базу — после переноса (этап 6, задача lev-79).
tasks.register<JavaExec>("wiktionaryAccents") {
    group = "application"
    description = "Записывает ударения викисловаря в базу; расхождения — в discrepancy"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.WiktionaryAccents"
    maxHeapSize = "2g"
    mustRunAfter("migrate", "wiktionaryPartsOfSpeech")
    // Уборка прошлого прогона сбрасывает все ударения WIKTIONARY, и уроков тоже — урок пишется заново.
    finalizedBy("lessonFindings")
}

// Связь слова с праславянским корнем и русским словом — после переноса (этап 16, задача lev-64).
tasks.register<JavaExec>("wiktionaryRoots") {
    group = "application"
    description = "Записывает в word_root праславянский корень и русское слово со страницы корня"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.WiktionaryRoots"
    maxHeapSize = "2g"
    mustRunAfter("migrate", "wiktionaryAccents")
    // Уборка прошлого прогона снимает все связи WIKTIONARY, и уроков тоже — урок пишется заново.
    // Русский викисловарь сверяет свои строки с этими, поэтому пересчитывается следом.
    finalizedBy("lessonFindings", "ruWiktionaryRoots")
}

// Выписка южнославянских статей и шаблонов этимологии из выгрузки русского викисловаря (lev-64).
tasks.register<JavaExec>("ruWiktionaryExtract") {
    group = "application"
    description = "Выписывает южнославянские статьи и шаблоны этимологии русского викисловаря в .data/wiktionary"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.RuWiktionaryExtract"
    maxHeapSize = "1g"
}

// Связь с русским словом и праформами из русского викисловаря — после англоязычного (этап 16, lev-64).
tasks.register<JavaExec>("ruWiktionaryRoots") {
    group = "application"
    description = "Записывает в word_root русское слово и праформы из этимологии русского викисловаря"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.RuWiktionaryRoots"
    maxHeapSize = "2g"
    // Повтор связи, уже записанной другим источником, узнаётся по чужим строкам — они должны быть на месте.
    mustRunAfter("migrate", "wiktionaryRoots", "lessonFindings")
}

// Отчёт о покрытии связями с другими языками: что в word_root, потолок викисловаря, остаток для модели.
tasks.register<JavaExec>("runRootCoverage") {
    group = "application"
    description = "Считает покрытие слов связью с другими языками, ничего не меняя"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.RootCoverageReport"
    maxHeapSize = "2g"
}

// Часть речи из викисловаря словам, у которых правила её не определили — до записи ударений.
tasks.register<JavaExec>("wiktionaryPartsOfSpeech") {
    group = "application"
    description = "Определяет часть речи по викисловарю там, где правила не справились"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.WiktionaryPartsOfSpeech"
    maxHeapSize = "2g"
    mustRunAfter("migrate")
}

// Ударение заглавного слова из hjp.znanje.hr по выверенному списку — после викисловаря.
tasks.register<JavaExec>("hjpAccents") {
    group = "application"
    description = "Записывает ударения HJP из importer/src/main/resources/hjp-accents.tsv"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.HjpAccents"
    mustRunAfter("migrate", "wiktionaryAccents")
    // Уборка прошлого прогона сбрасывает все ударения HJP, и уроков тоже — урок пишется заново.
    finalizedBy("lessonFindings")
}

// Покрытие живого сербского текста словарём (этап 17, задача lev-66).
// Тексты готовит scripts/extract-texts.py.
tasks.register<JavaExec>("runTextCoverage") {
    group = "application"
    description = "Считает, какую долю слов живого текста словарь находит, и разбирает остальное"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.TextCoverageReport"
    maxHeapSize = "2g"
}

// Находки уроков сербского: ударения словоформ и связи с языками — последними (задача lev-525).
tasks.register<JavaExec>("lessonFindings") {
    group = "application"
    description = "Записывает находки уроков из importer/src/main/resources/lesson-*.tsv"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.LessonFindings"
    mustRunAfter("migrate", "wiktionaryAccents", "hjpAccents", "wiktionaryRoots")
}

// Отметка «ударение искали и не нашли» по выверенному списку — после всех шагов ударения (lev-79).
tasks.register<JavaExec>("accentNotFound") {
    group = "application"
    description = "Отмечает формы из importer/src/main/resources/accent-not-found.tsv: ударение искали и не нашли"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.AccentNotFound"
    mustRunAfter("migrate", "wiktionaryAccents", "hjpAccents", "lessonFindings")
}

// Прогон модели по набору для сверки связи с корнями (этап 16, lev-64): мерки — docs/implementation/llm.md.
tasks.register<JavaExec>("runRootReference") {
    group = "application"
    description = "Спрашивает модель о словах набора root-reference.tsv и сверяет ответы; --args=\"<поставщик> <модель>\""
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.RootReferenceRun"
}

// Выгрузка словаря для телефона: полная, разница с прошлой и описание выгрузок (задача lev-427).
tasks.register<JavaExec>("dumpSqlite") {
    group = "application"
    description = "Собирает выгрузку словаря для Android в .data/android-dump"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "org.mpashka.vocabulary.importer.dump.BuildDump"
    mustRunAfter("migrate", "wiktionaryAccents", "hjpAccents", "lessonFindings")
}
