plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val signingMode = System.getenv("RAHA_SIGNING_MODE") ?: "qa"
require(signingMode in setOf("qa", "official")) { "Unknown RAHA_SIGNING_MODE" }
val signingEnabled = signingMode != "qa"

android {
    namespace = "com.raha.browser.tv"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.raha.browser.tv"
        minSdk = 26
        targetSdk = 35
        versionCode = 34
        versionName = "1.2.0"

        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        if (signingEnabled) {
            create("rahaRelease") {
                storeFile = file(System.getenv("RAHA_KEYSTORE_FILE"))
                storePassword = System.getenv("RAHA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RAHA_KEY_ALIAS")
                keyPassword = System.getenv("RAHA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        create("compact") {
            initWith(getByName("release"))
            when (signingMode) {
                "qa" -> { applicationIdSuffix = ".qa"; versionNameSuffix = "-qa" }

            }
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (signingEnabled) signingConfigs.getByName("rahaRelease") else signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signingMode == "official") signingConfig = signingConfigs.getByName("rahaRelease")
        }
    }

    kotlinOptions { jvmTarget = "17" }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf(
            "META-INF/DEPENDENCIES",
            "META-INF/LICENSE*",
            "META-INF/NOTICE*"
        )
    }
}

dependencies {
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.webkit:webkit:1.14.0")
    implementation("androidx.activity:activity:1.10.1")
    implementation("androidx.documentfile:documentfile:1.1.0")

    val media3 = "1.8.0"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
