plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.dailyhelper"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.dailyhelper"
        minSdk = 26          // Android 8.0+, so it installs on most phones
        targetSdk = 35
        resourceConfigurations += listOf("en", "ar", "ur")
        versionCode = 16
        versionName = "2.5.1"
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
    buildFeatures { viewBinding = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // Prayer time calculation (supports the Umm Al-Qura method), works offline.
    implementation("com.batoulapps.adhan:adhan:1.2.1")

    testImplementation("junit:junit:4.13.2")
}
