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
        versionCode = 26
        versionName = "9.2"
    }

    // 고정 서명 키: 새로 빌드한 APK를 지우지 않고 덮어 설치할 수 있게 함
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }

        // Play 스토어 업로드용 서명 키. GitHub 저장소 Secrets에 넣어 두면 Actions가 사용함
        // (없으면 서명 없는 AAB가 만들어지고, debug APK는 그대로 빌드됨)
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
