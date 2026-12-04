import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Release signing: secrets/keystore.properties (gitignored) locally, or WEBSTREAM_* env vars in CI.
val signing = Properties().apply {
    rootProject.file("secrets/keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun sign(key: String, env: String): String? = signing.getProperty(key) ?: System.getenv(env)

android {
    namespace = "com.fitzy.webstream"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.fitzy.webstream"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.2.1"
    }
    signingConfigs {
        create("release") {
            sign("storeFile", "WEBSTREAM_KEYSTORE")?.let { storeFile = file(it) }
            storePassword = sign("storePassword", "WEBSTREAM_STORE_PASSWORD")
            keyAlias = sign("keyAlias", "WEBSTREAM_KEY_ALIAS")
            keyPassword = sign("keyPassword", "WEBSTREAM_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            if (sign("storeFile", "WEBSTREAM_KEYSTORE") != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)
    implementation(libs.okhttp)
    implementation(libs.play.services.cast.framework)
    implementation(libs.androidx.mediarouter)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}
