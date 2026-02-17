plugins {
    id("com.android.application")
    id("com.google.gms.google-services")
//    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.p2"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.p2"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {


    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)

    // For QR Code Scanning (ZXing Android Embedded)
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")

    // For Network Requests (Volley)
    implementation("com.android.volley:volley:1.2.1")

    // For Location Services
    implementation("com.google.android.gms:play-services-location:21.0.1")

    // Firebase dependencies - Add your Firebase configuration
    implementation(platform("com.google.firebase:firebase-bom:33.13.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.android.gms:play-services-auth:21.0.0")

}