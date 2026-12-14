plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Optional release signing from environment variables (set by CI from repository secrets).
val releaseStoreFile: String? = System.getenv("XLA_KEYSTORE_FILE")

android {
    namespace = "de.yodoki.xlauthenticator"
    // Current AndroidX/Compose releases require compiling against Android 17 (API 37.x).
    // targetSdk stays at 36 for now, so Android 17's runtime changes (e.g. local network
    // access restrictions) do not apply yet.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "de.yodoki.xlauthenticator"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("XLA_VERSION_CODE") ?: "1").toInt()
        versionName = "2.1.0"
    }

    signingConfigs {
        // Fixed debug key in the repo, so every CI debug APK has the same signature and
        // installs over the previous one. It protects nothing; it only keeps updates working.
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = System.getenv("XLA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("XLA_KEY_ALIAS")
                keyPassword = System.getenv("XLA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a private release key, release builds use the public repo key, like debug
            // builds, so they still install and update. See README.
            signingConfig = signingConfigs.getByName(if (releaseStoreFile != null) "release" else "debug")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        // Lets users pick the app language in Android 13+ settings (English, German, Spanish).
        generateLocaleConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.play.services.code.scanner)
    implementation(libs.zxing.core)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json)
}
