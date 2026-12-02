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

    // Optional permanent signing key, supplied by CI from GitHub Secrets. Nothing secret lives in the repo.
    val keystoreFile = providers.environmentVariable("FOUNTAIN_KEYSTORE_FILE").orNull
    val permanentSigning = if (!keystoreFile.isNullOrBlank() && file(keystoreFile).isFile) {
        signingConfigs.create("permanent") {
            storeFile = file(keystoreFile)
            storePassword = providers.environmentVariable("FOUNTAIN_KEYSTORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("FOUNTAIN_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("FOUNTAIN_KEY_PASSWORD").get()
        }
    } else null

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            // Optimised, non-debuggable build: this is the one to install for everyday use.
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a permanent key the build is signed with the CI debug key so it still installs.
            signingConfig = permanentSigning ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)
}
