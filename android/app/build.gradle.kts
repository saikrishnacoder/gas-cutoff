plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "com.gasguard.iot"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.gasguard.iot"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    flavorDimensions += "environment"
    productFlavors {
        create("demo") {
            dimension = "environment"
            applicationIdSuffix = ".demo"
            resValue("string", "app_name", "GasGuard IoT Demo")
        }
        create("live") {
            dimension = "environment"
            resValue("string", "app_name", "GasGuard IoT")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    add("liveImplementation", platform(libs.firebase.bom))
    add("liveImplementation", libs.firebase.messaging)
    implementation(platform(libs.compose.bom))
    implementation(libs.activity)
    implementation(libs.core)
    implementation(libs.navigation)
    implementation(libs.material3)
    implementation(libs.animation)
    implementation(libs.coroutines)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.ui.test.junit)
    androidTestImplementation(libs.android.test.runner)
    androidTestImplementation(libs.android.test.junit)
    debugImplementation(libs.ui.test.manifest)
}
