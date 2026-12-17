plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "app.nova"
    // A fixed test key so each new build installs over the previous one. Not for store release.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // The release key sits in the repository so each build installs over the last one. Replace it with a
        // private key (and set these variables as secrets) before publishing to a store.
        create("release") {
            storeFile = file("release.keystore")
            storePassword = System.getenv("RELEASE_STORE_PASSWORD") ?: "DZAol9UBWuDQjYKpkf6G"
            keyAlias = "fellas"
            keyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: "DZAol9UBWuDQjYKpkf6G"
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }
    compileSdk = 36
    defaultConfig {
        applicationId = "app.fellas.file"
        minSdk = 28
        targetSdk = 36
        versionCode = 30
        versionName = "0.28.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    lint {
        disable += "UnsafeOptInUsageError"
        checkReleaseBuilds = false
        abortOnError = false
        disable += "ContextCastToActivity"
    }
}
dependencies {
    implementation(project(":core:design"))
    implementation(project(":core:common"))
    implementation(libs.zip4j)
    implementation(libs.junrar)
    implementation(libs.commons.compress)
    implementation(libs.xz)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
}
