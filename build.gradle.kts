buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // The Android plugin has to share a classloader with the Kotlin plugin below,
        // so it is declared here instead of in :app. It is skipped for -PjvmOnly=true,
        // which builds the pure-Kotlin core modules without the Android SDK.
        if (findProperty("jvmOnly") != "true") {
            classpath("com.android.tools.build:gradle:${property("agpVersion")}")
        }
    }
}

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
