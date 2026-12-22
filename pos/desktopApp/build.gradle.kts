import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

// Compose Desktop needs Java 17+ bytecode; the build JDK may be newer.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Skiko natives for the OS that runs or packages the build.
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)

    // Shared business rules, PIN verification and the Desktop Room JVM persistence used by the use cases.
    implementation(project(":pos-domain"))
    implementation(project(":pos-sync-protocol"))
    // Printer contracts, POS-5890A profile and the shared ESC/POS encoder.
    implementation(project(":pos-hardware-api"))
    implementation(project(":desktop-data"))
    // DesktopPosDatabase extends RoomDatabase, so Room types must be on this module's compile classpath.
    implementation(libs.androidx.room.runtime)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    // The sync pipeline classifies Device API failures by HttpException, like Mobile PosSyncPipeline.
    implementation(libs.retrofit)
    // Windows DPAPI for device tokens (Crypt32Util). Linux uses the secret-tool process instead.
    implementation(libs.jna)
    implementation(libs.jna.platform)

    testImplementation(libs.junit)
    // Encodes real Argon2id PIN hashes in tests; production code only verifies them via :pos-sync-protocol.
    testImplementation(libs.bouncycastle.provider)
    // Device API enrollment tests run against a local MockWebServer.
    testImplementation(libs.mockwebserver)
    testImplementation(libs.okhttp)
}

// Training mode seeds from Mobile's template asset so both apps train on the same demo catalog.
tasks.processResources {
    from("../app/src/main/assets/pos-training-bootstrap.json")
}

// Desktop payloads are compared byte for byte with Mobile's M1 golden files (read-only, never copied).
tasks.test {
    inputs.dir("../app/src/test/resources/golden/outbox")
}

compose.desktop {
    application {
        mainClass = "io.github.alexistrejo.pimienta.pos.desktop.MainKt"
        // Skiko loads native libraries; newer JDKs warn unless native access is granted.
        jvmArgs += listOf("--enable-native-access=ALL-UNNAMED")

        // Native installers; jpackage only builds formats for the OS it runs on.
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Msi, TargetFormat.Exe)
            packageName = "PimientaPOS"
            packageVersion = "1.0.0"
            description = "Pimienta POS Desktop"
            vendor = "Pimienta Alimentos"

            linux {
                packageName = "pimienta-pos-desktop"
                menuGroup = "Office"
                shortcut = true
            }
            windows {
                menuGroup = "Pimienta Alimentos"
                shortcut = true
                dirChooser = true
                // Stable id so future MSI versions upgrade in place instead of installing side by side.
                upgradeUuid = "6f1c2a3e-9b4d-4c7a-8e21-5d3f0b9a7c14"
            }
        }
    }
}
