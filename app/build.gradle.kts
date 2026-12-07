import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val homeVoiceProps = Properties().apply {
    val propsFile = rootProject.file("homevoice.properties")
    if (propsFile.isFile) {
        propsFile.inputStream().use { load(it) }
    }
}

fun propOrEnv(key: String, fallback: String): String {
    val raw = (homeVoiceProps.getProperty(key) ?: System.getenv(key) ?: fallback).trim()
    return raw.replace("\\", "\\\\").replace("\"", "\\\"")
}

android {
    namespace = "com.homeserver.homevoice"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.homeserver.homevoice"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField(
            "String",
            "DEFAULT_SERVER_URL",
            "\"${propOrEnv("HOMEVOICE_DEFAULT_SERVER_URL", "")}\""
        )
        buildConfigField(
            "String",
            "DEFAULT_NIGHT_CONFIG_URL",
            "\"${propOrEnv("HOMEVOICE_DEFAULT_NIGHT_CONFIG_URL", "")}\""
        )
        buildConfigField(
            "String",
            "DEFAULT_DEVICE_NAME",
            "\"${propOrEnv("HOMEVOICE_DEFAULT_DEVICE_NAME", "HomeVoice-Android")}\""
        )
        buildConfigField(
            "String",
            "DEFAULT_HOME_LOCATION",
            "\"${propOrEnv("HOMEVOICE_DEFAULT_HOME_LOCATION", "")}\""
        )
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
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

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("com.alphacephei:vosk-android:0.3.75")
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}