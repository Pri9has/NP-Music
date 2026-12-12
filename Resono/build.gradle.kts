// Top-level build file. Module configuration lives in app/build.gradle.kts.

// Design previews, only with -Ppreview=true (used by the check workflow): renders the Now
// Playing designs to images for review. Normal and release builds don't load it.
buildscript {
    if (project.hasProperty("preview")) {
        repositories {
            gradlePluginPortal()
            google()
            mavenCentral()
        }
        dependencies {
            classpath("app.cash.paparazzi:paparazzi-gradle-plugin:1.3.5")
        }
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
