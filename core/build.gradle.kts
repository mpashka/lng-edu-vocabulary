// Модель словаря, разбор исходной разметки, правила частей речи и словоформ.
// Модуль без внешних зависимостей — только стандартная библиотека Java.
//
// 🚨 Эти же исходники собираются для телефона (android/core) и живут там с API 26, поэтому API
// новее здесь брать нельзя, и проверяется это тут же, в `:core:check`, — чтобы о поломке узнала
// задача, которая правит core, а не тот, кто потом собирает android/. Проверок две:
//
// - уровень выпуска Java 17 — то же, что в android/core: `List.getFirst` и прочее из поздних
//   выпусков не компилируется;
// - animalsniffer с сигнатурой Android 26 — то, что в Java 17 есть, а на телефоне нет
//   (`Matcher.results`, `HexFormat`). Он читает байт-код, а ASM в нём не знает выпусков
//   новее — уровень выпуска 17 нужен и для этого.
plugins {
    alias(libs.plugins.animalsniffer)
}

tasks.named<JavaCompile>("compileJava") {
    options.release = libs.versions.coreJava.get().toInt()
}

animalsniffer {
    // Записи d8 переписывает сам, java.lang.Record в APK не нужен.
    ignore("java.lang.Record")
}

dependencies {
    signature(variantOf(libs.gummy.bears.api) { classifier("coreLib2"); artifactType("signature") })
}
