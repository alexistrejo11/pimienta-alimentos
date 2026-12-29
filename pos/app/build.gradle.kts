plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "io.github.alexistrejo.pimienta.pos"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.alexistrejo.pimienta.pos"
        minSdk = 26
        targetSdk = 37
        versionCode = 18
        versionName = "1.2.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing from env (CI). Local builds without these stay unsigned / debug-signed.
    val storeFilePath = System.getenv("POS_STORE_FILE")
    val storePasswordEnv = System.getenv("POS_STORE_PASSWORD")
    val keyAliasEnv = System.getenv("POS_KEY_ALIAS")
    val keyPasswordEnv = System.getenv("POS_KEY_PASSWORD")
    val hasReleaseSigning =
        !storeFilePath.isNullOrBlank() &&
            !storePasswordEnv.isNullOrBlank() &&
            !keyAliasEnv.isNullOrBlank() &&
            !keyPasswordEnv.isNullOrBlank()

    if (hasReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = file(storeFilePath!!)
                storePassword = storePasswordEnv
                keyAlias = keyAliasEnv
                keyPassword = keyPasswordEnv
            }
        }
    } else {
        project.logger.warn(
            "POS release signing env vars missing (POS_STORE_FILE, POS_STORE_PASSWORD, " +
                "POS_KEY_ALIAS, POS_KEY_PASSWORD); release builds will not use a production keystore.",
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Room exports one JSON schema per database version into app/schemas (committed, never edited by hand).
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Schema guard tests read app/schemas and the v21 fixture, so they rerun whenever those files change.
tasks.withType<Test>().configureEach {
    inputs.dir("schemas").withPropertyName("roomSchemas").optional()
    inputs.dir("src/androidTest/assets/fixtures").withPropertyName("dbFixtures").optional()
}

dependencies {
    // Shared sale, money, and shift-close rules compiled for Android from :pos-domain.
    implementation(project(":pos-domain"))
    // Hardware ports, ESC/POS encoder, and printer profiles shared with future desktop hosts.
    implementation(project(":pos-hardware-api"))
    // Shared sync protocol pieces (currently PinVerifier) compiled for Android and Desktop JVM.
    implementation(project(":pos-sync-protocol"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    // Spring-compatible Argon2id verification without desktop-only native libs.
    implementation(libs.bouncycastle.provider)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.sqlite.jdbc)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
