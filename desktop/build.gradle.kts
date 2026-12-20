// The Windows app. A separate Gradle project on purpose: the Android build never sees it, so nothing here can break the phone app.
plugins {
    kotlin("multiplatform") version "2.0.21"
    id("com.google.devtools.ksp") version "2.0.21-1.0.28"
}

val room = "2.7.2"

kotlin {
    jvmToolchain(17)
    jvm("desktop")

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation("androidx.room:room-runtime:$room")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
            }
        }
        val desktopMain by getting {
            dependencies {
                implementation("androidx.sqlite:sqlite-bundled:2.5.2")
                // The phone has org.json built in; the PC needs the library.
                implementation("org.json:json:20240303")
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test"))
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
            }
        }
    }
}

dependencies {
    add("kspDesktop", "androidx.room:room-compiler:$room")
}
