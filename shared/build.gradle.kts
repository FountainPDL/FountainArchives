import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

val iosEnabled = providers.gradleProperty("fountain.ios").map { it.toBoolean() }.getOrElse(false)

kotlin {
    android {
        namespace = "com.fountainpdl.archives.shared"
        compileSdk = libs.versions.androidCompileSdk.get().toInt()
        minSdk = libs.versions.androidMinSdk.get().toInt()
        androidResources { enable = true }
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    if (iosEnabled) {
        listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
            target.binaries.framework {
                baseName = "FountainShared"
                isStatic = true
            }
        }
    }

    // Keeps the standard iOS source sets while adding one shared by the two JVM targets.
    applyDefaultHierarchyTemplate()

    sourceSets {
        val jvmShared = create("jvmShared") { dependsOn(commonMain.get()) }
        androidMain.get().dependsOn(jvmShared)
        jvmMain.get().dependsOn(jvmShared)

        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            implementation(libs.compose.runtime)
            implementation(libs.compose.animation)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.material3)
            implementation(libs.compose.resources)
        }
        // Pure Java archive readers, shared by Android and desktop.
        jvmShared.dependencies {
            implementation(libs.commons.compress)
            implementation(libs.zip4j)
            implementation(libs.xz)
            implementation(libs.junrar)
        }
        androidMain.dependencies {
            implementation(libs.commons.compress)
            implementation(libs.zip4j)
            implementation(libs.xz)
            implementation(libs.junrar)
        }
        jvmMain.dependencies {
            implementation(libs.commons.compress)
            implementation(libs.zip4j)
            implementation(libs.xz)
            implementation(libs.junrar)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// Prints each test result, so CI logs show what actually ran.
tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

compose.resources {
    packageOfResClass = "com.fountainpdl.archives.resources"
}
