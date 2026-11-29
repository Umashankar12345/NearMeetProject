// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("com.android.application") version "8.5.2" apply false
    // Kotlin 2.x: required by Firebase AI Logic (built with Kotlin 2.1). Compose's compiler is now a Kotlin plugin.
    id("org.jetbrains.kotlin.android") version "2.3.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
}

tasks.register("clean", Delete::class) {
    description = "Cleans the build directory"
    delete(rootProject.layout.buildDirectory)
}
