plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "app.zuri.android.feature.town"
    compileSdk { version = release(providers.gradleProperty("zuri.compileSdk").get().toInt()) { minorApiLevel = providers.gradleProperty("zuri.compileSdkMinor").get().toInt() } }
    defaultConfig {
        minSdk = providers.gradleProperty("zuri.minSdk").get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // The Godot project is shipped as plain assets: the engine reads project.godot, scenes and scripts
    // straight from them, so there is no export step. Open src/main/godot in the Godot editor to work on it.
    sourceSets { getByName("main").assets.directories.add("src/main/godot") }
}

dependencies {
    implementation(project(":domain"))
    implementation(project(":core:common"))

    api(libs.godot)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit4)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
}
