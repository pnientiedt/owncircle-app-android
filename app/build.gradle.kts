plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// The release tag without "v" (CI passes -PappVersion=1.2.3).
val appVersion = (findProperty("appVersion") as String?) ?: "0.7.1"

// "1.2.3" becomes 10203, so that every newer version installs over the older one.
fun versionCodeOf(version: String): Int {
    val parts = version.split(".").map { it.toIntOrNull() }
    if (parts.size != 3 || parts.any { it == null || it !in 0..99 }) return 1
    return maxOf(1, parts[0]!! * 10_000 + parts[1]!! * 100 + parts[2]!!)
}

// Never part of the repository: ~/.gradle/gradle.properties locally, a secret in CI.
val serverUrl = ((findProperty("owncircle.serverUrl") as String?) ?: "").trim().trimEnd('/')

android {
    namespace = "de.pnientiedt.owncircle"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "de.pnientiedt.owncircle"
        minSdk = 31
        targetSdk = 36
        versionCode = versionCodeOf(appVersion)
        versionName = appVersion
        buildConfigField("String", "SERVER_URL", "\"$serverUrl\"")
        manifestPlaceholders["appAuthRedirectScheme"] = "de.pnientiedt.owncircle"
    }
    // The release workflow provides the keystore; without it the release build stays unsigned.
    signingConfigs {
        create("release") {
            System.getenv("ANDROID_KEYSTORE_PATH")?.let { path ->
                storeFile = file(path)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Another application id: the released APK would not replace it.
            buildConfigField("boolean", "UPDATES", "false")
        }
        release {
            isMinifyEnabled = false
            buildConfigField("boolean", "UPDATES", "true")
            signingConfig = signingConfigs.getByName("release")
            // The map library is native; phones only, no emulator or Chromebook architectures.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // Compressed in the APK: updates are downloaded, often over mobile data.
    packaging {
        jniLibs { useLegacyPackaging = true }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.03.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("com.google.android.gms:play-services-location:21.4.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("net.openid:appauth:0.11.1")
    implementation("org.maplibre.gl:android-sdk:11.13.5")
    implementation("org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5")
    // Set up from the server's settings: no google-services file and no plugin, and no analytics.
    implementation("com.google.firebase:firebase-messaging:25.0.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
