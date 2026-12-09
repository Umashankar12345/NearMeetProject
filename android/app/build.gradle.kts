import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services") // For Firebase
}

android {
    namespace = "com.nearmeet"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.nearmeet"
        minSdk = 24
        targetSdk = 36 // Google Play's current requirement
        versionCode = 2
        versionName = "1.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    // Upload key for Google Play, read from android/keystore.properties (git-ignored; back it up
    // together with the .jks file). Without that file, release builds are simply left unsigned.
    val keystoreProps = Properties().apply {
        rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
    }
    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("upload") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // One App Check debug token for every debug device (emulator, your phone, a friend's phone),
            // so you register it in the Firebase console once. Set it in android/local.properties
            // (git-ignored, never commit it):  appcheck.debugToken=<token registered in App Check>
            val localProps = Properties().apply {
                rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
            }
            localProps.getProperty("appcheck.debugToken")?.takeIf { it.isNotBlank() }?.let {
                resValue("string", "firebase_app_check_debug_token", it)
            }
        }
        release {
            signingConfigs.findByName("upload")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true // the App Check debug token (AGP 9 turns this off by default)
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.0")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.google.android.material:material:1.12.0")
    // Reads camera rotation when shrinking cover photos
    implementation("androidx.exifinterface:exifinterface:1.3.7")


    // Device location (free, no API key)
    implementation("com.google.android.gms:play-services-location:21.2.0")

    // Maps: MapLibre (open source) + free OpenStreetMap tiles from OpenFreeMap. No API key or billing.
    implementation("org.maplibre.gl:android-sdk:11.5.2")
    
    // Firebase. BoM 34+ dropped the -ktx artifacts; their Kotlin APIs now live in the main libraries.
    implementation(platform("com.google.firebase:firebase-bom:35.2.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-analytics")

    // AI: Gemini via Firebase AI Logic (Gemini Developer API, works on the free Spark plan).
    implementation("com.google.firebase:firebase-ai")
    // App Check, required by AI Logic: debug provider for debug builds, Play Integrity for release.
    debugImplementation("com.google.firebase:firebase-appcheck-debug")
    releaseImplementation("com.google.firebase:firebase-appcheck-playintegrity")

    // Google sign-in via Android Credential Manager (replaces the deprecated GoogleSignInClient)
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    // Background inbox check for notifications (no server / no paid plan needed)
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Coroutine support for Firebase Tasks
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
