import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.jt.naicenotes"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    // Config from local.properties (gitignored). The repo is public, so no URL or secret may
    // be committed — a missing key yields "" and the feature reports itself as unconfigured
    // rather than failing at the call site.
    val localProps = Properties()
    val localPropsFile = rootProject.file("local.properties")
    if (localPropsFile.exists()) {
        localPropsFile.inputStream().use { localProps.load(it) }
    }

    defaultConfig {
        applicationId = "com.jt.naicenotes"
        minSdk = 34
        targetSdk = 36
        versionCode = 14
        versionName = "1.14.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Supabase sync, which recipe scan also goes through. Not secrets (row-level security is the boundary), but the public
        // repo shouldn't name the project. Blank → sync reports itself unconfigured.
        buildConfigField(
            "String",
            "SUPABASE_URL",
            "\"${localProps.getProperty("SUPABASE_URL", "")}\"",
        )
        buildConfigField(
            "String",
            "SUPABASE_ANON_KEY",
            "\"${localProps.getProperty("SUPABASE_ANON_KEY", "")}\"",
        )
        // Account → Send feedback, the Impressum's address (the PWA's LEGAL_EMAIL). Public on the
        // site, but the repo doesn't name the operator. Blank → the row isn't shown.
        buildConfigField(
            "String",
            "CONTACT_EMAIL",
            "\"${localProps.getProperty("LEGAL_EMAIL", "")}\"",
        )
    }

    // Two editions from one codebase. Everything in src/main ships in both; only the vault
    // inbox push ("Send to Claude") differs, and it lives in src/personal so its code, URL and
    // secret are never compiled into the public APK — the build enforces that, not a flag.
    flavorDimensions += "edition"
    productFlavors {
        // The S24 build: same id and debug signature as before, so it installs over the
        // existing app and keeps its database.
        create("personal") {
            dimension = "edition"
            buildConfigField("boolean", "CLAUDE", "true")
            // Works signed out, local-only, as it always has.
            buildConfigField("boolean", "REQUIRE_SIGN_IN", "false")
            // Vault task-inbox push. Its secret is used for this webhook only: reusing a
            // token across webhooks is prohibited by the company webhook-security rules.
            buildConfigField(
                "String",
                "INBOX_PUSH_URL",
                "\"${localProps.getProperty("INBOX_PUSH_URL", "")}\"",
            )
            buildConfigField(
                "String",
                "INBOX_PUSH_JWT_SECRET",
                "\"${localProps.getProperty("INBOX_PUSH_JWT_SECRET", "")}\"",
            )
        }
        // The public download. Its own id, so it installs next to the personal app, and it
        // never gets the inbox fields at all.
        create("standard") {
            dimension = "edition"
            applicationId = "com.naicenotes.app"
            buildConfigField("boolean", "CLAUDE", "false")
            // Like the PWA: signed out it's a sign-in screen, and signing out clears the phone.
            buildConfigField("boolean", "REQUIRE_SIGN_IN", "true")
        }
    }

    // The public release key. keystore.properties (gitignored) names the file and alias only;
    // the password never sits in a file. It comes from the macOS Keychain for the one release
    // command (android/CLAUDE.md, "Build"):
    //   NAICE_KEYSTORE_PASSWORD="$(security find-generic-password -a naice-notes -s naice-notes-release -w)" \
    //     ./gradlew :app:assembleStandardRelease
    // Without the file or the variable the release builds unsigned (…-unsigned.apk, which the
    // copy step skips) instead of failing, so every other build works without the key.
    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystorePassword = System.getenv("NAICE_KEYSTORE_PASSWORD").orEmpty()
    val releaseSigning = if (keystorePropsFile.exists() && keystorePassword.isNotEmpty()) {
        val keystoreProps = Properties()
        keystorePropsFile.inputStream().use { keystoreProps.load(it) }
        signingConfigs.create("release") {
            storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
            storePassword = keystorePassword
            keyAlias = keystoreProps.getProperty("keyAlias")
            // PKCS12 (keytool's default) has one password for the store and the key.
            keyPassword = keystorePassword
        }
    } else {
        null
    }

    buildTypes {
        release {
            // R8: the debug APK is ~40 MB because nothing is shrunk (see android/CLAUDE.md on
            // material-icons-extended). Room, OkHttp and kotlinx.serialization bring their own
            // keep rules; anything else R8 breaks goes in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = releaseSigning
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// No personal release: it would carry the inbox secret *and* the public release key, and
// look like an official build. The personal edition is only ever a debug build.
androidComponents {
    beforeVariants(selector().withFlavor("edition" to "personal").withBuildType("release")) {
        it.enable = false
    }
}

// Room schema JSONs (from v8 on) — committed, so migrations can be tested against them.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Copy freshly built APKs to the Gradle root so they're easy to find / AirDrop: the personal
// debug build as Naice-Notes.apk, the public release as Naice-Notes-<version>.apk (what goes
// on GitHub Releases). Attached to the package tasks because those actually produce the APK
// (assemble* are lifecycle aliases and get marked UP-TO-DATE in incremental builds).
afterEvaluate {
    fun copyApk(from: String, to: String): org.gradle.api.Task.() -> Unit = {
        doLast {
            val src = layout.buildDirectory.file(from).get().asFile
            if (src.exists()) src.copyTo(rootProject.file(to), overwrite = true)
        }
    }
    val personal = copyApk("outputs/apk/personal/debug/app-personal-debug.apk", "Naice-Notes.apk")
    tasks.findByName("packagePersonalDebug")?.apply(personal)
    tasks.findByName("installPersonalDebug")?.apply(personal)
    val version = android.defaultConfig.versionName
    tasks.findByName("packageStandardRelease")?.apply(
        copyApk("outputs/apk/standard/release/app-standard-release.apk", "Naice-Notes-$version.apk"),
    )
}

dependencies {
    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.material.icons.core)

    // AndroidX core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Preferences
    implementation(libs.androidx.datastore.preferences)

    // Networking + serialization
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    // Image loading
    implementation(libs.coil.compose)

    // Drag-to-reorder
    implementation(libs.reorderable)

    // Background sync
    implementation(libs.androidx.work.runtime.ktx)

    // Tests
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
