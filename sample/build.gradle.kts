plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.namdev.hmimode.sample"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.namdev.hmimode.sample"
        minSdk = 29 // Android 10, the first AAOS release with the public Car API
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    // Car, CarPropertyManager and VehiclePropertyIds, for reading gear, speed and ignition on AAOS.
    useLibrary("android.car")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":vehicle-modes"))
    implementation(project(":statechart-coroutines"))
    implementation(libs.hmi.components) // github.com/namdevlondhe/aaos-hmi-components via JitPack
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
