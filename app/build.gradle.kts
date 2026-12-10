plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildNumber = (project.findProperty("vc") as String?)?.toIntOrNull() ?: 1
val updateRepo = (project.findProperty("updateRepo") as String?) ?: ""

android {
    namespace = "app.cardlock"
    compileSdk = 34
    defaultConfig {
        applicationId = "app.cardlock"
        minSdk = 26
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.$buildNumber"
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        // Fixed key so every build can update the one before it (Android refuses updates signed with a different key).
        create("cardlock") {
            storeFile = file("cardlock.keystore")
            storePassword = "cardlock"
            keyAlias = "cardlock"
            keyPassword = "cardlock"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("cardlock")
        }
        getByName("debug") {
            signingConfig = signingConfigs.getByName("cardlock")
        }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
