import org.gradle.api.tasks.Exec

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.arise.rcn1"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.arise.rcn1"
        minSdk = 26          // AccessibilityService continued strokes need API 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }

    // The root-only uinput helper is a plain executable. It is packaged as
    // lib<name>.so so Android extracts it into nativeLibraryDir, where it may be executed.
    packaging { jniLibs { useLegacyPackaging = true } }
    sourceSets["main"].jniLibs.srcDir(layout.buildDirectory.dir("generated/helperLibs"))
}

// ---- Build the uinput helper executable with the NDK's clang for every ABI ----
val helperAbis = mapOf(
    "arm64-v8a" to "aarch64-linux-android26",
    "armeabi-v7a" to "armv7a-linux-androideabi26",
    "x86_64" to "x86_64-linux-android26",
    "x86" to "i686-linux-android26",
)
val buildHelperTasks = helperAbis.map { (abi, triple) ->
    tasks.register<Exec>("buildUinputHelper_${abi.replace('-', '_')}") {
        val src = file("src/main/cpp/uinput_helper.c")
        val outFile = layout.buildDirectory.file("generated/helperLibs/$abi/libuinputhelper.so")
        inputs.file(src)
        outputs.file(outFile)
        doFirst { outFile.get().asFile.parentFile.mkdirs() }
        val ndkDir = android.ndkDirectory
        val host = if (System.getProperty("os.name").lowercase().contains("mac")) "darwin-x86_64"
                   else if (System.getProperty("os.name").lowercase().contains("win")) "windows-x86_64"
                   else "linux-x86_64"
        val clang = File(ndkDir, "toolchains/llvm/prebuilt/$host/bin/clang")
        commandLine(clang.absolutePath, "--target=$triple", "-O2", "-Wall", "-fPIE", "-pie",
            "-static-libgcc", "-o", outFile.get().asFile.absolutePath, src.absolutePath)
    }
}
tasks.named("preBuild") { dependsOn(buildHelperTasks) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
}
