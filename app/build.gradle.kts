plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.core.jellykeybd"
    compileSdk { version = release(37) }

    defaultConfig {
        applicationId = "com.core.jellykeybd"
        minSdk = 24
        targetSdk = 37
        versionCode = 13
        versionName = "1.0.12"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.customview)
    testImplementation(libs.junit)
}
