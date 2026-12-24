plugins {
    id("com.android.application")
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.strata"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "dev.anshul.strata"
        minSdk = 26
        targetSdk = 36
        // Goes up with every commit, so Android and Strata's own updater can tell which build is newer.
        val commits = providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }.standardOutput.asText.get().trim().toInt()
        versionCode = commits
        versionName = "0.2.$commits"
    }

    signingConfigs {
        // A fixed debug key kept in the repo, so each new build installs over the last one.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        // The build people use, on the phone and from Strata's own updater: not debuggable, which makes Compose
        // several times faster. Signed with the same repo key as debug, so either installs over the other and
        // nothing is lost.
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
        // A release build beside the everyday one (its own app id, signed with the repo's debug key), for
        // timing start-up and scrolling as people would see them: debug builds of Compose run far slower.
        create("bench") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".bench"
            versionNameSuffix = "-bench"
            matchingFallbacks += listOf("release")
            isDebuggable = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        aidl = true
    }

    lint {
        // An error stops `gradlew lint`. The baseline holds nothing: it is there so a new error can't hide.
        abortOnError = true
    }

    // Builds for tools/publish.sh leave out the icon sets that may not be passed on (see .gitignore).
    if (providers.gradleProperty("publish").isPresent) androidResources.ignoreAssetsPattern =
        "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~:!<dir>windows:!<dir>mit-*"

    packaging {
        resources {
            // Notices that several libraries ship under the same name; none is read at run time.
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            )
        }
    }
}

// The wireless debugging library brings an older build of Bouncy Castle and the network clients a newer one.
// They hold the same classes, so only the newer one may be packed.
configurations.configureEach {
    exclude(group = "org.bouncycastle", module = "bcprov-jdk15to18")
    exclude(group = "org.bouncycastle", module = "bcpkix-jdk15to18")
    exclude(group = "org.bouncycastle", module = "bcutil-jdk15to18")
}

dependencies {
    testImplementation(libs.junit)
    implementation(project(":core:vfs"))
    // Zstandard for .zst and .tar.zst archives (BSD-2), as Android libraries for each processor.
    implementation(libs.zstd.jni) { artifact { type = "aar" } }
    implementation(project(":core:skin"))
    implementation(project(":core:net"))
    implementation(libs.libaums)
    implementation(project(":core:apk"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.window)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    // Elevated access: a root shell and service (libsu), and Shizuku.
    implementation(libs.libsu.core)
    implementation(libs.libsu.service)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    // Strata's own wireless debugging client: pairing, connecting, and a self-signed certificate for it.
    implementation(libs.libadb)
    implementation(libs.sun.security)
    implementation(libs.conscrypt)
    // The glass effect of glass skins (the same library Lede and SimpMusic use).
    implementation(libs.kyant.backdrop)
    // Draws the QR code of the phone-sharing address (ZXing core, Apache 2.0).
    implementation(libs.zxing.core)
    // Joining PDFs (Apache-2.0).
    implementation(libs.pdfbox.android)
    // Signs and checks APKs (v1 to v3), from Android's own build tools. Apache-2.0.
    implementation(libs.apksig)
    // Google's sign-in on the phone, for Google Drive (Apache 2.0 client library; uses Google Play services).
    implementation(libs.play.services.auth)
}
