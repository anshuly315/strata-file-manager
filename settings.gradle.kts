pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // libsu is published on JitPack only.
        maven("https://jitpack.io") {
            content { includeGroupByRegex("com\\.github\\..*") }
        }
    }
}

rootProject.name = "strata"

include(":core:vfs")
include(":core:skin")
include(":core:net")
include(":core:apk")

// Pure-Kotlin modules build anywhere; the Android app needs the Android SDK.
// Pass -PjvmOnly=true to build and test the core modules without it.
if (providers.gradleProperty("jvmOnly").orNull != "true") {
    include(":app")
}
