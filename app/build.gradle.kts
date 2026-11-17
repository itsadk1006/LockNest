

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    alias(libs.plugins.kotlin.compose)
    kotlin("kapt")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.lockee.myapplication"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.lockee"
        minSdk = 26
        targetSdk = 34
        versionCode = 3 
        versionName = "1.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
    
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.activity:activity-compose:1.8.2")

    // --- Full Jetpack Compose Suite ---
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended") // ADDED THIS LINE
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // --- Security & Biometric ---
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.biometric:biometric:1.2.0-alpha05")

    // --- Data Serialization ---
    implementation("com.google.code.gson:gson:2.10.1")

    // --- Accompanist for DrawablePainter ---
    implementation("com.google.accompanist:accompanist-drawablepainter:0.32.0")

    // --- SQLCipher, Room, etc. 
    implementation("net.zetetic:android-database-sqlcipher:4.5.4")
    implementation("androidx.sqlite:sqlite:2.2.0")
    implementation("androidx.room:room-runtime:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")

    // --- Testing ---
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")

    // --- Colour Wheel ---
    implementation("com.github.skydoves:colorpicker-compose:1.0.6")
    implementation("androidx.core:core-splashscreen:1.0.1")

    // Firebase Bill of Materials
    implementation(platform("com.google.firebase:firebase-bom:33.10.0"))

    // Firebase Authentication
    implementation("com.google.firebase:firebase-auth")

    // Firebase Cloud Functions (Callable)
    implementation("com.google.firebase:firebase-functions")

    // Firebase App Check
    implementation("com.google.firebase:firebase-appcheck-playintegrity")
    debugImplementation("com.google.firebase:firebase-appcheck-debug")
}

