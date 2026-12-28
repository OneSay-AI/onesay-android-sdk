plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.onesay.examples.agentstarter"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.onesay.examples.agentstarter"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        // The SDK's own version (root build: onesaySdkVersion), so the starter of a release carries that release's number.
        versionName = project.version.toString()
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {
    implementation(project(":onesay-rtc-android"))
    implementation(project(":onesay-control"))
    implementation("io.livekit:livekit-android-compose-components:2.4.2")

    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
}
