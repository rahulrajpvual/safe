plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.safepocket"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.safepocket"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    
    // Free map provider (MapLibre + OpenStreetMap)
    implementation("org.maplibre.gl:android-sdk:11.8.0")
    
    // Material 3
    implementation("androidx.compose.material3:material3:1.2.0")

    // Networking for Twilio SMS alerts
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Current GPS location for real-time alert coordinates
    implementation("com.google.android.gms:play-services-location:21.2.0")

    // Google Sign-In for Gmail login
    implementation("com.google.android.gms:play-services-auth:21.2.0")

    // Modern realtime charts for system health dashboard
    implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")
    
    // Bottom Navigation
    implementation("com.google.android.material:material:1.11.0")
}
