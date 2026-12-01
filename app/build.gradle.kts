plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.my.island"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.my.island"
        minSdk = 30
        targetSdk = 36
        versionCode = 28
        versionName = "9.4"
    }

    // 서명 키는 저장소에 두지 않음. GitHub 저장소 Secrets에 있고 Actions가 빌드할 때만 씀
    signingConfigs {
        val ks = System.getenv("RELEASE_KEYSTORE")
        if (!ks.isNullOrBlank() && file(ks).exists()) {
            create("release") {
                storeFile = file(ks)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // 코드·리소스 줄이기 (앱 크기 감소, Play 권장)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
