import dev.nucleusframework.desktop.application.dsl.TargetFormat

// The Mac version: the source of the Android app, with src/shim in place of the little that it needs of Android.
plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.compose") version "2.5.0"
    id("org.jetbrains.compose") version "1.13.0"
    id("dev.nucleusframework") version "3.0.10"
}
// One number for both.
val shared = file("../app/build.gradle.kts").readText()
fun number(name: String) = Regex("\"$name\"\\) \\?: \"([^\"]+)\"").find(shared)!!.groupValues[1]
version = number("ver")

val generated = layout.buildDirectory.dir("generated/config")
val config by tasks.registering { val to = generated; val text = "package tricorder\n\nobject BuildConfig { const val VERSION_NAME = \"${number("ver")}\"; const val VERSION_CODE = ${number("code")}; const val INSPECT = false; const val UPDATES = \"${project.findProperty("updates") ?: ""}\" }\n"
    inputs.property("text", text); outputs.dir(to); doLast { to.get().file("BuildConfig.kt").asFile.apply { parentFile.mkdirs(); writeText(text) } } }
kotlin {
    sourceSets.main { kotlin.srcDirs("src/shim", "src/main", "../app/src/main/kotlin", "../shared/kotlin"); kotlin.srcDir(config) }
}
// These have a version of their own in src/main.
val android = listOf("MainActivity.kt", "Health.kt", "Sound.kt", "Decode.kt", "Updater.kt", "Hold.kt", "Tree.kt", "Old.kt", "Trust.kt", "Share.kt", "Joint.kt", "Roof.kt", "Fetch.kt", "Nearby.kt", "Watch.kt", "Importer.kt")
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> { val phone = file("../app/src/main/kotlin").path; val common = file("../shared/kotlin").path; exclude { (it.file.path.startsWith(phone) || it.file.path.startsWith(common)) && it.name in android } }
// A folder in a jar cannot be listed: the list goes along.
val assets by tasks.registering(Sync::class) { from("../app/src/main/assets") { into("assets") }; from("../shared/assets") { into("assets") }; from("../shared/res/font") { into("font") }; from("legal") { into("assets/legal") }; into(layout.buildDirectory.dir("generated/assets"))
    doLast { val legal = destinationDir.resolve("assets/legal"); legal.resolve(".list").writeText(legal.list()!!.filter { !it.startsWith(".") }.sorted().joinToString("\n")) } }
sourceSets.main { resources.srcDir(assets) }

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
    implementation("dev.nucleusframework:nucleus.nucleus-application:3.0.10")
    implementation("dev.nucleusframework:nucleus.webview:3.0.10")
    implementation("org.tukaani:xz:1.10")
    implementation("org.json:json:20251224")
    testImplementation(kotlin("test"))
}
nucleus.application {
    mainClass = "tricorder.MainKt"
    nativeDistributions {
        packageName = "AwayTeamKit"; packageVersion = "1.0.0"; description = "An unofficial tricorder and PADD"; vendor = "RPGtMate"
        modules("java.desktop", "java.instrument", "java.logging", "java.management", "jdk.httpserver", "jdk.unsupported", "jdk.accessibility")
        targetFormats(TargetFormat.Dmg)
        protocol("AwayTeamKit", "awayteamkit")
        macOS { bundleID = "org.handscanner.awayteamkit"; appCategory = "public.app-category.role-playing-games"; minimumSystemVersion = "12.0"; iconFile.set(project.file("icon.icns")) }
    }
}
tasks.test { useJUnitPlatform(); systemProperty("shots", project.findProperty("shots") ?: "build/shots"); systemProperty("user.home", temporaryDir.path) }
// Starts the real window with the offline creator and says what the page answers. It needs a Mac, not a screen.
tasks.register<JavaExec>("checkWeb") { classpath = sourceSets.test.get().runtimeClasspath; mainClass = "tricorder.CheckWebKt"; if (System.getProperty("os.name").startsWith("Mac")) jvmArgs("-XstartOnFirstThread"); jvmArgs("--enable-native-access=ALL-UNNAMED"); systemProperty("user.home", temporaryDir.path) }
