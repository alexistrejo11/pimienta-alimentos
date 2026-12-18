import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    // Desktop JVM target so the same domain rules compile outside Android.
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    // Android library target consumed by the production :app APK.
    android {
        namespace = "io.github.alexistrejo.pimienta.pos.domain"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    sourceSets {
        // Android and JVM share one implementation that still uses Java money and collation APIs.
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(getByName("commonMain"))
            dependencies {
                implementation(libs.kotlinx.serialization.json)
            }
        }
        getByName("androidMain").dependsOn(jvmSharedMain)
        getByName("jvmMain").dependsOn(jvmSharedMain)

        getByName("jvmTest").dependencies {
            implementation(libs.junit)
        }
    }
}
