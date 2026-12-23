plugins {
    id("com.android.application")
}

android {
    namespace = "com.price.wrap"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.price.wrap"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
    }

    // Keystore release dibuat oleh build.sh (password di-hardcode di sana).
    // Jangan hapus file keystore: APK update harus ditandatangani kunci yang sama.
    signingConfigs {
        create("release") {
            storeFile = rootProject.file("keystore/release.keystore")
            storePassword = "pricewrap2026"
            keyAlias = "pricewrap"
            keyPassword = "pricewrap2026"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        getByName("debug") {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    // Dipakai untuk FileProvider (bagikan file PNG/PDF ke WhatsApp dll).
    implementation("androidx.core:core:1.13.1")
}
