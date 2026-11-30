import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Ключ подписи живёт на диске только пока идёт подпись: его раскладывает задача перед проверкой
// подписи и убирает задача после упаковки. В /tmp файл оставался до конца жизни демона Gradle,
// то есть ключ лежал открытым дольше сборки.
val keystoreBase64 = providers.environmentVariable("VOCABULARY_KEYSTORE_B64")
val keystoreOnDisk = layout.buildDirectory.file("signing/vocabulary-release.p12")

val writeReleaseKeystore by tasks.registering {
    val target = keystoreOnDisk
    val secret = keystoreBase64
    onlyIf { secret.isPresent && secret.get().isNotBlank() }
    outputs.upToDateWhen { false }
    doLast {
        val file = target.get().asFile
        file.parentFile.mkdirs()
        Files.deleteIfExists(file.toPath())
        Files.createFile(file.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        file.writeBytes(Base64.getDecoder().decode(secret.get()))
    }
}

/** Уборка идёт и за самой раскладкой: ключ, разложенный вызовом задачи вручную, тоже не остаётся. */
val eraseReleaseKeystore by tasks.registering {
    val target = keystoreOnDisk
    outputs.upToDateWhen { false }
    doLast {
        Files.deleteIfExists(target.get().asFile.toPath())
    }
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
            // (secrets/vocabulary.yml) отдаёт VOCABULARY_KEYSTORE_B64, VOCABULARY_KEYSTORE_PASSWORD
            // и VOCABULARY_KEY_ALIAS. Пароль у хранилища и у ключа один: keytool создавал их
            // одной командой, поэтому keyPassword — та же переменная, а не недостающая четвёртая.
            // Без переменных release собирается неподписанным, а не падает.
            if (keystoreBase64.isPresent && keystoreBase64.get().isNotBlank()) {
                storeFile = keystoreOnDisk.get().asFile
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

// Задачи подписи заводит AGP, поэтому обвязка ключа вешается на них по имени, когда они появятся.
// finalizedBy ставит уборку после каждой из них — ключ не исчезнет между проверкой подписи и
// упаковкой (проверено прогоном `:app:assembleRelease`: уборка идёт последней).
val signingTasks = setOf("validateSigningRelease", "signRelease", "packageRelease", "packageReleaseBundle")

tasks.configureEach {
    if (name in signingTasks) {
        dependsOn(writeReleaseKeystore)
        finalizedBy(eraseReleaseKeystore)
    }
}

writeReleaseKeystore { finalizedBy(eraseReleaseKeystore) }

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
