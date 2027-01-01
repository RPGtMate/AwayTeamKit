import java.util.Properties

// PADDLauncher: a Home screen in the look of a PADD. Plain Android views, so that it starts fast on old tablets. Signed like the kit, because the two lend each other their sounds.
plugins { id("com.android.application") }
val keys = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
android {
    namespace = "tricorder"
    buildToolsVersion = "37.0.0"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "org.handscanner.padd"; minSdk = 22; targetSdk = 36
        versionCode = ((project.findProperty("lcode") ?: "12") as String).toInt(); versionName = (project.findProperty("lver") ?: "0.4.0") as String
        buildConfigField("String", "UPDATES", "\"${project.findProperty("lupdates") ?: ""}\"")
        // Only test builds may talk to a server without encryption.
        buildConfigField("boolean", "INSPECT", "${project.hasProperty("inspect")}"); manifestPlaceholders["inspect"] = "${project.hasProperty("inspect")}"
    }
    signingConfigs { if (keys.isNotEmpty()) create("release") {
        storeFile = rootProject.file(keys.getProperty("storeFile")); storePassword = keys.getProperty("storePassword")
        keyAlias = keys.getProperty("keyAlias"); keyPassword = keys.getProperty("keyPassword")
    } }
    buildTypes { release { vcsInfo.include = false; isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")); signingConfig = signingConfigs.findByName("release") } }
    buildFeatures { buildConfig = true }
    sourceSets.getByName("main") { kotlin.directories += "../shared/kotlin"; assets.directories += "../shared/assets"; res.directories += "../shared/res" }
    lint { checkReleaseBuilds = false }
}
dependencies { implementation("com.squareup.okhttp3:okhttp:4.12.0"); testImplementation("junit:junit:4.13.2"); testImplementation("org.json:json:20251224") }
