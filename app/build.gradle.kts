plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// GitHub passes its run number here so every build has a higher version code
// than the last, which lets a new APK install over the old one.
val buildNumber: Int = (project.findProperty("versionCodeOverride") as String?)?.toIntOrNull() ?: 1

val releaseStoreFile = System.getenv("ANDROID_KEYSTORE_FILE")
val releaseStorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("ANDROID_KEY_ALIAS")
val releaseKeyPassword = System.getenv("ANDROID_KEY_PASSWORD")
val hasReleaseSigning = listOf(
    releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword
).all { !it.isNullOrBlank() }

android {
    namespace = "com.lifetracker.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lifetracker.app"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "0.9.$buildNumber"
        // The Google Maps key comes from the build machine (a GitHub secret named MAPS_API_KEY); without it the app builds and the
        // Google map option is simply not offered.
        manifestPlaceholders["MAPS_API_KEY"] = System.getenv("MAPS_API_KEY") ?: ""
    }

    if (hasReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // CI supplies the long-lived signing key through GitHub Actions secrets.
            // A local build without secrets remains possible, but produces an unsigned APK.
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // Google's 3D map library is built with a newer Kotlin than this app (2.0); its classes still read fine, so skip the version check.
        freeCompilerArgs += "-Xskip-metadata-version-check"
    }
    buildFeatures {
        compose = true
    }
    // The face models are read straight from the file, so they must not be compressed in the APK.
    androidResources {
        noCompress += "tflite"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    // Runtime SVG support for user-selected home-screen shortcut icons.
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    // On-phone database. Never use destructive migrations: future versions must
    // add a Migration so your logged data survives updates.
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Reads and writes the folders you pick (Streak, OpenNutriTracker, backups).
    implementation("androidx.documentfile:documentfile:1.0.1")

    // Runs the small background job that copies app usage history every few hours.
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Reads steps and sleep from Android's Health Connect.
    implementation("androidx.health.connect:connect-client:1.1.0")

    // Android's geofences (arrive at and leave a named place), still/moving detection and one-off position reads.
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // Gmail sign-in with the phone's own Google account (reads purchases from your mail).
    implementation("com.google.android.gms:play-services-auth:21.6.0")
    // Barcode scanner screen from Google Play services: no camera permission and no scanner screen of our own to maintain.
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")

    // The map (MapLibre, open and free) and the web client it uses, which the app sets up with its own name and 4 requests at a time.
    implementation("org.maplibre.gl:android-sdk:11.13.5")
    // Google Maps (optional, switched on in Settings -> Maps): the satellite view with place names. Needs the MAPS_API_KEY secret.
    implementation("com.google.android.gms:play-services-maps:19.0.0")
    // Google's 3D map (photorealistic terrain), used by the replay's optional 3D view. Same key, but the "Maps 3D SDK for Android" API must be enabled for it.
    implementation("com.google.android.gms:play-services-maps3d:16.0.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Screen lock: the phone's own lock prompt, the front camera, and on-device face recognition.
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("com.google.mlkit:face-detection:16.1.7")
    implementation("org.tensorflow:tensorflow-lite:2.16.1")

    // Tests that run in the cloud build. The org.json copy is needed because
    // the Android one is only a stub outside a real phone.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
