import java.util.Properties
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
        // Android 11 and later only (owner, 26 Dec 2026).
        minSdk = 30
        targetSdk = 36
        // Goes up with every commit, so Android and Strata's own updater can tell which build is newer.
        val commits = providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }.standardOutput.asText.get().trim().toInt()
        versionCode = commits
        versionName = "0.2.$commits"
    }

    // Strata's own signing key is kept outside the repository (audit of 24 Dec 2026, S1): the key in the repo is
    // public, so anyone could sign an "update" with it. Where the private key is set up (its keystore.properties in
    // the owner's strata-signing folder, or wherever -Pstrata.signing points), every build is signed with it. Elsewhere
    // builds fall back to the repo's key: they work, but never install over the owner's builds.
    val privateKey = file(providers.gradleProperty("strata.signing").orNull ?: "${System.getProperty("user.home")}/strata-signing/keystore.properties")
        .takeIf { it.isFile }?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
    if (privateKey == null && providers.gradleProperty("publish").isPresent) error("The private signing key is not set up here: nothing can be published.")

    signingConfigs {
        // The old public key. Still needed once, as the first signer of a build that hands over to the private key.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (privateKey != null) create("own") {
            storeFile = file(privateKey.getProperty("storeFile"))
            storePassword = privateKey.getProperty("storePassword")
            keyAlias = privateKey.getProperty("keyAlias")
            keyPassword = privateKey.getProperty("keyPassword")
        }
    }
    val signer = signingConfigs.findByName("own") ?: signingConfigs.getByName("debug")

    buildTypes {
        // The build people use, on the phone and from Strata's own updater: not debuggable, which makes Compose
        // several times faster. Signed with the same key as debug, so either installs over the other and
        // nothing is lost.
        release {
            // Leaves out the code and pictures nothing uses. What is found by name is listed in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signer
        }
        debug { signingConfig = signer }
        // A release build beside the everyday one (its own app id), for
        // timing start-up and scrolling as people would see them: debug builds of Compose run far slower.
        create("bench") {
            initWith(getByName("release"))
            signingConfig = signer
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
        // Code is packed compressed: with Android 9 or later as the minimum it no longer is by itself, and the file to
        // download was 7 MB larger.
        dex.useLegacyPackaging = true
        // The USB library's two native files exist twice: its own, laid out for 4 KB memory pages, and the ones in
        // src/main/jniLibs rebuilt for 16 KB (tools/usb16k). The app's own come first and are the ones kept.
        jniLibs.pickFirsts += setOf("lib/arm64-v8a/liberrno-lib.so", "lib/arm64-v8a/libusb-lib.so", "lib/x86_64/liberrno-lib.so", "lib/x86_64/libusb-lib.so")
        resources {
            // Notices that several libraries ship under the same name; none is read at run time.
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                // Tables for Picnic, a signature scheme no key, server or APK here uses (1.2 MB).
                "org/bouncycastle/pqc/legacy/picnic/**",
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
