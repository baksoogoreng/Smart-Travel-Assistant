import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    // Aktifkan setelah google-services.json ditaruh di app/ (lihat mobile-android/README.md):
    // alias(libs.plugins.google.services)
}

// URL API: release selalu pakai server online. Debug default ke server online,
// bisa di-override per orang lewat local.properties -> api.baseUrl.debug=http://localhost:8000/
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val remoteApiUrl = "https://api.example.com/" // GANTI dengan domain VPS / URL Render
val debugApiUrl: String = localProps.getProperty("api.baseUrl.debug", remoteApiUrl)

android {
    namespace = "com.smarttravel.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.smarttravel.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            buildConfigField("String", "API_BASE_URL", "\"$debugApiUrl\"")
        }
        release {
            optimization {
                enable = false
            }
            buildConfigField("String", "API_BASE_URL", "\"$remoteApiUrl\"")
        }
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    // Bahasa app (Indonesia default + English), dipakai oleh AppCompatDelegate.setApplicationLocales()
    androidResources {
        generateLocaleConfig = true
    }

    // Semua teks UI wajib di strings.xml
    lint {
        error += "HardcodedText"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // AndroidX & UI
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.fragment)
    implementation(libs.constraintlayout)
    implementation(libs.recyclerview)
    implementation(libs.swiperefreshlayout)
    implementation(libs.navigation.fragment)
    implementation(libs.navigation.ui)

    // MVVM
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)
    implementation(libs.lifecycle.service)

    // Firebase (Auth, Firestore, FCM)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)

    // Lokasi & geofence
    implementation(libs.play.services.location)

    // Peta (MapLibre + OpenFreeMap)
    implementation(libs.maplibre)

    // Network
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp.logging)

    // Lokal & background
    implementation(libs.room.runtime)
    annotationProcessor(libs.room.compiler)
    implementation(libs.work.runtime)

    // Kamera, audio, gambar
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.media3.exoplayer)
    implementation(libs.glide)

    // Live push-to-talk (F5b, stretch goal) — aktifkan saat mulai dikerjakan
    // implementation(libs.agora.voice)

    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
