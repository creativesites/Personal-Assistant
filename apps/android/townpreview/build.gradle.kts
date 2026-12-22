// Zuri Town on its own, with an invented town: try the world on a phone without touching the real
// app or its data. It installs next to Zuri under its own id and has no permissions.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "app.zuri.android.townpreview"
    compileSdk { version = release(providers.gradleProperty("zuri.compileSdk").get().toInt()) { minorApiLevel = providers.gradleProperty("zuri.compileSdkMinor").get().toInt() } }
    defaultConfig {
        applicationId = "app.zuri.android.townpreview"
        minSdk = providers.gradleProperty("zuri.minSdk").get().toInt()
        targetSdk = providers.gradleProperty("zuri.targetSdk").get().toInt()
        versionCode = 1
        versionName = "0.1-preview"
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Compressed native libraries: a much smaller file to pass around.
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation(project(":feature:town"))
}
