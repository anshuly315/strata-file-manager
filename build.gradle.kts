plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    // The Android plugin is applied in :app only, so the JVM core modules can be
    // built and tested without the Android SDK (see settings.gradle.kts).
}
