plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "app.booper"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.booper"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("BUILD_NUMBER") ?: "1").toInt()
        versionName = "0.5." + (System.getenv("BUILD_NUMBER") ?: "0") // the same as the name of the release
        ndk { abiFilters += "arm64-v8a" }
        // Telegram app credentials from repo secrets (TG_API_ID / TG_API_HASH); 0 = user enters own
        buildConfigField("long", "TG_API_ID", (System.getenv("TG_API_ID")?.toLongOrNull() ?: 0L).toString() + "L")
        buildConfigField("String", "TG_API_HASH", "\"" + (System.getenv("TG_API_HASH") ?: "") + "\"")
    }
    signingConfigs {
        create("foss") {
            storeFile = file("booper.jks"); storePassword = "booperfoss"
            keyAlias = "booper"; keyPassword = "booperfoss"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("foss")
        }
        debug { signingConfig = signingConfigs.getByName("foss") }
    }
    splits { abi { isEnable = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin", "kotlin-tooling-metadata.json") } }
    // the Go core is 32 MB: stored compressed it makes the download less than half the size
    packaging { jniLibs { useLegacyPackaging = true } }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}
dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    // voice-to-text on the device; the speech model of a language is downloaded on first use
    implementation("com.alphacephei:vosk-android:0.3.75")
    // cutting and shrinking a video before it is sent, with the codecs of the phone
    implementation("androidx.media3:media3-transformer:1.5.1")
    implementation("androidx.media3:media3-effect:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")
    // Go core (WhatsApp/Telegram/Instagram), built by CI with gomobile from /core
    implementation(files("libs/core.aar"))
}
