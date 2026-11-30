// Сборка Android отдельная от корневой: иначе сборке бэкенда понадобился бы Android SDK.
// core       — исходники корневого core, собранные уровнем Java 17 для d8
// dictionary — словарь без Android: база, поиск, карточка, обновление (проверяется на JVM)
// app        — приложение: интерфейс, фоновое обновление
pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "lng-edu-vocabulary-android"

include("core", "dictionary", "app")
