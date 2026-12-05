plugins {
    id("com.android.application")
}

val bundleBuild = providers.gradleProperty("rahaBundleBuild").orNull == "true"
val signingEnabled = System.getenv("RAHA_SIGNING_ENABLED") == "true"

android {
    namespace = "com.raha.browser.tv"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.raha.browser.tv"
        minSdk = 26
        targetSdk = 35
        versionCode = 20
        versionName = "0.7.0-rc2"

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
            if (!signingEnabled) { applicationIdSuffix = ".preview"; versionNameSuffix = "-preview" }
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
            if (signingEnabled) signingConfig = signingConfigs.getByName("rahaRelease")
        }
    }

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
