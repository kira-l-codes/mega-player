import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Outside artwork needs a key. It is read from a local file that is never committed, so the
// repository stays free of it and the APK he installs carries it.
val artworkProps = Properties().apply {
    val f = rootProject.file("fanart.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.kiralcodes.megaplayer"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.kiralcodes.megaplayer"
        minSdk = 26
        targetSdk = 35
        versionCode = 69
        versionName = "0.14.27"
        ndk {
            // Kira's phone is arm64; one ABI keeps the two engines small.
            abiFilters += listOf("arm64-v8a")
        }
        resourceConfigurations += listOf("en", "ar")
        buildConfigField(
            "String",
            "FANART_API_KEY",
            "\"${artworkProps.getProperty("apiKey").orEmpty()}\""
        )
    }

    signingConfigs {
        create("release") {
            val path = keystoreProps.getProperty("storeFile") ?: System.getenv("KEYSTORE_PATH")
            if (path != null) {
                storeFile = file(path)
                storePassword = keystoreProps.getProperty("storePassword") ?: System.getenv("KEYSTORE_PASSWORD")
                keyAlias = keystoreProps.getProperty("keyAlias") ?: System.getenv("KEY_ALIAS")
                keyPassword = keystoreProps.getProperty("keyPassword") ?: System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "700m"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    implementation("io.put:media3-ffmpeg-decoder:1.11.1+2")
    implementation("dev.jdtech.mpv:libmpv:0.4.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil:2.7.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
