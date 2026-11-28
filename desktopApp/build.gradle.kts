import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.compose.material3)
    implementation(compose.desktop.currentOs)
    testImplementation(kotlin("test"))
    testImplementation(libs.compose.ui.test)
}

tasks.withType<Test>().configureEach {
    testLogging { events("passed", "skipped", "failed") }
}

val appVersion = providers.gradleProperty("fountain.versionName").get()
val appVersionCode = providers.gradleProperty("fountain.versionCode").get()

compose.desktop {
    application {
        mainClass = "com.fountainpdl.archives.desktop.MainKt"
        jvmArgs += "-Dfountain.version=$appVersion"

        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "FountainArchives"
            // macOS installers reject a major version of 0, so installers use 1.0.<versionCode>.
            // The version shown inside the app is fountain.versionName.
            packageVersion = "1.0.$appVersionCode"
            description = "File manager and archive utility"
            vendor = "FountainPDL"

            linux { iconFile.set(project.file("icons/icon.png")) }
            windows {
                iconFile.set(project.file("icons/icon.ico"))
                menu = true
                // Fixed so that newer installers upgrade older ones. Never change this value.
                upgradeUuid = "7b1f2c94-5d0a-4e8b-9f63-2a4c8e1d5b70"
            }
            macOS {
                iconFile.set(project.file("icons/icon.icns"))
                bundleID = "com.fountainpdl.archives"
            }
        }
    }
}
