import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.jang.adshield"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.jang.adshield"
        minSdk = 26
        targetSdk = 36
        versionCode = 15
        versionName = "0.4.3"
        if (project.hasProperty("upgradeTestBase")) { versionCode = 1; versionName = "0.1.0" }
        buildConfigField("String", "UPDATE_REPO", "\"Jang1117/AdShield\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    sourceSets.getByName("androidTest").assets.srcDir(layout.buildDirectory.dir("update-test-assets"))
    val signingFile = file(System.getProperty("user.home") + "/.android/adshield-signing.properties")
    val releaseKeys = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use { load(it) } }
    val keystorePath = System.getenv("ADSHIELD_KEYSTORE") ?: releaseKeys.getProperty("storeFile")
    if (keystorePath != null) {
        signingConfigs {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ADSHIELD_STORE_PASSWORD") ?: releaseKeys.getProperty("storePassword")
                keyAlias = "adshield"
                keyPassword = System.getenv("ADSHIELD_KEY_PASSWORD") ?: releaseKeys.getProperty("keyPassword")
            }
        }
        buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("release") } }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.work:work-runtime-ktx:2.10.2")
    implementation("androidx.core:core-ktx:1.16.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
