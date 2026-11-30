import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.mpashka.vocabulary.android"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "org.mpashka.vocabulary"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.compileSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        create("release") {
            // Ключ приезжает переменными окружения из vault: `cfg secret run vocabulary-android`
            // (secrets/vocabulary.yml). Файла хранилища на диске нет — он раскладывается на
            // время сборки; без переменных release собирается неподписанным, а не падает.
            val keystoreBase64 = System.getenv("VOCABULARY_KEYSTORE_B64")
            if (!keystoreBase64.isNullOrBlank()) {
                val keystore = File.createTempFile("vocabulary-release", ".p12")
                keystore.deleteOnExit()
                keystore.writeBytes(Base64.getDecoder().decode(keystoreBase64))
                storeFile = keystore
                storePassword = System.getenv("VOCABULARY_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("VOCABULARY_KEY_ALIAS")
                keyPassword = System.getenv("VOCABULARY_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        // core пользуется Optional, стримами и java.time — на minSdk 26 их даёт desugaring.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        // NewApi проверяется и в core: его исходники писались под Java 25, а не под Android.
        checkDependencies = true
    }
}

dependencies {
    implementation(project(":dictionary"))
    implementation(libs.androidx.sqlite.bundled)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
}
