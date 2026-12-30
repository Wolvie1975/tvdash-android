plugins {
    id("com.android.application") version "9.5.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

val nativeOutput = layout.buildDirectory.dir("native")
val kotlinBindings = layout.buildDirectory.dir("generated/uniffi")

android {
    namespace = "io.github.wolvie1975.tvdash"
    compileSdk = 37
    buildToolsVersion = "37.0.0"
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "io.github.wolvie1975.tvdash"
        minSdk = 37
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters.add("arm64-v8a") }
    }
    buildFeatures { compose = true }
    packaging {
        // JNA can use the packaged Android library without extracting its own copy.
        jniLibs.useLegacyPackaging = true
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

androidComponents {
    onVariants { variant ->
        requireNotNull(variant.sources.kotlin).addStaticSourceDirectory("build/generated/uniffi")
        requireNotNull(variant.sources.jniLibs).addStaticSourceDirectory("build/native")
    }
}

val verifyMobileBridge = tasks.register("verifyMobileBridge") {
    val library = nativeOutput.map { it.file("arm64-v8a/libtvdash_mobile.so") }
    doLast {
        check(library.get().asFile.isFile && kotlinBindings.get().asFile.walkTopDown().any { it.extension == "kt" }) {
            "The Rust library or Kotlin bindings are missing. Run scripts/build-mobile-bridge.sh from the repository root."
        }
    }
}
tasks.matching { it.name.startsWith("compile") && it.name.endsWith("Kotlin") }.configureEach {
    dependsOn(verifyMobileBridge)
}

dependencies {
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.1")
    implementation("androidx.media3:media3-exoplayer:1.11.0")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.0")
    implementation("androidx.media3:media3-session:1.11.0")
    implementation("net.java.dev.jna:jna:5.17.0@aar")
    // This matches rustls-platform-verifier-android in the Rust workspace lockfile.
    implementation("org.rustls:rustls-platform-verifier:0.2.0")
}
