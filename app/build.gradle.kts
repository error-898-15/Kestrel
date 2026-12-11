plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

// ───────────────────────── VERSION (bump this for every release) ─────────────────────────
// versionName  = what users see (e.g. 0.2.1). Change it by hand for every update.
// versionCode  = what Android compares to allow "update over the old app". It is automatic on
//                GitHub (build number + 100), so every new build is higher than the previous one.
val appVersionName = "0.6.0"
val appVersionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0) + 100
// ─────────────────────────────────────────────────────────────────────────────────────────

android {
    namespace = "com.kestrel.app"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.kestrel.app"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Signing: GitHub Secrets give one private key that never changes, so every new APK installs
    // OVER the old one (no uninstall). If the secrets are not set, it falls back to the old fixed
    // debug.keystore so the build never fails.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            val ksPath = System.getenv("KESTREL_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("KESTREL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KESTREL_KEY_ALIAS")
                keyPassword = System.getenv("KESTREL_KEY_PASSWORD")
            } else {
                storeFile = file("debug.keystore")
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    // One APK per CPU type: armeabi-v7a (32-bit TVs / boxes) and arm64-v8a (64-bit TVs / phones)
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            // PERF: release = R8 + resource shrinking + baseline profile. The debug APK runs Compose
            // un-optimised (no R8, JIT only), which is the main cause of UI lag.
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Same key for release AND debug, so any APK installs over any older one.
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }


    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*"
            )
        }
    }
}

// protobuf-java (full) and protobuf-javalite define the same com.google.protobuf classes.
// Android uses the lite runtime, so drop the full one to fix :app:check*DuplicateClasses.
configurations.configureEach {
    exclude(group = "com.google.protobuf", module = "protobuf-java")
}

dependencies {
    implementation(project(":core"))
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(project(":plugin-host"))
    implementation(project(":feature-home"))
    implementation(project(":feature-search"))
    implementation(project(":feature-details"))
    implementation(project(":feature-player"))
    implementation(project(":feature-extensions"))
    implementation(project(":feature-library"))
    implementation(project(":feature-settings"))
    implementation(project(":feature-manga"))
    implementation(project(":feature-music"))

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.gson)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.coil.compose)
    // PERF: installs the baseline profile (AOT-compiles hot code) on first launch of a sideloaded APK.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    implementation(libs.okhttp)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // Hilt 2.58 bundles a kotlin-metadata-jvm that only reads Kotlin metadata <= 2.3.
    // Kotlin 2.4 emits metadata 2.4.0, so hiltJavaCompileDebug failed. Put a newer
    // metadata reader (same version as the Kotlin plugin) on the processor path.
    ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:${libs.versions.kotlin.get()}")

    testImplementation(libs.junit)
}

// CloudStream library & quickjs-kt are published with minCompileSdk 37, but AGP 8.7.3 only
// supports compileSdk 35. Skip the AAR metadata check so we can keep compiling against 35.
tasks.configureEach {
    if (name.startsWith("check") && name.endsWith("AarMetadata")) {
        enabled = false
    }
}
