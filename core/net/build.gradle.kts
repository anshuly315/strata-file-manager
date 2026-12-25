plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    api(project(":core:vfs"))
    implementation(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
    // Clients: FTP (Apache 2.0), SFTP and SMB (Apache 2.0), WebDAV over OkHttp (Apache 2.0).
    implementation(libs.commons.net)
    implementation(libs.sshj)
    implementation(libs.smbj)
    // Lists the folders a Windows computer shares, over SMB's own RPC (BSD 3-clause).
    implementation(libs.dcerpc) {
        exclude(group = "org.bouncycastle")
    }
    // The full set of ciphers SSH and SMB need; Android only ships part of it (MIT-style licence).
    implementation(libs.bcprov)
    // Its companion jars at the matching release: older ones repeat classes that have since moved.
    implementation(libs.bcpkix)
    implementation(libs.bcutil)
    implementation(libs.okhttp)
    // The FTP server Strata runs on the phone (Apache 2.0).
    implementation(libs.ftpserver.core)
    // The SFTP server Strata runs on the phone (Apache 2.0).
    implementation(libs.sshd.sftp)
    // Neither is used directly: the FTP server and the Windows sharing library bring older ones with known holes.
    // Strata doesn't reach the affected parts, but there is no reason to carry them.
    constraints {
        implementation(libs.mina.core)
        implementation(libs.guava)
    }
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // An https server with a self-made certificate, for WebDAV certificate memory.
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    // (The SFTP server above doubles as the one the client is tested against.)
    testImplementation(libs.slf4j.nop)
}

tasks.test {
    // File names with accents need a UTF-8 locale; some build machines default to plain ASCII.
    environment("LC_ALL", "C.UTF-8")
    jvmArgs("-Dfile.encoding=UTF-8", "-Dsun.jnu.encoding=UTF-8")
}
