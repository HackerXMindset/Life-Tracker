// The Windows app. A separate Gradle project on purpose: the Android build never sees it, so nothing here can break the phone app.
import org.jetbrains.compose.ExperimentalComposeLibrary
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("multiplatform") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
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
                implementation(compose.desktop.currentOs)
                implementation(compose.material3)
                implementation(compose.foundation)
                implementation("androidx.sqlite:sqlite-bundled:2.5.2")
                // The phone has org.json built in; the PC needs the library.
                implementation("org.json:json:20240303")
                // Windows calls: which window is in front, and how long since the last key or mouse move.
                implementation("net.java.dev.jna:jna:5.15.0")
                implementation("net.java.dev.jna:jna-platform:5.15.0")
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test"))
                @OptIn(ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
            }
        }
    }
}

dependencies {
    add("kspDesktop", "androidx.room:room-compiler:$room")
}

compose.desktop {
    application {
        mainClass = "com.lifetracker.app.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Kairos"
            // CI passes -PappVersion=0.1.<run number>, so every build is newer than the last and an installer replaces the old one
            // in place. A plain local build is 0.1.0.
            packageVersion = (findProperty("appVersion") as String?) ?: "0.1.0"
            description = "Kairos, the Windows version of Life Tracker"
            vendor = "Kairos"
            // Everything the app might need later (database, networking), so the packaged copy does not lose a part the plain run had.
            includeAllModules = true
            windows {
                menuGroup = "Kairos"
                shortcut = true
                // Installs for the current user only: no administrator rights needed.
                perUserInstall = true
                dirChooser = true
                // Never change this: it lets a newer installer replace an older one.
                upgradeUuid = "6b3f1d52-7a0e-4c8b-9f21-3d5e8a4c7b10"
            }
        }
    }
}
