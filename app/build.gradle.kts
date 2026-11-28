plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.my.island"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.my.island"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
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

    // lite: 알림 접근 없음 → 브라우저로 받아도 Play 프로텍트에 막히지 않음
    // full: 음악·알림 자동 감지 포함 (PC에서 ADB로 설치 권장)
    flavorDimensions += "kind"
    productFlavors {
        create("lite") { dimension = "kind"; versionNameSuffix = "-lite" }
        create("full") { dimension = "kind" }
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
