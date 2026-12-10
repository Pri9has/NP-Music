// Media3's FFmpeg audio decoder (androidx/media 1.5.1, Apache 2.0) with N Music's changes:
// APE and WavPack, seek trimming, and an output-growth fix. The native part links FFmpeg's
// static libraries, which build_ffmpeg.sh builds (CI does this before every build).
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "androidx.media3.decoder.ffmpeg"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // Without FFmpeg (a local build that skipped build_ffmpeg.sh) the module still compiles;
    // the app then simply can't play APE and WavPack.
    if (file("src/main/jni/ffmpeg/android-libs").exists()) {
        externalNativeBuild {
            cmake {
                path = file("src/main/jni/CMakeLists.txt")
            }
        }
        // Use the same NDK build_ffmpeg.sh used (CI: the runner's newest), and tell AGP its version.
        (System.getenv("ANDROID_NDK_LATEST_HOME") ?: System.getenv("ANDROID_NDK_HOME"))?.let { path ->
            ndkPath = path
            file("$path/source.properties").takeIf { it.exists() }?.readLines()
                ?.firstOrNull { it.startsWith("Pkg.Revision") }
                ?.substringAfter('=')?.trim()
                ?.let { ndkVersion = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.decoder)
    implementation(libs.androidx.annotation)
}
