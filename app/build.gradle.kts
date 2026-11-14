import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.protobuf)
    alias(libs.plugins.google.services)
    alias(libs.plugins.androidx.baselineprofile)
}

// AdMob ids. Debug builds always use Google's official TEST ids. Release builds read the real ids
// from Gradle properties (-PADMOB_APP_ID=... or ~/.gradle/gradle.properties) or from the untracked
// local.properties, and fall back to the test ids with a warning.
val admobTestIds = mapOf(
    "ADMOB_APP_ID" to "ca-app-pub-3940256099942544~3347511713",
    "ADMOB_BANNER_ID" to "ca-app-pub-3940256099942544/9214589741",
    "ADMOB_INTERSTITIAL_ID" to "ca-app-pub-3940256099942544/1033173712",
)
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
val onlyDebugTasks = gradle.startParameter.taskNames.let { tasks ->
    tasks.isNotEmpty() && tasks.all { it.contains("debug", ignoreCase = true) }
}

fun releaseAdmobId(key: String): String {
    val configured = (providers.gradleProperty(key).orNull ?: localProperties.getProperty(key))
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    if (configured != null) return configured
    if (!onlyDebugTasks) {
        logger.warn("WARNING: $key is not set (Gradle property or local.properties); the release build uses the AdMob TEST id.")
    }
    return admobTestIds.getValue(key)
}

// Release signing with the Play upload key. The keystore and its passwords never live in the repo: they
// are Gradle properties (~/.gradle/gradle.properties, see docs/play-release.md). Without them the
// release build is left unsigned.
val uploadKey = listOf(
    "GLOBALFITNESS_UPLOAD_STORE_FILE",
    "GLOBALFITNESS_UPLOAD_STORE_PASSWORD",
    "GLOBALFITNESS_UPLOAD_KEY_ALIAS",
    "GLOBALFITNESS_UPLOAD_KEY_PASSWORD",
).associateWith { key -> providers.gradleProperty(key).orNull?.trim()?.takeIf { it.isNotEmpty() } }
val uploadStoreFile = uploadKey["GLOBALFITNESS_UPLOAD_STORE_FILE"]?.let { file(it) }
val hasUploadKey = uploadKey.values.all { it != null } && uploadStoreFile?.isFile == true
if (!hasUploadKey && !onlyDebugTasks) {
    logger.warn("WARNING: the GLOBALFITNESS_UPLOAD_* signing properties are missing or the keystore does not exist; the release build is UNSIGNED.")
}

// versionCode = 1000 + build number (gradle.properties); bump the build number for every Play upload.
val appVersionName = providers.gradleProperty("globalfitness.versionName").get()
val appBuildNumber = providers.gradleProperty("globalfitness.buildNumber").get().toInt()

android {
    namespace = "com.enjoyyourtime.globalfitness"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.enjoyyourtime.globalfitness"
        minSdk = 26
        targetSdk = 36
        versionCode = 1000 + appBuildNumber
        versionName = appVersionName
    }

    signingConfigs {
        if (hasUploadKey) {
            create("release") {
                storeFile = uploadStoreFile
                storePassword = uploadKey.getValue("GLOBALFITNESS_UPLOAD_STORE_PASSWORD")
                keyAlias = uploadKey.getValue("GLOBALFITNESS_UPLOAD_KEY_ALIAS")
                keyPassword = uploadKey.getValue("GLOBALFITNESS_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            manifestPlaceholders["admobAppId"] = admobTestIds.getValue("ADMOB_APP_ID")
            buildConfigField("String", "ADMOB_BANNER_ID", "\"${admobTestIds.getValue("ADMOB_BANNER_ID")}\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"${admobTestIds.getValue("ADMOB_INTERSTITIAL_ID")}\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            manifestPlaceholders["admobAppId"] = releaseAdmobId("ADMOB_APP_ID")
            buildConfigField("String", "ADMOB_BANNER_ID", "\"${releaseAdmobId("ADMOB_BANNER_ID")}\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"${releaseAdmobId("ADMOB_INTERSTITIAL_ID")}\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    // The food recognizer is memory-mapped from the APK: it must be stored uncompressed.
    androidResources {
        noCompress += "tflite"
    }

    // Users can pick the app language in the system settings (Android 13+, res/xml/locales_config.xml):
    // keep every language in the base APK so the chosen one is always installed.
    bundle {
        language {
            enableSplit = false
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Xiaomi band protocol messages (src/main/proto), generated as protobuf-javalite classes.
protobuf {
    protoc {
        artifact = libs.protobuf.protoc.get().toString()
    }
    generateProtoTasks {
        all().configureEach {
            builtins {
                create("java") {
                    option("lite")
                }
            }
        }
    }
}

/**
 * Ships the privacy policy as app assets, shown in Profile → Privacy policy: docs/privacy-policy.md
 * (Spanish) and docs/privacy-policy.en.md (English, for every other language), same file names.
 */
abstract class PrivacyPolicyAssetTask : DefaultTask() {
    @get:InputFiles
    abstract val policies: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        policies.files.forEach { it.copyTo(out.resolve(it.name)) }
    }
}

val privacyPolicyAssets = tasks.register<PrivacyPolicyAssetTask>("privacyPolicyAssets") {
    policies.from(rootProject.layout.projectDirectory.files("docs/privacy-policy.md", "docs/privacy-policy.en.md"))
    outputDir.set(layout.buildDirectory.dir("generated/privacyPolicyAssets"))
}

androidComponents {
    // The baseline profile plugin copies release's Kotlin source folders into the build types it derives from
    // release, but with AGP 8.13 one of them arrives as an unresolved "provider(?)" path that breaks their Kotlin
    // compilation. Give those build types their folders explicitly: their own, then release's.
    // They inherit release's signing too (the Play upload key when its properties are set): they run on test
    // devices, so they are always signed with the debug key, as the plugin's documentation shows.
    finalizeDsl { android ->
        listOf("nonMinifiedRelease", "benchmarkRelease").forEach { name ->
            android.buildTypes.findByName(name)?.signingConfig = android.signingConfigs.getByName("debug")
            val sourceSet = android.sourceSets.findByName(name) ?: return@forEach
            // The legacy type is the only one with setSrcDirs. If a newer AGP stops implementing it, the build
            // fails here instead of the generation's Kotlin compilation failing on the "provider(?)" folder.
            val kotlinDirs = checkNotNull(sourceSet.kotlin as? com.android.build.gradle.api.AndroidSourceDirectorySet) {
                "Cannot set the Kotlin folders of the $name build type with this AGP"
            }
            kotlinDirs.setSrcDirs(listOf("src/$name/kotlin", "src/$name/java", "src/release/kotlin", "src/release/java"))
        }
    }
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(privacyPolicyAssets, PrivacyPolicyAssetTask::outputDir)
        // Only the real release may carry the real AdMob ids. The build types the baseline profile plugin
        // derives from release (nonMinifiedRelease to generate the profile, benchmarkRelease to measure it)
        // run on test devices: they always take the TEST ids, whatever the properties say.
        if (variant.buildType != "release") {
            variant.manifestPlaceholders.put("admobAppId", admobTestIds.getValue("ADMOB_APP_ID"))
            listOf("ADMOB_BANNER_ID", "ADMOB_INTERSTITIAL_ID").forEach { key ->
                variant.buildConfigFields?.put(
                    key,
                    com.android.build.api.variant.BuildConfigField("String", "\"${admobTestIds.getValue(key)}\"", null),
                )
            }
        }
    }
}

// Baseline and start-up profiles: generated on a device by :baselineprofile (`:app:generateBaselineProfile`,
// see docs/play-release.md) into src/release/generated/baselineProfiles and committed; a normal build only
// packs the committed files and never needs a device.
baselineProfile {
    automaticGenerationDuringBuild = false
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.protobuf.javalite)
    implementation(libs.androidx.health.connect.client)
    // Optional Google account + cloud backup, ads (with GDPR consent) and the "remove ads" purchase.
    implementation(libs.androidx.lifecycle.process)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.play.services.ads)
    implementation(libs.ump)
    implementation(libs.billing.ktx)
    // Asks for a Google Play rating with Google's own card (no screen of ours).
    implementation(libs.play.review)
    // Comida: the food recognizer runs on the phone (LiteRT, no Play services) and barcodes are read
    // from a photo or the live camera frames (ZXing core).
    implementation(libs.litert)
    implementation(libs.zxing.core)
    // The live barcode scanner: CameraX preview (its Compose viewfinder) and frames read by ZXing on the phone.
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.compose)
    compileOnly(libs.guava)
    // The words on a package photo are read on the phone (ML Kit text recognition through Google Play services).
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.chinese)
    implementation(libs.mlkit.text.recognition.japanese)
    implementation(libs.mlkit.text.recognition.korean)
    implementation(libs.mlkit.text.recognition.devanagari)
    // Installs the baseline profile on devices where Google Play does not (sideloads, some stores).
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.sqlite.jdbc)
}
