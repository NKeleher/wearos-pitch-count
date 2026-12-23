plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.dugoutrelief.wear"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Play finds the app by this: it can never change once published.
        applicationId = "com.dugoutrelief.wear"
        minSdk = 33 // Wear OS 4
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "RELAY", "\"https://dugoutrelief.com/api/v1/watch/\"")
    }

    // The upload key, from the environment: only the Release workflow has it.
    val uploadKey = providers.environmentVariable("UPLOAD_KEYSTORE").orNull?.takeIf(String::isNotEmpty)
    if (uploadKey != null) {
        signingConfigs.create("upload") {
            storeFile = file(uploadKey)
            storePassword = providers.environmentVariable("UPLOAD_KEYSTORE_PASSWORD").get()
            keyAlias = "upload"
            keyPassword = storePassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("upload")
        }
        debug {
            // Only a debug build can talk to a local Dugout Relief: `just run small http://10.0.2.2:8000`.
            providers.gradleProperty("relay").orNull?.let { buildConfigField("String", "RELAY", "\"$it/api/v1/watch/\"") }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The touch tests run on the JVM.
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        warningsAsErrors = true
        // New library releases shouldn't fail a build that hasn't changed.
        disable += listOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.activity.compose)
    implementation(libs.compose.foundation)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.core)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.ongoing)
    implementation(libs.wear.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.wear.tooling.preview)
    debugImplementation(libs.compose.ui.tooling) // draws the previews
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
