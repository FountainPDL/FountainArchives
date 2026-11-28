// Kotlin support is built into the Android Gradle plugin from AGP 9, so no kotlin-android plugin.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.fountainpdl.archives"
    compileSdk = libs.versions.androidCompileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.fountainpdl.archives"
        minSdk = libs.versions.androidMinSdk.get().toInt()
        targetSdk = libs.versions.androidTargetSdk.get().toInt()
        versionCode = providers.gradleProperty("fountain.versionCode").get().toInt()
        versionName = providers.gradleProperty("fountain.versionName").get()
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            // Minification and signing are configured in the release phase.
            isMinifyEnabled = false
        }
    }

    lint {
        // Also writes a plain-text report, which the workflow prints into the log.
        textReport = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)
}
