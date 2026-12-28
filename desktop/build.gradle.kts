// The Windows app. A separate Gradle project on purpose: the Android build never sees it, so nothing here can break the phone app.
import org.jetbrains.compose.ExperimentalComposeLibrary

plugins {
    kotlin("multiplatform") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
    id("com.google.devtools.ksp") version "2.0.21-1.0.28"
}

val room = "2.7.2"

// The browser extension travels inside the app, which writes it to its data folder (see ExtensionFolder).
val extensionZip = tasks.register<Zip>("extensionZip") {
    from("../extension") {
        include("*")
        exclude("package.json", "test")
    }
    archiveFileName.set("kairos-extension.zip")
    destinationDirectory.set(layout.buildDirectory.dir("generated/extension"))
}

// The phone's food list and its photos, straight from the Android app's assets, so there is one copy of them.
val foodFiles = tasks.register<Sync>("foodFiles") {
    from("../app/src/main/assets/food")
    into(layout.buildDirectory.dir("generated/food/food"))
}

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
            resources.srcDir(extensionZip.map { it.destinationDirectory })
            resources.srcDir(foodFiles.map { layout.buildDirectory.dir("generated/food").get() })
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(compose.material3)
                implementation(compose.foundation)
                implementation("androidx.sqlite:sqlite-bundled:2.5.2")
                // The phone has org.json built in; the PC needs the library.
                implementation("org.json:json:20240303")
                // The same web client as the phone, so the AI requests are the phone's own files.
                implementation("com.squareup.okhttp3:okhttp:4.12.0")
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
        // Kept small on purpose: it sits in the tray all day. The simple collector hands memory back and needs little of its own.
        // CI prints what the built app holds when idle (see "Memory while idle in the tray").
        jvmArgs += listOf("-Xms16m", "-Xmx512m", "-XX:+UseSerialGC", "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=30")
        nativeDistributions {
            packageName = "Kairos"
            // CI passes -PappVersion=0.1.<run number>, so every build is newer than the last. A plain local build is 0.1.0.
            packageVersion = (findProperty("appVersion") as String?) ?: "0.1.0"
            description = "Kairos, the Windows version of Life Tracker"
            vendor = "Kairos"
            // Everything the app might need later (database, networking), so the packaged copy does not lose a part the plain run had.
            includeAllModules = true
            // The installer is made from the createDistributable folder by installer/Kairos.iss.
        }
    }
}
