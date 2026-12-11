plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.kestrel.pluginhost"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":domain"))

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    // Pinned CloudStream & Tachiyomi/Aniyomi runtime host dependencies
    implementation(libs.cloudstream.library)
    implementation(libs.jackson.module.kotlin)
    implementation(libs.jsoup)
    implementation(libs.nicehttp)
    implementation(libs.rhino)
    implementation(libs.quickjs.kt)
    implementation(libs.kotatsu.parsers) {
        exclude(group = "org.json", module = "json")
    }
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.preference)
    implementation(libs.material)
    implementation(libs.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.brotli)
    implementation(libs.okhttp.zstd)
    implementation(libs.rxjava)
    // IReader native novel extension runtime dependencies
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ksoup)
    implementation(libs.kotlinx.datetime)
    // Official Echo common ABI (for .eapk/.apk extensions) and Chicory pure-JVM WebAssembly runtime (for Aidoku .aix extensions)
    implementation(libs.echo.common) {
        exclude(group = "com.google.protobuf", module = "protobuf-java")
    }
    implementation(libs.chicory.runtime) {
        exclude(group = "com.google.protobuf", module = "protobuf-java")
    }
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.json.okio)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
