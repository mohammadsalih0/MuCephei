import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localPropertiesFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.mucephei.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.mucephei.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "3.0.5"
        vectorDrawables { useSupportLibrary = true }

        // Fewer ABIs = less native-library merging, stripping and packaging, and a much smaller APK.
        // Add `-PallAbis` to a Gradle command to build every ABI again (emulators, 32-bit phones).
        ndk {
            abiFilters += if (project.hasProperty("allAbis")) {
                listOf("arm64-v8a", "armeabi-v7a", "x86_64")
            } else {
                listOf("arm64-v8a")
            }
        }
    }

    val envStoreFile = System.getenv("SIGNING_STORE_FILE")
    val envStorePassword = System.getenv("KEY_STORE_PASSWORD")
    val envKeyAlias = System.getenv("ALIAS")
    val envKeyPassword = System.getenv("KEY_PASSWORD")

    val releaseStoreFilePath = envStoreFile ?: localProperties.getProperty("signing.store.file")
    val releaseStoreFile = releaseStoreFilePath?.let { file(it) }
    val releaseStorePassword = envStorePassword ?: localProperties.getProperty("signing.store.password")
    val releaseKeyAlias = envKeyAlias ?: localProperties.getProperty("signing.key.alias")
    val releaseKeyPassword = envKeyPassword ?: localProperties.getProperty("signing.key.password")

    val hasReleaseSigning = releaseStoreFile?.exists() == true && !releaseStorePassword.isNullOrEmpty()

    if (hasReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isCrunchPngs = false // crunching is slow and the APK is compressed anyway
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
    }
    // The release lint run (lintVital) adds a lot of time to every release build. Run `./gradlew lint` when wanted.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.compose.foundation.layout)
    // Core AndroidX & Kotlin
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.kotlinx.coroutines.android)

    // Jetpack Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.swiperefreshlayout)

    // Room Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Media3
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.common)

    // Palette & Coil & Gson
    implementation(libs.androidx.palette.ktx)
    implementation(libs.coil.compose)
    implementation(libs.coil.svg)
    implementation(libs.gson)

    // Previews in Android Studio (debug builds only). There are no tests in the project, so no test dependencies.
    debugImplementation(libs.androidx.compose.ui.tooling)

    // AI
    implementation(libs.llamacp)
    implementation(libs.tasks.genai)
    implementation("org.jsoup:jsoup:1.24.1")
    // WebView passkey (WebAuthn) support for Oasis
    implementation("androidx.webkit:webkit:1.14.0")

    // Direct internet sync: WebRTC data channels (hole punching) and QR codes for the invites
    implementation("io.github.webrtc-sdk:android:144.7559.09")
    implementation("com.google.zxing:core:3.5.3")
}
