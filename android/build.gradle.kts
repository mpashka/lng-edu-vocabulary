// Kotlin в AGP 9 встроенный (плагин org.jetbrains.kotlin.android не применяется); версию
// компилятора задаёт объявление kotlin.jvm ниже — сама AGP тянет более старую.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.lint) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.animalsniffer) apply false
}
