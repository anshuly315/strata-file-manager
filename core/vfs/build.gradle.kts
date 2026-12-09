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
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
