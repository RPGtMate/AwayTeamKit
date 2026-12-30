import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
val keys = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
android {
    namespace = "tricorder"
    buildToolsVersion = "37.0.0"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "org.handscanner.tr580"; minSdk = 29; targetSdk = 36
        versionCode = ((project.findProperty("code") ?: "11") as String).toInt(); versionName = (project.findProperty("ver") ?: "0.7.2") as String
        // For tests of the small, signed kind of build: -Pinspect
        buildConfigField("boolean", "INSPECT", "${project.hasProperty("inspect")}")
        // Where the releases are described; empty: no update check.
        buildConfigField("String", "UPDATES", "\"${project.findProperty("updates") ?: ""}\"")
        manifestPlaceholders["inspect"] = "${project.hasProperty("inspect")}"
    }
    signingConfigs {
        if (keys.isNotEmpty()) create("release") {
            storeFile = rootProject.file(keys.getProperty("storeFile")); storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias"); keyPassword = keys.getProperty("keyPassword")
        }
    }
    buildTypes { release { vcsInfo.include = false; isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")); signingConfig = signingConfigs.findByName("release") } }
    buildFeatures { compose = true; buildConfig = true }
    androidResources { noCompress += "xz" }
    lint { checkReleaseBuilds = false }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.webkit:webkit:1.14.0")
    implementation("androidx.health.connect:connect-client:1.1.0")
    implementation("org.tukaani:xz:1.10")
    testImplementation("junit:junit:4.13.2")
}
