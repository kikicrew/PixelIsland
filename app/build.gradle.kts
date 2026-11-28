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
        targetSdk = 35
        versionCode = 13
        versionName = "7.0"
    }

    // 고정 서명 키: 새로 빌드한 APK를 지우지 않고 덮어 설치할 수 있게 함
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }


    buildTypes {
        release { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
