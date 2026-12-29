import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    // Holders persist their drafts as @Serializable snapshots, like Mobile.
    alias(libs.plugins.kotlin.serialization)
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
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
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

// Single source for the installer version, the S3 release key, and the version shown in the UI.
// Bump desktopVersionCode (required) and adjust desktopVersionName before a Desktop change should ship.
val desktopVersionName = "1.0.1"
val desktopVersionCode = 2

// Writes build-info.properties (Desktop's BuildConfig.VERSION_NAME / VERSION_CODE).
val generateBuildInfo by tasks.registering {
    val output = layout.buildDirectory.dir("generated/build-info")
    val version = desktopVersionName
    val versionCode = desktopVersionCode
    inputs.property("versionName", version)
    inputs.property("versionCode", versionCode)
    outputs.dir(output)
    doLast {
        output.get().file("build-info.properties").asFile.apply {
            parentFile.mkdirs()
            writeText("versionName=$version\nversionCode=$versionCode\n")
        }
    }
}

// Training mode seeds from Mobile's template asset so both apps train on the same demo catalog.
// The UI reuses Mobile's bundled fonts and logo instead of keeping copies.
tasks.processResources {
    from("../app/src/main/assets/pos-training-bootstrap.json")
    from("../app/src/main/res/font") { into("fonts") }
    from("../app/src/main/res/drawable/logo.png")
    // Square Pimienta icon for the window title bar and taskbar.
    from("packaging/icons/app-icon.png")
    from(generateBuildInfo)
}

// `run` is the developer build: same debug defaults as Mobile's debug APK (training mode, theme toggle).
tasks.withType<JavaExec>().configureEach {
    if (name == "run") systemProperty("pimienta.debug", "true")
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
            packageVersion = desktopVersionName
            description = "Pimienta POS Desktop"
            vendor = "Pimienta Alimentos"

            linux {
                packageName = "pimienta-pos-desktop"
                // Launcher icon in the app menu; without it jpackage ships the Kotlin logo.
                iconFile.set(project.file("packaging/icons/app-icon.png"))
                menuGroup = "Office"
                shortcut = true
                debMaintainer = "Pimienta Alimentos"
                appCategory = "Office"
                // Debian revision tracks versionCode so apt treats every CI release as newer.
                debPackageVersion = "$desktopVersionName-$desktopVersionCode"
            }
            windows {
                // Windows installers and shortcuts need the same icon in .ico format.
                iconFile.set(project.file("packaging/icons/app-icon.ico"))
                menuGroup = "Pimienta Alimentos"
                shortcut = true
                dirChooser = true
                // Stable id so future MSI versions upgrade in place instead of installing side by side.
                upgradeUuid = "6f1c2a3e-9b4d-4c7a-8e21-5d3f0b9a7c14"
            }
        }
    }
}
