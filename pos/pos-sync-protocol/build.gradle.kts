import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    // Desktop JVM target so PIN verification and the Device API client compile outside Android.
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    // Android library target consumed by the production :app APK.
    android {
        namespace = "io.github.alexistrejo.pimienta.pos.sync.protocol"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    sourceSets {
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(getByName("commonMain"))
            dependencies {
                // Domain ports (DeviceTokenStore, DeviceConfigStore) used by DeviceSession.
                implementation(project(":pos-domain"))
                // Spring-compatible Argon2id verification without desktop-only native libs.
                implementation(libs.bouncycastle.provider)
                // Device API client (M2b): Retrofit, OkHttp and kotlinx.serialization converter.
                implementation(libs.retrofit)
                implementation(libs.retrofit.kotlinx.serialization)
                implementation(libs.okhttp)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.coroutines.core)
            }
        }
        getByName("androidMain").dependsOn(jvmSharedMain)
        getByName("jvmMain").dependsOn(jvmSharedMain)

        getByName("jvmTest").dependencies {
            implementation(libs.junit)
            implementation(libs.mockwebserver)
            implementation(libs.okhttp)
            implementation(libs.retrofit)
            implementation(libs.retrofit.kotlinx.serialization)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}
