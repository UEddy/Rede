import java.net.URI
import java.util.Properties

fun localProp(key: String): String? {
    val f = rootProject.file("local.properties")
    if (!f.exists()) return null
    return Properties().apply { f.inputStream().use { load(it) } }.getProperty(key)
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "app.reved"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.reved"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Where the reved API runs. Override with -PrevedApiBase=https://... or in local.properties.
        val apiBase = (project.findProperty("revedApiBase") as String?)
            ?: localProp("reved.apiBase")
            ?: "https://reved-api.eddyudotong.workers.dev"
        buildConfigField("String", "API_BASE", "\"$apiBase\"")
        // The app's identity for wallets and the Sign-In With Solana domain: the API's own host,
        // which serves the app icon.
        buildConfigField("String", "SIWS_DOMAIN", "\"${URI(apiBase).host}\"")
    }

    // Release signing. The key and its passwords live outside the repo: set revedStoreFile,
    // revedStorePassword, revedKeyAlias and revedKeyPassword in ~/.gradle/gradle.properties.
    val storeFilePath = project.findProperty("revedStoreFile") as String?
    signingConfigs {
        if (storeFilePath != null) {
            create("release") {
                storeFile = file(storeFilePath)
                storePassword = project.findProperty("revedStorePassword") as String?
                keyAlias = project.findProperty("revedKeyAlias") as String?
                keyPassword = project.findProperty("revedKeyPassword") as String?
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // Seeker and current Android phones are arm64. Keeps one copy of the OCR library
            // instead of four, so the APK stays small enough to host next to the API.
            ndk { abiFilters += listOf("arm64-v8a") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.systemProperty("robolectric.pixelCopyRenderMode", "hardware") }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.bouncycastle)
    // On-device text recognition for the screenshot check (F6): the picture never leaves the phone.
    implementation(libs.mlkit.text)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.multimult)
    implementation(libs.seeker.connect)
    implementation(libs.seeker.connect.compose)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Maven Central rate-limits the 160 MB 1.0.20 download from this build machine; 1.0.19 is compatible.
configurations.configureEach {
    resolutionStrategy.force("org.robolectric:nativeruntime-dist-compat:1.0.19")
}
