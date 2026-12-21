import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    // Desktop JVM target so PIN verification (and future sync protocol pieces) compile outside Android.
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
                // Spring-compatible Argon2id verification without desktop-only native libs.
                implementation(libs.bouncycastle.provider)
            }
        }
        getByName("androidMain").dependsOn(jvmSharedMain)
        getByName("jvmMain").dependsOn(jvmSharedMain)

        getByName("jvmTest").dependencies {
            implementation(libs.junit)
        }
    }
}
