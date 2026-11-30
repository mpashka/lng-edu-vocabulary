import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Словарь на телефоне без зависимостей от Android: открытие базы, поиск, карточка,
// обновление с сайта. Поэтому проверяется тестами на JVM с той же SQLite, что в APK.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.lint)
    // Lint проверяет API Android только у модулей Android; здесь то же делает animalsniffer.
    alias(libs.plugins.animalsniffer)
}

java {
    targetCompatibility = JavaVersion.toVersion(libs.versions.java.get())
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(libs.versions.java.get())
    }
}

dependencies {
    signature(variantOf(libs.gummy.bears.api) { classifier("coreLib2"); artifactType("signature") })
    api(project(":core"))
    api(libs.androidx.sqlite)
    // Соединение только на чтение открывается флагом, которого нет у общего SQLiteDriver,
    // поэтому каталог словаря знает про сборку SQLite, которая едет в APK.
    api(libs.androidx.sqlite.bundled)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
}
