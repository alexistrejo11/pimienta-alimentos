import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    // Desktop JVM target so scanner/printer contracts and ESC/POS encoding compile outside Android.
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    // Android library target consumed by the production :app APK.
    android {
        namespace = "io.github.alexistrejo.pimienta.pos.hardware"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    sourceSets {
        // Android and JVM share the same contracts and encoder; both already use Flow and Java charset/time APIs.
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(getByName("commonMain"))
            dependencies {
                implementation(project(":pos-domain"))
                implementation(libs.kotlinx.coroutines.core)
            }
        }
        getByName("androidMain").dependsOn(jvmSharedMain)
        getByName("jvmMain").dependsOn(jvmSharedMain)

        getByName("jvmTest").dependencies {
            implementation(libs.junit)
        }
    }
}
