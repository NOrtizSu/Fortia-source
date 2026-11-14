import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Generates the app's baseline and start-up profiles (BaselineProfileGenerator) and measures them
// (StartupBenchmark) on a connected device: Android 13 (API 33) or newer, or a rooted API 28+ device.
// How and when: docs/play-release.md.
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "com.enjoyyourtime.globalfitness.baselineprofile"
    compileSdk = 36

    defaultConfig {
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    targetProjectPath = ":app"
    // The test runs in its own process and can stop and restart the app (as in Android Studio's template).
    experimentalProperties["android.experimental.self-instrumenting"] = true
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// The device the generation runs on is the one connected (ANDROID_SERIAL picks it); no managed device.
baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
