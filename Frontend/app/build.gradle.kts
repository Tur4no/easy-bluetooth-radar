plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.tur4no.bluetoothradar"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tur4no.bluetoothradar"
        minSdk = 28
        // 32: con targetSdk >= 33 Android impide que una app encienda/apague el Bluetooth (lo necesita el widget).
        targetSdk = 32
        versionCode = 1
        versionName = "0.1"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Firmada con la clave de depuración para poder instalarla y compartirla; para publicar hace falta clave propia.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    lint { disable += "ExpiredTargetSdkVersion" } // targetSdk 32 es a propósito (ver arriba)
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.3")
}
