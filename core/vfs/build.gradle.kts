plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
    // Reading zip, 7z and tar archives (Apache 2.0); xz is the decoder 7z and .xz need (public domain).
    implementation(libs.commons.compress)
    implementation(libs.xz)
    // Zips protected by a password, read and written (Apache 2.0).
    implementation(libs.zip4j)
    // Zstandard (BSD-2). Only compiled against here: the app brings the Android build with its native
    // libraries, and the tests the desktop one.
    compileOnly(libs.zstd.jni)
    testImplementation(libs.zstd.jni)
    // Unpacking RAR 4 and RAR 5, written in plain Java from scratch (Apache 2.0, not RARLAB's own code).
    implementation(libs.unrar5j)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
