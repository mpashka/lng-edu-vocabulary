// Модуль core корневой сборки, собранный для Android: исходники те же, а не копия, —
// вторая реализация языковых правил разошлась бы с первой. Корневая сборка выпускает
// байт-код Java 25, его d8 не принимает, поэтому здесь уровень выпуска свой.
plugins {
    `java-library`
    alias(libs.plugins.android.lint)
    // Lint проверяет API Android только у модулей Android; здесь то же делает animalsniffer.
    alias(libs.plugins.animalsniffer)
}

sourceSets {
    main {
        java.setSrcDirs(listOf("../../core/src/main/java"))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = libs.versions.java.get().toInt()
}

animalsniffer {
    // Записи d8 переписывает сам, java.lang.Record в APK не нужен.
    ignore("java.lang.Record")
}

dependencies {
    signature(variantOf(libs.gummy.bears.api) { classifier("coreLib2"); artifactType("signature") })
}
