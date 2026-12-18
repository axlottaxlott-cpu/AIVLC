plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.aivlc"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.aivlc"
        minSdk = 23
        targetSdk = 35
        versionCode = 2
        versionName = "2.0"
        buildConfigField("String", "UPDATE_VERSION_URL", "\"${System.getenv("AIVLC_VERSION_URL") ?: "https://raw.githubusercontent.com/axlottaxlott-cpu/AIVLC/main/version.json"}\"")
    }

    signingConfigs {
        create("release") {
            val storePath = System.getenv("KEYSTORE_PATH") ?: "release.keystore"
            val storeFileObj = rootProject.file(storePath)
            if (storeFileObj.exists()) {
                storeFile = storeFileObj
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.videolan.android:libvlc-all:3.5.1")
}
