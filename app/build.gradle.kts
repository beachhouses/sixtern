import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services)
}

// ---- Kredensial EmailJS untuk OTP lupa kata sandi ----
// Dibaca dari local.properties (TIDAK ikut repo) atau properti Gradle (-P).
// Isi 3 baris ini di local.properties: EMAILJS_SERVICE_ID / EMAILJS_TEMPLATE_ID / EMAILJS_PUBLIC_KEY
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun emailJsKey(name: String): String =
    (localProps.getProperty(name) ?: providers.gradleProperty(name).orNull ?: "").trim()

android {
    namespace = "com.example.sixtern"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.sixtern"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Kredensial pengirim OTP (EmailJS). Kosong = fitur memberi pesan
        // "konfigurasi belum lengkap" saat mencoba mengirim kode.
        buildConfigField("String", "EMAILJS_SERVICE_ID", "\"${emailJsKey("EMAILJS_SERVICE_ID")}\"")
        buildConfigField("String", "EMAILJS_TEMPLATE_ID", "\"${emailJsKey("EMAILJS_TEMPLATE_ID")}\"")
        buildConfigField("String", "EMAILJS_PUBLIC_KEY", "\"${emailJsKey("EMAILJS_PUBLIC_KEY")}\"")
        // Wajib untuk request dari aplikasi native (EmailJS menolak 403
        // "Missing or invalid Private Key" tanpa kunci ini).
        buildConfigField("String", "EMAILJS_PRIVATE_KEY", "\"${emailJsKey("EMAILJS_PRIVATE_KEY")}\"")
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.kotlinx.coroutines)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)
    implementation(libs.activity.ktx)
    implementation(libs.play.location)
    implementation(libs.coordinatorlayout)
    implementation(libs.recyclerview)
    implementation(libs.swiperefresh)
    implementation(libs.exifinterface)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}